package com.leanderdlima.wayback.core

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * How sure the instrument is about the arrow. The arrow is drawn from this:
 * solid pixels, dithered pixels, outline, or not at all.
 */
enum class Confidence { SOLID, ROUGH, GHOST, NONE }

/** HOLDING: the magnetic field is disturbed, and the gyroscope is carrying the direction meanwhile. */
enum class CompassState { ABSENT, WAITING, OK, ROUGH, UNCALIBRATED, INTERFERENCE, HOLDING, TILT, GPS_COURSE }

enum class Reason {
    NONE, NO_COORDS, NO_PERMISSION, APPROXIMATE, OFF, ABSENT, SEARCHING, STALE, ESTIMATED, INSIDE_MARGIN, WEAK,
    NO_COMPASS, CALIBRATE, INTERFERENCE, HOLDING, TILT, ARRIVED
}

data class Guidance(
    val gps: GpsState,
    val compass: CompassState,
    /** Metres, or null when there is nothing honest to show. */
    val distance: Double?,
    /** Degrees from true north, or null. */
    val bearing: Float?,
    /** Both GPS errors combined, metres. */
    val margin: Float?,
    /** Half-width of the bearing doubt, degrees. */
    val doubt: Float,
    val confidence: Confidence,
    val arrived: Boolean,
    val reason: Reason,
) {
    val insideMargin get() = distance != null && margin != null && distance <= margin
}

object Guide {
    const val ARRIVE_M = 12.0
    const val ARRIVE_MAX_MARGIN = 25f

    fun compute(
        targetLat: Double?,
        targetLon: Double?,
        targetError: Float,
        fix: Fix?,
        gps: GpsState,
        compass: CompassState,
        headingErrorDeg: Float?,
        wasArrived: Boolean,
        now: Long,
        arriveM: Double = ARRIVE_M,
    ): Guidance {
        if (targetLat == null || targetLon == null) {
            return Guidance(gps, compass, null, null, null, 0f, Confidence.NONE, false, Reason.NO_COORDS)
        }
        if (fix == null) {
            return Guidance(gps, compass, null, null, null, 0f, Confidence.NONE, false, gpsReason(gps))
        }
        val here = fix.accuracy + if (gps == GpsState.STALE) (fix.ageMs(now) / 1000f * FixPolicy.DRIFT).coerceAtMost(500f) else 0f
        val margin = sqrt(here * here + targetError * targetError)
        val d = Geo.distance(fix.lat, fix.lon, targetLat, targetLon)
        val b = Geo.bearing(fix.lat, fix.lon, targetLat, targetLon)
        val positionDoubt = Geo.bearingDoubt(d, margin.toDouble())
        val compassDoubt = (headingErrorDeg ?: 0f) + if (compass == CompassState.HOLDING) 5f else 0f
        val doubt = (positionDoubt + compassDoubt).coerceAtMost(180f)

        // Arrival needs a fresh, tight fix. A bad one can sit on top of the car by pure luck.
        val fresh = gps == GpsState.LIVE && margin <= ARRIVE_MAX_MARGIN
        val reach = maxOf(arriveM, margin.toDouble()) * if (wasArrived) 1.6 else 1.0
        val arrived = fresh && d <= reach

        val compassDead = compass == CompassState.ABSENT || compass == CompassState.WAITING
        val confidence = when {
            compassDead -> Confidence.NONE
            gps != GpsState.LIVE && gps != GpsState.WEAK && gps != GpsState.ESTIMATED -> Confidence.GHOST
            d <= margin || doubt > 60f -> Confidence.GHOST
            compass == CompassState.UNCALIBRATED || compass == CompassState.TILT -> Confidence.GHOST
            gps == GpsState.WEAK || gps == GpsState.ESTIMATED || doubt > 25f -> Confidence.ROUGH
            compass == CompassState.ROUGH || compass == CompassState.INTERFERENCE ||
                compass == CompassState.GPS_COURSE -> Confidence.ROUGH
            else -> Confidence.SOLID
        }
        val reason = when {
            arrived -> Reason.ARRIVED
            gps != GpsState.LIVE && gps != GpsState.WEAK -> gpsReason(gps)
            d <= margin -> Reason.INSIDE_MARGIN
            compass == CompassState.ABSENT -> Reason.NO_COMPASS
            compass == CompassState.TILT -> Reason.TILT
            compass == CompassState.UNCALIBRATED -> Reason.CALIBRATE
            compass == CompassState.INTERFERENCE -> Reason.INTERFERENCE
            gps == GpsState.WEAK -> Reason.WEAK
            compass == CompassState.HOLDING -> Reason.HOLDING
            else -> Reason.NONE
        }
        return Guidance(gps, compass, d, b, margin, doubt, confidence, arrived, reason)
    }

