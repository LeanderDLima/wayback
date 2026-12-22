package com.leanderdlima.wayback.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Is it dark in here? Only used to offer the torch. No permission needed. */
class Dusk(context: Context) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_LIGHT)
    val fitted get() = sensor != null
    var dark by mutableStateOf(false); private set
    private var since = 0L
    /** Rounded, and only changed when it is clearly different, so a flickering lamp does not redraw the screen. */
    var lux by mutableStateOf<Int?>(null); private set

    private var running = false

    fun start() { if (!running) sensor?.let { running = true; sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) } }
    fun stop() { if (!running) return; running = false; sm.unregisterListener(this); since = 0; lux = null }

    override fun onSensorChanged(e: SensorEvent) {
        val lux = e.values[0]
        val seen = this.lux
        if (seen == null || kotlin.math.abs(lux - seen) > 1f + seen * .08f) this.lux = lux.toInt()
        val want = if (dark) lux < 25f else lux < 7f
        // A hand over the sensor is not a garage, so it has to last.
        if (want == dark) since = 0 else if (since == 0L) since = e.timestamp else if (e.timestamp - since > 1_500_000_000L) { dark = want; since = 0 }
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
}
