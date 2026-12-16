package com.leanderdlima.wayback.core

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Pure navigation math. No Android types, so all of it is unit tested. */
object Geo {
    private const val EARTH_M = 6_371_008.8

    /** Straight-line (great circle) distance in metres. */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val a = sin((p2 - p1) / 2).let { it * it } +
            cos(p1) * cos(p2) * sin(Math.toRadians(lon2 - lon1) / 2).let { it * it }
        return 2 * EARTH_M * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    /** Initial bearing from point 1 to point 2, degrees clockwise from true north. */
    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return norm360(Math.toDegrees(atan2(y, x)).toFloat())
    }

    fun norm360(deg: Float): Float {
        val r = deg % 360f
        val n = if (r < 0) r + 360f else r
        return if (n >= 360f) 0f else n
    }

    /** Shortest signed turn from [from] to [to], in -180..180. Positive is clockwise. */
    fun delta(from: Float, to: Float): Float {
        val d = norm360(to - from)
        return if (d > 180f) d - 360f else d
    }

    private val points = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    fun cardinal(deg: Float): String = points[((norm360(deg) + 22.5f) / 45f).toInt() % 8]

    /** "038". Rounded first, so 359.6 reads 000 and never 360. */
    fun degrees(deg: Float): String =
        (Math.round(norm360(deg)) % 360).toString().padStart(3, '0')

    /**
     * Degrees of doubt in a bearing when each end of the line may be off by [margin] metres.
     * 90 means the target could be in any direction in front of you, or you are standing on it.
     */
    fun bearingDoubt(distance: Double, margin: Double): Float =
        if (distance <= margin) 180f
        else Math.toDegrees(asin((margin / distance).coerceIn(0.0, 1.0))).toFloat()

    fun within(a: Float, b: Float, tolerance: Float) = abs(delta(a, b)) <= tolerance
}
