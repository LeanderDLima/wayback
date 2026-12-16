package com.leanderdlima.wayback.rig

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshotFlow
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.CompassState
import com.leanderdlima.wayback.core.Fix
import com.leanderdlima.wayback.core.FixPolicy
import com.leanderdlima.wayback.core.Geo
import com.leanderdlima.wayback.core.GpsState
import com.leanderdlima.wayback.core.Estimator
import com.leanderdlima.wayback.dial.Motion
import com.leanderdlima.wayback.sensor.Compass
import com.leanderdlima.wayback.sensor.FixSource
import com.leanderdlima.wayback.sensor.Hardware
import com.leanderdlima.wayback.sensor.HeadingSource
import com.leanderdlima.wayback.sensor.HeadingStatus
import com.leanderdlima.wayback.sensor.Parts
import com.leanderdlima.wayback.sensor.Positions
import java.util.Random
import kotlin.math.cos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** WAYBACK DEV: the real app on hardware that can be told to lie. */
object Rig {
    lateinit var compass: SimCompass; private set
    lateinit var positions: SimPositions; private set

    fun hardware(app: Application): Hardware {
        compass = SimCompass(HeadingSource(app))
        positions = SimPositions(FixSource(app), compass)
        return Hardware(positions, compass)
    }

    @Composable
    fun Bench(vm: WaybackModel, motion: Motion) = TestBench(vm, motion)
}

/** Real GPS until the bench switches it over. */
class SimPositions(private val real: Positions, private val compass: SimCompass) : Positions {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _fix = MutableStateFlow<Fix?>(null)
    private val _sats = MutableStateFlow<Pair<Int, Int>?>(null)
    override val fix: StateFlow<Fix?> = _fix
    override val sats: StateFlow<Pair<Int, Int>?> = _sats
    override var onRaw: ((Fix) -> Unit)? = null
    override val hasGps get() = true
    private var interval = 0L
    private var job: Job? = null
    private val rnd = Random()
    private var wanderN = 0.0
    private var wanderE = 0.0
    /** The bench tells us where the car is, for walking to it. */
    var car: () -> Pair<Double, Double>? = { null }

    init {
        real.onRaw = { if (!SimWorld.on) { onRaw?.invoke(it); SimWorld.note("GPS ±%.0f M".format(it.accuracy)) } }
        scope.launch { real.fix.collect { if (!SimWorld.on) _fix.value = it } }
        scope.launch { real.sats.collect { if (!SimWorld.on) _sats.value = it } }
    }

    override val sky get() = real.sky
    override fun precise() = SimWorld.on || real.precise()
    override fun blocker(): GpsState? = if (SimWorld.on) null else real.blocker()
    override fun lastKnown(): Fix? = if (SimWorld.on) null else real.lastKnown()
    override fun clear() { real.clear(); _fix.value = null }

    override fun listen(intervalMs: Long) {
        if (!SimWorld.on) { job?.cancel(); job = null; interval = intervalMs; real.listen(intervalMs); return }
        if (job != null && interval == intervalMs) return
        real.stop()
        interval = intervalMs
        job?.cancel()
        job = scope.launch {
            var last = SystemClock.elapsedRealtime()
            var said = 0L
            while (true) {
                val now = SystemClock.elapsedRealtime()
                val dt = (now - last) / 1000.0
                last = now
                walk(dt)
                if (now - said >= intervalMs) { said = now; speak(now) }
                delay(100)
            }
        }
    }

    override fun stop() { job?.cancel(); job = null; if (!SimWorld.on) interval = 0; real.stop() }

    /** Flips between real and simulated without restarting the app. */
    fun switch(on: Boolean) {
        val was = interval.takeIf { it > 0 } ?: 1_000L
        stop()
        SimWorld.on = on
        _fix.value = null
        _sats.value = null
        SimWorld.note(if (on) "SIMULATED GPS ON" else "REAL GPS ON")
        listen(was)
    }

    private fun walk(dt: Double) {
        val c = car()
        if (SimWorld.homing && c != null) {
            if (!SimWorld.walkToward(c.first, c.second, dt * maxOf(1.4, SimWorld.pace.toDouble()))) { SimWorld.homing = false; SimWorld.note("WALKED TO THE CAR") }
        } else if (SimWorld.pace > 0) {
            val h = compass.trueNow()
            if (!h.isNaN()) SimWorld.move(h, dt * SimWorld.pace)
        }
    }

    private fun speak(now: Long) {
        if (SimWorld.signal == SimWorld.Signal.LOST) { _sats.value = 0 to 2; return }
        val acc = SimWorld.signal.metres * if (SimWorld.noise) (.85f + rnd.nextFloat() * .4f) else 1f
        // Errors drift instead of jumping, the way the real thing does.
        if (SimWorld.noise) {
            wanderN = wanderN * .88 + rnd.nextGaussian() * acc * .18
            wanderE = wanderE * .88 + rnd.nextGaussian() * acc * .18
        } else { wanderN = 0.0; wanderE = 0.0 }
        emit(wanderN, wanderE, acc, now)
        _sats.value = when (SimWorld.signal) { SimWorld.Signal.GOOD -> 17 to 31; SimWorld.Signal.FAIR -> 9 to 22; else -> 4 to 11 }
    }

