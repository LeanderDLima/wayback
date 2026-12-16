package com.leanderdlima.wayback.core

import kotlin.math.atan2
import kotlin.math.hypot

/** Turns a device-to-world rotation matrix into "which way is forward". */
object Attitude {
    const val ROT_0 = 0
    const val ROT_90 = 1
    const val ROT_180 = 2
    const val ROT_270 = 3

    /**
     * Magnetic azimuth in degrees, or NaN when the phone is held so that no direction is "forward".
     *
     * Flat in the hand, forward is the top edge of the screen. Held up like a camera, the top edge
     * points at the sky and is useless, so forward becomes the back of the phone. In between, both
     * agree, and we blend.
     *
     * [m] is the row-major 3x3 matrix from SensorManager (world axes: east, north, up).
     * [displayRotation] is Surface.ROTATION_*, so landscape works too.
     */
    fun azimuth(m: FloatArray, displayRotation: Int): Float {
        var ux = 0f
        var uy = 0f
        when (displayRotation) {
            ROT_90 -> ux = 1f
            ROT_180 -> uy = -1f
            ROT_270 -> ux = -1f
            else -> uy = 1f
        }
        val topE = m[0] * ux + m[1] * uy
        val topN = m[3] * ux + m[4] * uy
        val topUp = m[6] * ux + m[7] * uy
        if (topUp < -0.8f) return Float.NaN // upside down, pointing at the floor

        val w = smooth((topUp - 0.60f) / 0.30f)
        val e = topE * (1 - w) - m[2] * w
        val n = topN * (1 - w) - m[5] * w
        if (hypot(e, n) < 0.15f) return Float.NaN
        return Geo.norm360(Math.toDegrees(atan2(e, n).toDouble()).toFloat())
    }

    /** How far the screen leans: x to the right edge, y to the top edge, each -1..1. */
    fun lean(m: FloatArray, displayRotation: Int): Pair<Float, Float> {
        val x = m[6]; val y = m[7]
        return when (displayRotation) { ROT_90 -> -y to x; ROT_180 -> -x to -y; ROT_270 -> y to -x; else -> x to y }
    }

    /** Angle between the screen and level ground, 0 flat to 180 face down, from the three parts of "up". */
    fun tilt(x: Float, y: Float, z: Float): Float = Math.toDegrees(atan2(hypot(x, y), z).toDouble()).toFloat()

    private fun smooth(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }
}
