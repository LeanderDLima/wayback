package com.leanderdlima.wayback.core

import kotlin.math.cos
import kotlin.math.hypot

/**
 * Turns several readings taken beside the car into one position.
 *
 * Bad readings are dropped, not averaged in. The stated accuracy is that of the best reading used:
 * GPS errors drift together, so ten readings of ±6 m do not make one of ±2 m.
 */
class Estimator {
    data class Estimate(val lat: Double, val lon: Double, val accuracy: Float, val used: Int, val heard: Int, val best: Fix)

    private val readings = ArrayList<Fix>()
    val heard get() = readings.size

    fun add(f: Fix) { if (readings.none { it.elapsed == f.elapsed && it.lat == f.lat && it.lon == f.lon }) readings += f }

    fun estimate(): Estimate? {
        val best = readings.minByOrNull { it.accuracy } ?: return null
        val close = readings.filter { it.accuracy <= best.accuracy * 1.6f + 1f }
        val kx = METRES * cos(Math.toRadians(best.lat))
        val pts = close.map { Triple((it.lon - best.lon) * kx, (it.lat - best.lat) * METRES, it) }
        val kept = if (pts.size < 3) pts else {
            val mx = median(pts.map { it.first })
            val my = median(pts.map { it.second })
            pts.filter { hypot(it.first - mx, it.second - my) <= maxOf(6.0, it.third.accuracy * 1.5) }.ifEmpty { pts }
        }
        var w = 0.0; var x = 0.0; var y = 0.0
        for ((px, py, f) in kept) {
            val k = 1.0 / (f.accuracy * f.accuracy)
            w += k; x += px * k; y += py * k
        }
        val top = kept.minByOrNull { it.third.accuracy }!!.third
        return Estimate(best.lat + y / w / METRES, best.lon + x / w / kx, top.accuracy, kept.size, readings.size, top)
    }

    private fun median(v: List<Double>) = v.sorted().let { if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }

    companion object { const val METRES = 111_195.0 }
}

/** Steadies the walker's position, so one jumpy reading cannot throw the arrow sideways. */
class Smoother {
    private var fix: Fix? = null
    private var variance = 0.0

    fun reset() { fix = null }

    fun push(f: Fix): Fix {
        val p = fix
        val gap = if (p == null) 0.0 else (f.elapsed - p.elapsed) / 1000.0
        val r = (f.accuracy * f.accuracy).toDouble()
        // Half a kilometre in a second is not a walk. The first reading was an old one, so start over.
        val lost = p != null && Geo.distance(p.lat, p.lon, f.lat, f.lon) > 500 + f.accuracy
        if (p == null || lost || gap < 0 || gap > 15) { variance = r; return f.also { fix = it } }
        variance += gap * WALK * WALK
        val k = variance / (variance + r)
        variance *= 1 - k
        return f.copy(lat = p.lat + k * (f.lat - p.lat), lon = p.lon + k * (f.lon - p.lon)).also { fix = it }
    }

    /** A step was felt between two readings: move now, and let the next reading have the last word. */
    fun walk(heading: Float, metres: Double): Fix? {
        val p = fix ?: return null
        val a = Math.toRadians(heading.toDouble())
        variance += .4
        return p.copy(lat = p.lat + metres * cos(a) / Estimator.METRES, lon = p.lon + metres * kotlin.math.sin(a) / (Estimator.METRES * cos(Math.toRadians(p.lat)))).also { fix = it }
    }

    private companion object { const val WALK = 2.6 }
}