    private fun emit(n: Double, e: Double, acc: Float, now: Long) {
        val f = Fix(
            lat = SimWorld.lat + n / Estimator.METRES, lon = SimWorld.lon + e / (Estimator.METRES * cos(Math.toRadians(SimWorld.lat))),
            accuracy = acc, time = System.currentTimeMillis(), elapsed = now, altitude = 4.0, speed = SimWorld.pace, course = compass.trueNow().takeIf { !it.isNaN() }, mock = true,
        )
        _fix.value = FixPolicy.better(_fix.value, f)
        onRaw?.invoke(f)
    }

    /** One reading from 150 m away that claims to be good. The estimator and the smoother should shrug it off. */
    fun spike() { if (SimWorld.on) { emit(120.0, 90.0, 9f, SystemClock.elapsedRealtime()); SimWorld.note("SENT ONE BAD READING, 150 M OFF") } }

    fun now() { if (SimWorld.on) speak(SystemClock.elapsedRealtime()) }
}

/** The real compass, with faults on top, or a hand on the dial. */
class SimCompass(private val real: HeadingSource) : Compass {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _status = MutableStateFlow(real.status.value)
    override val status: StateFlow<HeadingStatus> = _status
    override var onTurn: (() -> Unit)? = null
    override var onStep: (() -> Unit)? = null
    override var displayRotation by real::displayRotation
    override val rate: Float get() = when (SimWorld.turn) { SimWorld.Turn.REAL -> real.rate; SimWorld.Turn.SPIN -> 45f; else -> 0f }
    override val leanX get() = real.leanX
    override val leanY get() = real.leanY
    override val leanZ get() = real.leanZ
    override val gyroHz get() = real.gyroHz
    override val accelHz get() = real.accelHz
    override val wobble get() = real.wobble
    override fun respond(cutoff: Float, beta: Float) = real.respond(cutoff, beta)
    var declination: () -> Float = { 0f }
    private var started = false

    override val parts: Parts get() = if (SimWorld.fault == SimWorld.Fault.NO_COMPASS) real.parts.copy(magnetometer = false, method = "NONE") else real.parts

    override val magnetic: Float
        get() = when {
            SimWorld.fault == SimWorld.Fault.NO_COMPASS -> Float.NaN
            SimWorld.turn == SimWorld.Turn.REAL -> real.magnetic
            else -> Geo.norm360(SimWorld.manual - declination())
        }

    fun trueNow(): Float = magnetic.let { if (it.isNaN()) Float.NaN else Geo.norm360(it + declination()) }

    init {
        real.onTurn = { onTurn?.invoke() }
        real.onStep = {
            SimWorld.steps++
            SimWorld.note("STEP ${SimWorld.steps}")
            if (SimWorld.on && SimWorld.stepMetres > 0) trueNow().let { if (!it.isNaN()) SimWorld.move(it, SimWorld.stepMetres.toDouble()) }
            onStep?.invoke()
        }
        scope.launch { real.status.collect { publish() } }
        scope.launch { snapshotFlow { Triple(SimWorld.fault, SimWorld.turn, SimWorld.manual) }.collect { publish(); onTurn?.invoke() } }
        scope.launch {
            var last = SystemClock.elapsedRealtime()
            while (true) {
                val spinning = started && SimWorld.turn == SimWorld.Turn.SPIN
                delay(if (spinning) 16 else 250)
                val now = SystemClock.elapsedRealtime()
                if (spinning) SimWorld.manual = Geo.norm360(SimWorld.manual + (now - last) * .045f)
                last = now
            }
        }
    }

    fun fakeStep() { real.onStep?.invoke() }

    private fun publish() {
        val s = real.status.value
        val calm = if (SimWorld.turn == SimWorld.Turn.REAL) s else HeadingStatus(CompassState.OK, 4f, 44f)
        _status.value = when (SimWorld.fault) {
            SimWorld.Fault.NONE -> calm
            SimWorld.Fault.HOLD -> calm.copy(state = CompassState.HOLDING, fieldUt = 112f)
            SimWorld.Fault.STEEL -> calm.copy(state = CompassState.INTERFERENCE, fieldUt = 112f)
            SimWorld.Fault.UNCALIBRATED -> calm.copy(state = CompassState.UNCALIBRATED)
            SimWorld.Fault.TILTED -> calm.copy(state = CompassState.TILT)
            SimWorld.Fault.NO_COMPASS -> HeadingStatus(CompassState.ABSENT)
        }
    }

    override fun start() { started = true; real.start() }
    override fun stop() { started = false; real.stop() }
    override fun calibrateFor(fix: Fix) = real.calibrateFor(fix)
}
