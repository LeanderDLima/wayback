package com.leanderdlima.wayback.core

/** One real position from Android's location hardware. */
data class Fix(
    val lat: Double,
    val lon: Double,
    val accuracy: Float,
    /** Wall clock, ms. */
    val time: Long,
    /** Monotonic clock, ms. Ages are always measured on this one. */
    val elapsed: Long,
    val altitude: Double? = null,
    val speed: Float? = null,
    val course: Float? = null,
    /** True when a fake-GPS app supplied it. Shown, never hidden. */
    val mock: Boolean = false,
) {
    fun ageMs(now: Long) = (now - elapsed).coerceAtLeast(0)
}

enum class GpsState {
    /** Not asked yet, or refused. */ NO_PERMISSION,
    /** Only "approximate" was granted: good to a kilometre or two, useless for a car. */ APPROXIMATE,
    /** Location is switched off for the whole phone. */ OFF,
    /** The phone has no positioning hardware. */ ABSENT,
    /** Listening, nothing heard yet. */ SEARCHING,
    LIVE,
    /** Live, but the error circle is big. */ WEAK,
    /** GPS is gone, and steps plus compass carry the last fix forward. Always labelled. */ ESTIMATED,
    /** Had a fix, lost it. The old one is still on screen and labelled. */ STALE,
}

object FixPolicy {
    const val STALE_MS = 12_000L
    const val WEAK_M = 25f
    /** Walking pace plus a bit. An old fix gets this much worse every second. */
    const val DRIFT = 1.5f

    /** Keep the better of two fixes, so a lazy indoor source never overwrites a sharp GPS one. */
    fun better(current: Fix?, next: Fix): Fix {
        if (current == null) return next
        if (next.elapsed < current.elapsed) return current
        val gap = (next.elapsed - current.elapsed) / 1000f
        // A weak signal is news too. Holding out for a better one would look like no signal at all.
        if (gap > 5f) return next
        return if (next.accuracy <= current.accuracy * 1.3f + 2f + gap * DRIFT) next else current
    }

    fun state(base: GpsState?, fix: Fix?, now: Long): GpsState = when {
        base != null -> base
        fix == null -> GpsState.SEARCHING
        fix.ageMs(now) > STALE_MS -> GpsState.STALE
        fix.accuracy > WEAK_M -> GpsState.WEAK
        else -> GpsState.LIVE
    }
}

/** When to stop improving a parking position. */
object CapturePolicy {
    const val GOOD_M = 8f
    const val ENOUGH = 4
    const val REFINE_MS = 15_000L
    const val GIVE_UP_MS = 60_000L
    const val LAST_KNOWN_MAX_MS = 5 * 60_000L
    /** Past this many steps the driver has left the car, and later readings describe the lift lobby. */
    const val WALKED_OFF = 6
    /** Last-known fixes come from a moving car, so they go bad quickly. */
    private const val CAR_DRIFT = 3f

    /** How far off the stored point might be, in metres, counting the age of a last-known fix. */
    fun storedError(accuracy: Float, fixAgeMs: Long): Float =
        accuracy + (fixAgeMs / 1000f * CAR_DRIFT).coerceIn(0f, 300f)
}

/** Readings per second from one sensor, counted and not assumed. */
class Pulse {
    private var from = 0L
    private var n = 0
    var hz = 0; private set
    fun beat(ns: Long) {
        if (from == 0L || ns < from) { from = ns; n = 0 }
        n++
        if (ns - from >= 1_000_000_000L) { hz = ((n - 1) * 1e9 / (ns - from)).toInt(); from = ns; n = 1 }
    }
    fun rest() { from = 0; n = 0; hz = 0 }
}

/**
 * How far GPS wanders while you stand still. The accuracy a phone claims is its own opinion. This is measured:
 * if the position moves and your feet did not, the position is wrong.
 */
class Wander {
    private val seen = ArrayDeque<Fix>()

    /** Metres from the middle of the last readings to the furthest. Null while walking, or too early to say. */
    var metres: Double? = null; private set

    fun moved() { seen.clear(); metres = null }

    fun push(f: Fix) {
        if ((f.speed ?: 0f) > .9f) return moved()
        seen.addLast(f)
        while (f.elapsed - seen.first().elapsed > 30_000) seen.removeFirst()
        metres = if (seen.size < 4 || f.elapsed - seen.first().elapsed < 5_000) null else {
            val la = seen.sumOf { it.lat } / seen.size; val lo = seen.sumOf { it.lon } / seen.size
            seen.maxOf { Geo.distance(la, lo, it.lat, it.lon) }
        }
    }
}
