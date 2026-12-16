package com.leanderdlima.wayback.core

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Units { METRIC, IMPERIAL }

/** Formats measurements without claiming more precision than the GPS has. */
object Readout {
    data class Measure(val digits: String, val unit: String) {
        override fun toString() = "$digits $unit"
    }

    private const val FEET = 3.28084

    /**
     * Inside the error circle the true distance is unknowable, so it reads "<12".
     * With a poor fix it is rounded to tens and marked "~".
     */
    fun distance(metres: Double, margin: Float, units: Units): Measure {
        val small = if (units == Units.METRIC) metres else metres * FEET
        val err = if (units == Units.METRIC) margin.toDouble() else margin * FEET
        val unit = if (units == Units.METRIC) "M" else "FT"
        if (metres <= margin) return Measure("<" + grouped(err), unit)
        val (limit, per, big) = if (units == Units.METRIC) Triple(1000.0, 1000.0, "KM") else Triple(1000.0, 5280.0, "MI")
        if (small >= limit) {
            val v = small / per
            return Measure(String.format(Locale.US, if (v >= 9.95) "%.0f" else if (v >= 0.995) "%.1f" else "%.2f", v), big)
        }
        return if (margin > 25f) Measure("~" + (small / 10).roundToInt() * 10, unit)
        else Measure(small.roundToInt().toString(), unit)
    }

    fun error(metres: Float, units: Units): String =
        "±" + if (units == Units.METRIC) grouped(metres.toDouble()) + " M" else grouped(metres * FEET) + " FT"

    private fun grouped(v: Double): String = kotlin.math.ceil(v).toInt().coerceAtLeast(1).toString()

    /** Five decimals is about a metre, which is already optimistic. */
    fun lat(v: Double) = String.format(Locale.US, "%.5f° %s", abs(v), if (v >= 0) "N" else "S")
    fun lon(v: Double) = String.format(Locale.US, "%.5f° %s", abs(v), if (v >= 0) "E" else "W")

    fun age(ms: Long): String {
        val s = ms / 1000
        return when {
            s < 60 -> "$s S"
            s < 3600 -> "${s / 60} MIN"
            s < 86_400 -> "${s / 3600} H ${(s % 3600) / 60} MIN"
            else -> "${s / 86_400} D ${(s % 86_400) / 3600} H"
        }
    }

    /** Parked time, like a mission clock. */
    fun clock(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        val d = s / 86_400
        val hms = String.format(Locale.US, "%02d:%02d:%02d", s % 86_400 / 3600, s % 3600 / 60, s % 60)
        return if (d > 0) "T+${d}D $hms" else "T+$hms"
    }
}
