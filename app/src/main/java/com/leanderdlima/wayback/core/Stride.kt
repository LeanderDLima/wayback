package com.leanderdlima.wayback.core

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Counts steps from the raw accelerometer. Android's own step sensor needs the "physical activity"
 * permission, and a parking app has no business asking for that.
 */
class Pedometer(private val onStep: () -> Unit) {
    private var mean = Float.NaN
    private var smooth = 0f
    private var high = false
    private var lastStepNs = 0L
    private var lastNs = 0L

    fun push(x: Float, y: Float, z: Float, ns: Long) {
        val a = sqrt(x * x + y * y + z * z)
        val dt = ((ns - lastNs) / 1e9f).coerceIn(0f, .1f)
        lastNs = ns
        if (mean.isNaN()) { mean = a; return }
        mean += (dt / (1.2f + dt)) * (a - mean)
        smooth += (dt / (.05f + dt)) * (a - mean - smooth)
        if (!high && smooth > 1.1f && ns - lastStepNs > 300_000_000L) {
            high = true
            lastStepNs = ns
            onStep()
        } else if (high && smooth < .2f) high = false
    }
}

/**
 * Carries the last real fix forward by steps and compass while GPS is gone.
 * Its error grows with every metre, it is always labelled, and it gives up before it becomes fiction.
 */
class DeadReckoner {
    private var base: Fix? = null
    private var north = 0.0
    private var east = 0.0
    var steps = 0; private set
    val walked get() = steps * STRIDE

    fun anchor(f: Fix) { base = f; north = 0.0; east = 0.0; steps = 0 }
    fun reset() { base = null; steps = 0 }

    fun step(trueHeading: Float) {
        if (base == null || trueHeading.isNaN()) return
        val a = Math.toRadians(trueHeading.toDouble())
        north += STRIDE * cos(a); east += STRIDE * sin(a); steps++
    }

    val expired get() = walked > MAX_WALK

    /** Null when there is nothing to add to the last fix, or too much guessing in it. */
    fun position(): Fix? {
        val b = base ?: return null
        if (steps == 0 || expired) return null
        return b.copy(
            lat = b.lat + north / Estimator.METRES,
            lon = b.lon + east / (Estimator.METRES * cos(Math.toRadians(b.lat))),
            accuracy = b.accuracy + (walked * DRIFT).toFloat(),
            speed = null, course = null,
        )
    }

    companion object {
        const val STRIDE = 0.72
        const val DRIFT = 0.28
        const val MAX_WALK = 120.0
    }
}
