package com.leanderdlima.wayback.dial

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The one shape in WAYBACK. Arrow, drop, dot and car tile are the same 160 points at different distances
 * from the centre, so any of them can flow into any other, and stop halfway if the situation changes.
 * The points crowd together where the arrow has its tips, because a tip is only a few degrees wide.
 */
object Shape {
    const val N = 160
    /** Which way each point lies, in degrees clockwise from up. Left mirrors right. */
    val turns = directions()
    val sines = FloatArray(N) { sin(Math.toRadians(turns[it])).toFloat() }
    val cosines = FloatArray(N) { cos(Math.toRadians(turns[it])).toFloat() }

    private class Corner(val x: Float, val y: Float, val cut: Float)

    /** Points up. The tip is the part that has to be right, so it is the sharpest corner. */
    val arrow = outline(Corner(0f, -1.04f, .13f), Corner(.80f, .74f, .20f), Corner(0f, .40f, .22f), Corner(-.80f, .74f, .20f))

    /** Close to the car the direction means less, and the arrow fills out and softens. */
    val drop = run {
        // A circle with a soft tip drawn out of it.
        val r = .60; val cy = .16
        val round = (0..60).map { val a = Math.toRadians(-28 + 236.0 * it / 60); (r * cos(a)).toFloat() to (cy + r * sin(a)).toFloat() }
        val tip = (0..12).map { val t = it / 12f * 2 - 1; t * .13f to -.93f + .13f * t * t }
        trace(tip + round)
    }

    val dot = FloatArray(N) { .34f }

    /** The car: a rounded tile. */
    val tile = FloatArray(N) { .60f / (abs(sines[it]).pow(5) + abs(cosines[it]).pow(5)).pow(.2f) }

    private fun directions(): DoubleArray {
        val wing = Math.toDegrees(atan2(.80, -.74)) // the ridge runs there, so a point has to be exactly on it
        fun crowd(t: Double) = 1 + 5 * (exp(-(t / 6).pow(2)) + exp(-((t - wing) / 7.5).pow(2)))
        val fine = 9000; val half = N / 2
        val total = DoubleArray(fine + 1); for (i in 1..fine) total[i] = total[i - 1] + crowd(180.0 * (i - .5) / fine)
        val there = total[(wing / 180 * fine).roundToInt()]; val w = (there / total[fine] * half).roundToInt()
        val right = DoubleArray(half + 1) { k ->
            val goal = if (k <= w) there * k / w else there + (total[fine] - there) * (k - w) / (half - w)
            when (k) { 0 -> 0.0; w -> wing; half -> 180.0; else -> 180.0 * total.indexOfFirst { it >= goal } / fine }
        }
        return DoubleArray(N) { if (it <= half) right[it] else 360 - right[N - it] }
    }

    /** Distance from the centre to the edge of a rounded polygon, for each of the N directions. */
    private fun outline(vararg c: Corner): FloatArray {
        val pts = ArrayList<Pair<Float, Float>>()
        for (i in c.indices) {
            val p = c[(i + c.size - 1) % c.size]; val v = c[i]; val n = c[(i + 1) % c.size]
            fun toward(o: Corner): Pair<Float, Float> { val d = hypot(o.x - v.x, o.y - v.y); val k = minOf(v.cut, d * .48f) / d; return v.x + (o.x - v.x) * k to v.y + (o.y - v.y) * k }
            val a = toward(p); val b = toward(n)
            for (s in 0..16) {
                val t = s / 16f; val u = 1 - t
                pts += u * u * a.first + 2 * u * t * v.x + t * t * b.first to u * u * a.second + 2 * u * t * v.y + t * t * b.second
            }
        }
        return trace(pts)
    }

    private fun trace(pts: List<Pair<Float, Float>>): FloatArray {
        return FloatArray(N) { k ->
            val dx = sines[k]; val dy = -cosines[k]
            var best = 0f
            for (i in pts.indices) {
                val (x1, y1) = pts[i]; val (x2, y2) = pts[(i + 1) % pts.size]
                val ex = x2 - x1; val ey = y2 - y1
                val den = dx * ey - dy * ex
                if (abs(den) < 1e-7f) continue
                val t = (x1 * ey - y1 * ex) / den
                val s = (x1 * dy - y1 * dx) / den
                if (t > best && s in -1e-4f..1.0001f) best = t
            }
            best
        }
    }
}
