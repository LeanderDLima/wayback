package com.leanderdlima.wayback.core

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Where the sun is, from the place and the clock alone. Good to a fraction of a degree, and steel can't bend it. */
object Sun {
    /** Degrees from true north, and degrees above the horizon. */
    data class Position(val bearing: Float, val height: Float)

    fun at(lat: Double, lon: Double, wallMs: Long): Position {
        fun r(d: Double) = Math.toRadians(d)
        val d = wallMs / 86_400_000.0 + 2440587.5 - 2451545.0
        val g = r(357.529 + .98560028 * d)
        val l = r(280.459 + .98564736 * d + 1.915 * sin(g) + .020 * sin(2 * g))
        val e = r(23.439 - 3.6e-7 * d)
        val ra = atan2(cos(e) * sin(l), cos(l))
        val dec = asin(sin(e) * sin(l))
        val h = r((18.697374558 + 24.06570982441908 * d).mod(24.0) * 15 + lon) - ra
        val up = asin(sin(r(lat)) * sin(dec) + cos(r(lat)) * cos(dec) * cos(h))
        val az = atan2(-sin(h), tan(dec) * cos(r(lat)) - sin(r(lat)) * cos(h))
        return Position(Geo.norm360(Math.toDegrees(az).toFloat()), Math.toDegrees(up).toFloat())
    }

    /** The next time it crosses the horizon. */
    data class Turn(val rises: Boolean, val at: Long)

    /** Null near the poles, when it does not cross within a day. */
    fun next(lat: Double, lon: Double, from: Long): Turn? {
        // The air bends its light and it is not a point, so the edge shows until the centre is this far under.
        fun up(t: Long) = at(lat, lon, t).height > -.833f
        val now = up(from)
        val step = 10 * 60_000L
        for (i in 1..144) if (up(from + i * step) != now) {
            var a = from + (i - 1) * step; var b = from + i * step
            while (b - a > 5_000) { val m = (a + b) / 2; if (up(m) == now) a = m else b = m }
            return Turn(!now, b)
        }
        return null
    }
}
