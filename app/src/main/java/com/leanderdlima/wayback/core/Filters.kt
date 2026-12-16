package com.leanderdlima.wayback.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp

/**
 * One Euro filter for angles. Steady hand: cuts hard, so sensor noise never reaches the dial.
 * Fast turn: opens up, so the dial does not lag. Works on an unwrapped angle, so 359 to 1 is
 * a 2 degree step and not a 358 degree one.
 */
class AngleFilter(
    private val minCutoff: Float = 0.6f,
    private val beta: Float = 0.05f,
    private val rateCutoff: Float = 1f,
) {
    private var last = Float.NaN
    private var unwrapped = 0f
    private var value = 0f
    private var rate = 0f

    fun reset() { last = Float.NaN; rate = 0f }

    fun push(raw: Float, dt: Float): Float {
        if (last.isNaN() || dt > 1f) {
            last = raw; unwrapped = raw; value = raw; rate = 0f
            return Geo.norm360(value)
        }
        if (dt <= 0f) return Geo.norm360(value)
        val step = Geo.delta(last, raw)
        last = raw
        unwrapped += step
        rate += alpha(rateCutoff, dt) * (step / dt - rate)
        value += alpha(minCutoff + beta * (abs(rate) - CALM).coerceAtLeast(0f), dt) * (unwrapped - value)
        return Geo.norm360(value)
    }

    private companion object {
        /** Degrees per second that count as a hand being a hand, not a turn. */
        const val CALM = 14f
    }

    private fun alpha(cutoff: Float, dt: Float): Float {
        val tau = 1f / (2f * PI.toFloat() * cutoff)
        return 1f / (1f + tau / dt)
    }
}

/**
 * Critically damped follower: the needle has weight, and it never overshoots or bounces.
 * Exact step, so it behaves the same at 60, 90 and 120 Hz.
 */
class Follower(private val omega: Float, private val angular: Boolean) {
    var value = Float.NaN
        private set
    private var velocity = 0f

    fun reset() { value = Float.NaN; velocity = 0f }

    fun step(target: Float, dt: Float): Float {
        if (target.isNaN()) return value
        if (value.isNaN()) { value = target; velocity = 0f; return value }
        val d = dt.coerceIn(0f, 0.1f)
        val offset = if (angular) -Geo.delta(value, target) else value - target
        val decay = exp(-omega * d)
        val t = (velocity + omega * offset) * d
        velocity = (velocity - omega * t) * decay
        val rest = target + (offset + t) * decay
        value = if (angular) Geo.norm360(rest) else rest
        return value
    }
}