    /** Clearly away from a car you have just parked. The same slack as staying arrived, so the two never argue. */
    fun left(distance: Double, margin: Float, arriveM: Double = ARRIVE_M) = distance > maxOf(arriveM, margin.toDouble()) * 1.6
    /** With no GPS to say so, this many steps will do. About 20 metres. */
    const val LEFT_STEPS = 30
    /** The phone was put away for this long. Whoever takes it out again is on the way back. */
    const val LEFT_MS = 5 * 60_000L

    private fun gpsReason(gps: GpsState) = when (gps) {
        GpsState.NO_PERMISSION -> Reason.NO_PERMISSION
        GpsState.APPROXIMATE -> Reason.APPROXIMATE
        GpsState.OFF -> Reason.OFF
        GpsState.ABSENT -> Reason.ABSENT
        GpsState.STALE -> Reason.STALE
        GpsState.ESTIMATED -> Reason.ESTIMATED
        else -> Reason.SEARCHING
    }

    /** "26° right". [relative] is target bearing minus heading. */
    fun turn(relative: Float): String {
        val d = Geo.delta(0f, relative)
        val a = Math.round(abs(d))
        return when {
            a <= 6 -> "Straight ahead"
            a >= 165 -> "Behind you"
            else -> "$a° ${if (d > 0) "right" else "left"}"
        }
    }
}

/**
 * The one big reading. Always in the same place, always the most useful thing that is actually known:
 * the GPS error before parking, the distance on the way back, and the painted level when GPS fails.
 */
data class Headline(val label: String, val value: String, val unit: String = "")

object Headlines {
    fun pick(g: Guidance?, accuracy: Float?, garage: List<Pair<String, String>>, units: Units, metres: Double?): Headline {
        if (g == null) return Headline(
            "GPS ERROR", accuracy?.let { Readout.error(it, units).substringBefore(' ') } ?: "--", if (accuracy == null) "" else if (units == Units.METRIC) "M" else "FT",
        )
        val trusted = g.distance != null && g.margin != null &&
            (g.gps == GpsState.LIVE || g.gps == GpsState.WEAK || g.gps == GpsState.ESTIMATED)
        // At the car, the paint on the pillar is worth more than another metre of GPS.
        if (trusted && g.arrived) wall(garage, listOf("SLOT", "PILLAR", "ROW", "LEVEL", "ZONE"))?.let { return it }
        if (trusted) return Readout.distance(if (g.insideMargin) 0.0 else metres ?: g.distance!!, g.margin!!, units).let { Headline("STRAIGHT LINE", it.digits, it.unit) }
        wall(garage, listOf("LEVEL", "ZONE", "PILLAR", "SLOT", "ROW"))?.let { return it }
        if (g.distance != null && g.margin != null) return Readout.distance(g.distance, g.margin, units).let { Headline("LAST KNOWN", it.digits, it.unit) }
        return Headline("DISTANCE", "--")
    }

    private fun wall(garage: List<Pair<String, String>>, order: List<String>): Headline? =
        order.firstNotNullOfOrNull { n -> garage.firstOrNull { it.first == n && it.second.length <= 5 } }?.let { Headline(it.first, it.second) }
}
