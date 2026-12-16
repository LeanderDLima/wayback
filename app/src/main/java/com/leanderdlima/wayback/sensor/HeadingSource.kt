package com.leanderdlima.wayback.sensor

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.leanderdlima.wayback.core.AngleFilter
import com.leanderdlima.wayback.core.Attitude
import com.leanderdlima.wayback.core.CompassState
import com.leanderdlima.wayback.core.Fix
import com.leanderdlima.wayback.core.Geo
import com.leanderdlima.wayback.core.HeadingFusion
import com.leanderdlima.wayback.core.Pedometer
import com.leanderdlima.wayback.core.Pulse
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class HeadingStatus(
    val state: CompassState = CompassState.WAITING,
    /** The sensor's own error estimate in degrees, when the phone provides one. */
    val errorDeg: Float? = null,
    /** Measured magnetic field, microtesla. */
    val fieldUt: Float? = null,
    /** What the Earth's field should be here, when the position is known. */
    val expectedUt: Float? = null,
)

/**
 * The compass. Uses Android's fused rotation vector (gyroscope + accelerometer + magnetometer)
 * and falls back to simpler sensors. Reports "absent" rather than guessing when there are none.
 */
class HeadingSource(context: Context) : SensorEventListener, Compass {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    private val magnetometer: Sensor? = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val accelerometer: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscope: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    // Some phones expose a rotation vector with no magnetometer behind it. That one drifts and
    // does not know where north is, so it is not trusted as a compass.
    private val rotation: Sensor? =
        if (magnetometer == null) null
        else sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: sm.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)

    /** Gyroscope and accelerometer only. No north, but no lag and no magnets either. */
    private val game: Sensor? = if (rotation == null || gyroscope == null) null else sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)

    private val method: String = when {
        game != null -> "GYRO + NORTH"
        rotation?.type == Sensor.TYPE_ROTATION_VECTOR -> "ROTATION VECTOR"
        rotation != null -> "GEOMAGNETIC VECTOR"
        magnetometer != null && accelerometer != null -> "ACCEL + MAG"
        else -> "NONE"
    }
    private val available get() = method != "NONE"
    override val parts = Parts(magnetometer != null, accelerometer != null, gyroscope != null, method)

    private val _status = MutableStateFlow(HeadingStatus(if (available) CompassState.WAITING else CompassState.ABSENT))
    override val status: StateFlow<HeadingStatus> = _status

    /** Filtered magnetic heading. Read every frame, so it is a plain field. NaN until known. */
    @Volatile override var magnetic = Float.NaN
        private set

    /** Surface.ROTATION_*, kept current by the activity. */
    @Volatile override var displayRotation = 0

    override var onTurn: (() -> Unit)? = null
    override var onStep: (() -> Unit)? = null
    private val pedometer = Pedometer { onStep?.invoke() }
    private var told = Float.NaN

    @Volatile override var rate = 0f; private set
    @Volatile override var leanX = 0f; private set
    @Volatile override var leanY = 0f; private set
    @Volatile override var leanZ = Float.NaN; private set
    private var toldX = 0f
    private var toldY = 0f

    private val filter = AngleFilter()
    private val gyroPulse = Pulse()
    private val accelPulse = Pulse()
    override val gyroHz get() = gyroPulse.hz
    override val accelHz get() = accelPulse.hz
    private val held = ArrayDeque<Float>()
    private var heldTick = 0
    override val wobble: Float get() = if (held.size < 40) Float.NaN else { val a = held.first(); val d = held.map { Geo.delta(a, it) }; (d.max() - d.min()) / 2 }
    override fun respond(cutoff: Float, beta: Float) { filter.minCutoff = cutoff; filter.beta = beta }
    private val fusion = HeadingFusion()
    private val matrix = FloatArray(9)
    private val quat = FloatArray(4)
    private val gravity = FloatArray(3)
    private val field = FloatArray(3)
    private var hasGravity = false
    private var lastNs = 0L
    private var running = false
    private var accuracy = -1
    private var errorDeg: Float? = null
    private var strength = Float.NaN
    private var expected = Float.NaN
    private var tilted = false
    private var disturbed = false

    override fun start() {
        if (running || !available) return
        running = true
        filter.reset(); fusion.reset(); lastNs = 0; hasGravity = false
        if (rotation != null) {
            // 125 readings a second from the fast sensor: one for every frame of a 120 Hz screen.
            if (game != null) sm.registerListener(this, game, 8_000)
            sm.registerListener(this, rotation, if (game != null) 20_000 else 8_000)
            sm.registerListener(this, magnetometer, SensorManager.SENSOR_DELAY_UI)
            if (accelerometer != null) sm.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME)
        } else {
            sm.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME)
            sm.registerListener(this, magnetometer, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun stop() {
        if (!running) return
        running = false
        sm.unregisterListener(this)
        magnetic = Float.NaN
        told = Float.NaN
        rate = 0f
        gyroPulse.rest(); accelPulse.rest(); held.clear()
        strength = Float.NaN
        _status.value = HeadingStatus(CompassState.WAITING)
    }

    /** The Earth's field differs by region, so the interference check needs to know where it is. */
    override fun calibrateFor(fix: Fix) {
        expected = model(fix.lat, fix.lon, fix.altitude, fix.time).fieldStrength / 1000f
    }

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                gyroPulse.beat(e.timestamp)
                unpack(e)
                val a = Attitude.azimuth(matrix, displayRotation)
                tilted = a.isNaN()
                if (!tilted) { fusion.turn(a); heading(fusion.heading, e.timestamp) }
                lean()
            }
            Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> {
                unpack(e)
                errorDeg = e.values.getOrNull(4)?.takeIf { it > 0f }?.let { Math.toDegrees(it.toDouble()).toFloat() }
                val a = Attitude.azimuth(matrix, displayRotation)
                if (game != null) { if (!a.isNaN()) fusion.north(a, !disturbed, e.timestamp) }
                else { tilted = a.isNaN(); heading(a, e.timestamp); lean() }
            }
            Sensor.TYPE_ACCELEROMETER -> {
                accelPulse.beat(e.timestamp)
                for (i in 0..2) gravity[i] = if (hasGravity) gravity[i] + 0.15f * (e.values[i] - gravity[i]) else e.values[i]
                hasGravity = true
                pedometer.push(e.values[0], e.values[1], e.values[2], e.timestamp)
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                val b = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
                strength = if (strength.isNaN()) b else strength + 0.12f * (b - strength)
                accuracy = e.accuracy
                if (rotation == null && hasGravity) {
                    for (i in 0..2) field[i] += 0.2f * (e.values[i] - field[i])
                    if (SensorManager.getRotationMatrix(matrix, null, gravity, field)) {
                        val a = Attitude.azimuth(matrix, displayRotation)
                        tilted = a.isNaN(); heading(a, e.timestamp); lean()
                    }
                }
                publish()
            }
        }
    }

    private fun unpack(e: SensorEvent) {
        // Four values only: some phones throw when handed the fifth one back.
        val n = minOf(4, e.values.size)
        System.arraycopy(e.values, 0, quat, 0, n)
        if (n == 3) quat[3] = sqrt((1f - quat[0] * quat[0] - quat[1] * quat[1] - quat[2] * quat[2]).coerceAtLeast(0f))
        SensorManager.getRotationMatrixFromVector(matrix, quat)
    }

    private fun heading(raw: Float, ns: Long) {
        if (raw.isNaN()) return
        val dt = if (lastNs == 0L) 0f else (ns - lastNs) / 1e9f
        lastNs = ns
        magnetic = filter.push(raw, dt)
        rate = filter.rate
        if (abs(rate) > 12f) held.clear() else if (heldTick++ % 4 == 0) { held.addLast(magnetic); if (held.size > 80) held.removeFirst() }
        // A phone lying still costs no redraws at all.
        if (told.isNaN() || abs(Geo.delta(told, magnetic)) > .04f) { told = magnetic; onTurn?.invoke() }
    }

    private fun lean() {
        val (x, y) = Attitude.lean(matrix, displayRotation)
        if (leanZ.isNaN()) { leanX = x; leanY = y; leanZ = matrix[8] } // start where the phone is, not from flat
        leanZ += .25f * (matrix[8] - leanZ)
        leanX += .25f * (x - leanX)
        leanY += .25f * (y - leanY)
        if (abs(leanX - toldX) + abs(leanY - toldY) > .004f) { toldX = leanX; toldY = leanY; onTurn?.invoke() }
    }

    override fun onAccuracyChanged(sensor: Sensor, value: Int) {
        if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) { accuracy = value; publish() }
    }

    private fun publish() {
        if (!strength.isNaN()) {
            // With a known location, compare to the model. Without one, use the range found on Earth.
            val off = if (!expected.isNaN()) abs(strength - expected) / expected
            else if (strength in 22f..67f) 0f else 1f
            disturbed = off > if (disturbed) 0.28f else 0.38f
        }
        val next = HeadingStatus(
            state = when {
                magnetic.isNaN() -> if (tilted) CompassState.TILT else CompassState.WAITING
                tilted -> CompassState.TILT
                disturbed && game != null && fusion.alone < HeadingFusion.TRUST -> CompassState.HOLDING
                disturbed -> CompassState.INTERFERENCE
                accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE || accuracy == SensorManager.SENSOR_STATUS_NO_CONTACT -> CompassState.UNCALIBRATED
                accuracy == SensorManager.SENSOR_STATUS_ACCURACY_LOW -> CompassState.ROUGH
                else -> CompassState.OK
            },
            errorDeg = errorDeg?.let { Math.round(it).toFloat() },
            fieldUt = if (strength.isNaN()) null else Math.round(strength).toFloat(),
            expectedUt = if (expected.isNaN()) null else Math.round(expected).toFloat(),
        )
        if (next != _status.value) _status.value = next
    }

    companion object {
        private fun model(lat: Double, lon: Double, alt: Double?, time: Long) =
            GeomagneticField(lat.toFloat(), lon.toFloat(), (alt ?: 0.0).toFloat(), time)

        /** Angle between magnetic and true north here, from the World Magnetic Model built into Android. */
        fun declination(lat: Double, lon: Double, alt: Double?, time: Long): Float = model(lat, lon, alt, time).declination
    }
}
