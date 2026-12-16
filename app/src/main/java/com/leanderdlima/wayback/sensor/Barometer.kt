package com.leanderdlima.wayback.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.exp

/** Air pressure, for telling floors apart. No permission needed. Many cheaper phones do not have one. */
class Barometer(context: Context) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_PRESSURE)
    private var running = false
    private var lastNs = 0L
    val fitted get() = sensor != null

    /** Steadied over about a second. NaN until known. */
    var hpa = Float.NaN; private set

    fun start() { if (!running && sensor != null) { running = true; sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL) } }
    fun stop() { if (running) { running = false; sm.unregisterListener(this); hpa = Float.NaN; lastNs = 0 } }

    override fun onSensorChanged(e: SensorEvent) {
        val v = e.values[0]
        if (v !in 300f..1100f) return
        val dt = if (lastNs == 0L) 0f else (e.timestamp - lastNs) / 1e9f
        lastNs = e.timestamp
        hpa = if (hpa.isNaN()) v else hpa + (v - hpa) * (1 - exp(-dt.coerceAtLeast(0f) / 1.2f))
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
