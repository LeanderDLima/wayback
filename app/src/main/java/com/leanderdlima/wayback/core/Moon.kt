package com.leanderdlima.wayback.core

import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Where the moon is and how much of it is lit, from the place and the clock alone. Good to about half a degree, its own width. */
object Moon {
    /**
     * Degrees from true north and above the horizon. [lit] is the share of its face in sunlight, 0 to 1. [limb] is
     * where its bright edge is, degrees clockwise from the top as you stand facing it.
     */
    data class Position(val bearing: Float, val height: Float, val lit: Float, val limb: Float)

    fun at(lat: Double, lon: Double, wallMs: Long): Position {
        fun r(d: Double) = Math.toRadians(d)
        val d = wallMs / 86_400_000.0 + 2440587.5 - 2451545.0
        // Its mean place, then the pulls that matter: its own oval path, the sun's, and the tilt of its orbit.
        val l = 218.3165 + 13.17639648 * d
        val e = r(297.8502 + 12.19074912 * d); val s = r(357.5291 + .98560028 * d); val m = r(134.9634 + 13.06499295 * d); val f = r(93.2721 + 13.22935024 * d)
        val lng = r(l + 6.289 * sin(m) + 1.274 * sin(2 * e - m) + .658 * sin(2 * e) + .214 * sin(2 * m) - .186 * sin(s) - .114 * sin(2 * f) +
            .059 * sin(2 * e - 2 * m) + .057 * sin(2 * e - s - m) + .053 * sin(2 * e + m) + .046 * sin(2 * e - s) - .041 * sin(s - m) - .035 * sin(e) - .030 * sin(s + m))
        val lt = r(5.128 * sin(f) + .281 * sin(m + f) + .278 * sin(m - f) + .173 * sin(2 * e - f) + .055 * sin(2 * e + f - m) + .046 * sin(2 * e - f - m))
        val o = r(23.439 - 3.6e-7 * d)
        val ra = atan2(sin(lng) * cos(o) - tan(lt) * sin(o), cos(lng))
        val dec = asin(sin(lt) * cos(o) + cos(lt) * sin(o) * sin(lng))
        val h = r((18.697374558 + 24.06570982441908 * d).mod(24.0) * 15 + lon) - ra
        val up = asin(sin(r(lat)) * sin(dec) + cos(r(lat)) * cos(dec) * cos(h))
        val az = atan2(-sin(h), tan(dec) * cos(r(lat)) - sin(r(lat)) * cos(h))
        val sun = Sun.at(lat, lon, wallMs)
        val su = r(sun.height.toDouble()); val turn = r(sun.bearing.toDouble()) - az
        val apart = acos((sin(su) * sin(up) + cos(su) * cos(up) * cos(turn)).coerceIn(-1.0, 1.0))
        val limb = atan2(cos(su) * sin(turn), cos(up) * sin(su) - sin(up) * cos(su) * cos(turn))
        return Position(
            Geo.norm360(Math.toDegrees(az).toFloat()),
            // It is near enough that you see it from the side: up to a degree lower than from the middle of the earth.
            (Math.toDegrees(up) - .95 * cos(up)).toFloat(),
            ((1 - cos(apart)) / 2).toFloat(), Geo.norm360(Math.toDegrees(limb).toFloat()),
        )
    }
}

/** Which of the two lights the dial, and how much of it is left. The moon waits until the sun's last glow has gone. */
object Sky {
    /** 1 while the sun is up, then down to 0 as the glow goes, when it is 6 degrees under. */
    fun sun(height: Float) = ease((height + 6f) / 5.2f)
    /** Comes up over the first three degrees. */
    fun moon(height: Float) = ease((height + .5f) / 3f)
    /** 0 on the horizon, 1 once the sun is high enough to have lost its colour. */
    fun high(height: Float) = ease(height / 14f)
    fun moonlit(sun: Sun.Position?, moon: Moon.Position?) = sun != null && moon != null && sun(sun.height) <= 0f && moon(moon.height) > 0f
    private fun ease(v: Float) = v.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
}
