package com.leanderdlima.wayback.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp

/**
 * One Euro filter for angles. Still hand: takes off the last shimmer. Any real movement: opens up at
 * once. Works on an unwrapped angle, so 359 to 1 is a 2 degree step and not a 358 degree one.
 */
class AngleFilter(
    private val minCutoff: Float = 2.6f,
    private val beta: Float = 0.35f,
    private val rateCutoff: Float = 8f,
) {
    private var last = Float.NaN
    private var unwrapped = 0f
    private var value = 0f
    /** Degrees per second, clockwise positive. */
    var rate = 0f
        private set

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
        value += alpha(minCutoff + beta * abs(rate), dt) * (unwrapped - value)
        return Geo.norm360(value)
    }

    private fun alpha(cutoff: Float, dt: Float): Float {
        val tau = 1f / (2f * PI.toFloat() * cutoff)
        return 1f / (1f + tau / dt)
    }
}

/**
 * Two senses of direction, each doing what it is good at.
 *
 * The gyroscope knows exactly how far you just turned, instantly, and no magnet can fool it. It does not
 * know where north is. The magnetometer does, but it is slow and steel pulls it around. So the gyroscope
 * moves the needle, and north only leans on it slowly. When north suddenly disagrees, it is ignored until
 * it has kept disagreeing for a while.
 */
class HeadingFusion {
    private var spin = Float.NaN
    private var offset = Float.NaN
    private var settled = 0f
    private var odd = 0f
    private var lastNs = 0L

    /** Seconds the gyroscope has been on its own. */
    var alone = 0f
        private set

    val heading: Float get() = if (spin.isNaN() || offset.isNaN()) Float.NaN else Geo.norm360(spin + offset)

    fun reset() { spin = Float.NaN; offset = Float.NaN; settled = 0f; odd = 0f; alone = 0f; lastNs = 0L }

    /** Direction from the gyroscope and accelerometer, against an arbitrary zero. */
    fun turn(azimuth: Float) { spin = azimuth }

    /** Direction from magnetic north. [calm] is false while the field around the phone looks wrong. */
    fun north(azimuth: Float, calm: Boolean, ns: Long) {
        if (spin.isNaN()) return
        val dt = if (lastNs == 0L) 0f else ((ns - lastNs) / 1e9f).coerceIn(0f, .5f)
        lastNs = ns
        val seen = Geo.norm360(azimuth - spin)
        if (offset.isNaN()) { offset = seen; return }
        if (!calm && settled > 1f) { alone += dt; return }
        val error = Geo.delta(offset, seen)
        if (abs(error) > JUMP && settled > 1f) {
            odd += dt
            if (odd < PATIENCE) { alone += dt; return }
        } else odd = 0f
        alone = 0f
        // Quick to find north the first time, then slower and slower to be talked out of it.
        val tau = if (odd > 0f) .35f else .08f + 2.2f * (settled / 4f).coerceAtMost(1f)
        offset = Geo.norm360(offset + error * (1 - exp(-dt / tau)))
        settled += dt
    }

    companion object {
        /** A magnet moves north by more than this. Gyroscope drift does not. */
        const val JUMP = 16f
        const val PATIENCE = 4f
        /** How long the gyroscope can carry on alone before its drift matters, in seconds. */
        const val TRUST = 45f
    }
}

/**
 * Critically damped follower: weight without bounce. Exact step, so it behaves the same at 60 and 120 Hz.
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

/** A spring with a little life in it, for shape and light. Direction never uses one: an arrow must not overshoot. */
class Spring(private val omega: Float, private val damping: Float, start: Float = 0f) {
    var value = start
        private set
    var velocity = 0f

    fun step(target: Float, dt: Float): Float {
        var left = dt.coerceIn(0f, .1f)
        while (left > 0f) {
            val h = minOf(left, .004f)
            velocity += (omega * omega * (target - value) - 2 * damping * omega * velocity) * h
            value += velocity * h
            left -= h
        }
        return value
    }

    fun snap(to: Float) { value = to; velocity = 0f }
    fun resting(target: Float, close: Float) = abs(target - value) < close && abs(velocity) < close * omega
}
