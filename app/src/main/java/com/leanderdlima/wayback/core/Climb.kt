package com.leanderdlima.wayback.core

import kotlin.math.abs
import kotlin.math.pow

/**
 * Height from air pressure. GPS height is far too rough for floors, but a barometer feels a single staircase.
 *
 * Only ever a difference between two moments, because the weather moves pressure too. The longer the gap, the less
 * it is worth, so the error grows with time and after about forty minutes there is no answer at all.
 */
data class Climb(val metres: Double, val error: Double) {
    /** Clearly a different floor, and not just air. */
    val telling get() = abs(metres) >= 2.5 && abs(metres) > error + .5

    companion object {
        private const val START = 1.2
        private const val WEATHER_PER_HOUR = 5.0
        private const val LIMIT = 4.6

        /** How far [now] is above [then], in hectopascals. Null when too long ago to say. */
        fun between(then: Float, now: Float, elapsedMs: Long): Climb? {
            if (then !in 300f..1100f || now !in 300f..1100f || elapsedMs < 0) return null
            val error = START + WEATHER_PER_HOUR * elapsedMs / 3_600_000.0
            if (error > LIMIT) return null
            return Climb(44_330.0 * (1 - (now / then).toDouble().pow(0.190263)), error)
        }
    }
}
