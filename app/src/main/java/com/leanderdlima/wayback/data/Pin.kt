package com.leanderdlima.wayback.data

import com.leanderdlima.wayback.core.PlusCode
import java.util.Locale
import kotlin.math.ceil

/** Any place that is not the car: a hotel, a tent, where your friends are. It never replaces the car. */
data class Pin(val id: Long = 0, val name: String, val lat: Double, val lon: Double, val accuracy: Float? = null, val created: Long = 0) {
    val code get() = PlusCode.encode(lat, lon)

    /** What goes in the QR code. Any phone's camera can read it, and any map app understands it, with no signal. */
    fun geo(): String = String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f", lat, lon, lat, lon) + if (name.isBlank()) "" else "(${name.filter { it.isLetterOrDigit() || it in " -'." }.trim().replace(" ", "+")})"

    companion object {
        private const val N = """(-?\d{1,3}(?:\.\d+)?)"""
        private val PLACE = Regex("""$N\s*,\s*$N""")
        private val LABEL = Regex("""\(([^)]*)\)""")

        /** Reads a geo: link from a code or another app. Null when there is no usable point in it. */
        fun from(link: String): Pin? {
            if (!link.startsWith("geo:", ignoreCase = true)) return null
            val head = link.drop(4).substringBefore('?')
            val q = link.substringAfter('?', "").split('&').firstOrNull { it.startsWith("q=") }?.drop(2).orEmpty().let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault("") }
            fun point(s: String) = PLACE.find(s)?.takeIf { it.range.first == 0 }?.let { it.groupValues[1].toDouble() to it.groupValues[2].toDouble() }
            // "geo:0,0?q=…" means: only the second part counts.
            val at = (point(q) ?: point(head)?.takeIf { it != 0.0 to 0.0 }) ?: return null
            if (at.first !in -90.0..90.0 || at.second !in -180.0..180.0) return null
            return Pin(name = LABEL.find(q)?.groupValues?.get(1).orEmpty().trim().take(Limits.NAME), lat = at.first, lon = at.second)
        }
    }
}

/** What a garage charges. Most count every hour you start, so this does too. An estimate, and called one. */
object Cost {
    fun now(stayedMs: Long, rate: Double?, freeMin: Int?): Double? {
        if (rate == null || rate <= 0) return null
        val paid = stayedMs - (freeMin ?: 0) * 60_000L
        return if (paid <= 0) 0.0 else ceil(paid / 3_600_000.0) * rate
    }

    /** When the next hour starts to count. */
    fun next(created: Long, freeMin: Int?, now: Long): Long { val from = created + (freeMin ?: 0) * 60_000L; return if (now < from) from + 1000 else from + ((now - from) / 3_600_000 + 1) * 3_600_000 + 1000 }

    fun text(v: Double, currency: String): String = "${if (v % 1.0 == 0.0) v.toLong().toString() else String.format(Locale.US, "%.2f", v)} $currency"

    fun parse(t: String): Double? = t.replace(',', '.').trim().toDoubleOrNull()?.takeIf { it > 0 && it < 100_000 }
}
