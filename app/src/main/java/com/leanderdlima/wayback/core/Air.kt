package com.leanderdlima.wayback.core

import kotlin.math.abs

/** Air pressure over the last day, from the moments the app was open. Nothing measures while it is closed. */
object Air {
    data class Sample(val at: Long, val hpa: Float, val altitude: Float? = null)
    enum class Way { FALLING, STEADY, RISING }
    data class Trend(val way: Way, val change: Float, val hours: Float)

    const val KEEP = 24 * 3_600_000L
    private const val GAP = 10 * 60_000L
    /** Air has a daily tide of its own, close to this much near the equator. Less than it is not weather. */
    private const val TELLING = 2.5f

    fun add(all: List<Sample>, s: Sample): List<Sample> {
        val last = all.lastOrNull()
        if (last != null && s.at - last.at in 0 until GAP) return all
        // A clock that was set back would leave samples in the future.
        return all.filter { it.at < s.at && s.at - it.at <= KEEP } + s
    }

    /** What the air did over about three hours. Null when there is nothing to compare, or a hill could be to blame. */
    fun trend(all: List<Sample>, now: Long): Trend? {
        val b = all.lastOrNull()?.takeIf { now - it.at < 30 * 60_000 } ?: return null
        val a = all.filter { b.at - it.at in 2 * 3_600_000L..5 * 3_600_000L }.minByOrNull { abs(b.at - it.at - 3 * 3_600_000L) } ?: return null
        // GPS height is only good to some metres, so anything but the same height says nothing.
        if (a.altitude == null || b.altitude == null || abs(a.altitude - b.altitude) > 25f) return null
        val d = b.hpa - a.hpa; val h = (b.at - a.at) / 3_600_000f; val per3 = d * 3 / h
        return Trend(if (per3 <= -TELLING) Way.FALLING else if (per3 >= TELLING) Way.RISING else Way.STEADY, d, h)
    }

    fun write(all: List<Sample>) = all.joinToString(";") { "${it.at},${it.hpa},${it.altitude ?: ""}" }
    fun read(text: String): List<Sample> = text.split(';').mapNotNull { r ->
        val p = r.split(','); Sample(p.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null, p.getOrNull(1)?.toFloatOrNull() ?: return@mapNotNull null, p.getOrNull(2)?.toFloatOrNull())
    }
}
