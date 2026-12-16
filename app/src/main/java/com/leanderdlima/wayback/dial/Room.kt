package com.leanderdlima.wayback.dial

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The room the phone is in, seen from the phone. Its lamps hang in the world, so turning *and* tilting the phone
 * moves their reflections, the way they move over a real object in your hand.
 *
 * Screen axes: x right, y down, z out of the glass towards you.
 */
class Room {
    /** Straight up, the big lamp on the ceiling to the north-west, and the strip on the wall to the south-east. */
    val up = floatArrayOf(0f, 0f, 1f)
    val key = FloatArray(3)
    val strip = FloatArray(3)

    /** [x], [y], [z]: which way is up, as right, top and out of the screen. [heading] in degrees. */
    fun set(heading: Float, x: Float, y: Float, z: Float) {
        val d = sqrt(x * x + y * y + z * z).takeIf { it > .1f } ?: 1f
        up[0] = x / d; up[1] = -y / d; up[2] = z / d
        // Forward is the top edge when flat and the back of the phone when upright. This is both, levelled.
        val u = up
        val k = -u[1] - u[2]
        var fx = -k * u[0]; var fy = -1f - k * u[1]; var fz = -1f - k * u[2]
        val n = max(1e-3f, sqrt(fx * fx + fy * fy + fz * fz)); fx /= n; fy /= n; fz /= n
        val rx = u[1] * fz - u[2] * fy; val ry = u[2] * fx - u[0] * fz; val rz = u[0] * fy - u[1] * fx
        fun hang(o: FloatArray, azimuth: Float, height: Float) {
            val a = Math.toRadians((azimuth - heading).toDouble())
            val flat = sqrt(1 - height * height); val c = cos(a).toFloat() * flat; val s = sin(a).toFloat() * flat
            o[0] = fx * c + rx * s + u[0] * height; o[1] = fy * c + ry * s + u[1] * height; o[2] = fz * c + rz * s + u[2] * height
        }
        hang(key, -46f, .70f); hang(strip, 126f, .62f)
    }
}
