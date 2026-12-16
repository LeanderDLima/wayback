package com.leanderdlima.wayback.pixel

import com.leanderdlima.wayback.core.Geo
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Everything the instrument needs to know to draw one frame. Angles in degrees, lengths in cells. */
class Frame {
    /** Point all directions are measured from. It does not have to be the middle of the screen. */
    var px = 0f
    var py = 0f
    /** Half the room the arrow may use. */
    var reach = 40f
    /** From true north. */
    var heading = 0f
    /** What the track reads: true or magnetic, whichever the settings ask for. */
    var shownHeading = 0f
    var hasHeading = false
    /** Direction to the car relative to the top of the phone. NaN when there is none. */
    var relative = Float.NaN
    var doubt = 0f
    /** Paint left on the arrow, 0 to 1. */
    var paint = 0f
    /** 0 while the bay rides the edge, 1 when it stands in the middle with the car in it. */
    var arrival = 0f
    var aligned = false
    /** Fixed words on the edge in place of a turning track. */
    var still = false
    /** Draw the parking bay in the middle: 0 to 1 is how much of it has been painted. Negative for none. */
    var bay = -1f
    var carInBay = 0f
    /** GPS error circle around the bay, in cells. Negative for none. */
    var errorRadius = -1f

    var ink = 0; var muted = 0; var line = 0; var signal = 0; var ground = 0; var surface = 0
}

/**
 * WAYBACK's instrument. There is no round dial: the graduations run around the edge of the screen,
 * each one exactly where a ray from the pivot at that bearing leaves the glass. The red bay on the
 * edge is therefore really in the direction of the car, and near straight ahead the scale opens up
 * by itself, like a vernier.
 */
object Instrument {
    private const val TICK = 5
    private const val HEADING_TOP = 14
    /** Cells from the top edge that belong to the instrument. Layouts start below. */
    const val TOP_BAND = 25

    class Edge { var x = 0; var y = 0; var side = 0 }

    /** Where the ray at [deg] from the pivot meets the edge. Sides: 0 top, 1 right, 2 bottom, 3 left. */
    fun edge(g: PixelGrid, f: Frame, deg: Float, out: Edge) {
        val a = Math.toRadians(deg.toDouble())
        val dx = sin(a); val dy = -cos(a)
        val tx = when { dx > 1e-6 -> (g.w - 1 - f.px) / dx; dx < -1e-6 -> -f.px / dx; else -> 1e9 }
        val ty = when { dy > 1e-6 -> (g.h - 1 - f.py) / dy; dy < -1e-6 -> -f.py / dy; else -> 1e9 }
        val t = min(tx, ty)
        out.x = (f.px + dx * t).roundToInt().coerceIn(0, g.w - 1)
        out.y = (f.py + dy * t).roundToInt().coerceIn(0, g.h - 1)
        out.side = if (ty <= tx) (if (dy < 0) 0 else 2) else (if (dx > 0) 1 else 3)
    }

    fun draw(g: PixelGrid, f: Frame) {
        g.clear()
        if (f.still) words(g, f) else track(g, f)
        if (!f.relative.isNaN()) {
            if (!f.still && f.arrival < .5f) doubt(g, f)
            if (f.paint > .01f && f.arrival < .5f) arrow(g, f)
        }
        if (f.errorRadius > 0) error(g, f)
        if (f.bay >= 0f) bay(g, f.px, f.py, max(9f, f.reach * .42f), f.bay, f.carInBay, f, if (f.carInBay > .5f) f.signal else f.ink)
        if (!f.relative.isNaN()) rider(g, f)
        lubber(g, f)
    }

    private val e = Edge()
    private val e2 = Edge()

    private fun track(g: PixelGrid, f: Frame) {
        val ink = if (f.hasHeading) f.ink else f.muted
        for (d in 0 until 360) {
            edge(g, f, d - f.shownHeading, e)
            val len = when {
                d % 30 == 0 -> TICK
                d % 10 == 0 -> 4
                d % 5 == 0 -> 2
                else -> {
                    // Single degrees appear only where the scale has room for them.
                    edge(g, f, d + 1 - f.shownHeading, e2)
                    if (abs(e.x - e2.x) + abs(e.y - e2.y) >= 2) 1 else 0
                }
            }
            if (len == 0) continue
            val c = if (d % 10 == 0) ink else f.muted
            when (e.side) {
                0 -> g.box(e.x, 0, 1, len, c)
                1 -> g.box(g.w - len, e.y, len, 1, c)
                2 -> g.box(e.x, g.h - len, 1, len, c)
                else -> g.box(0, e.y, len, 1, c)
            }
        }
        for (d in 0 until 360 step 30) {
            edge(g, f, d - f.shownHeading, e)
            if (e.side == 0 && abs(e.x - f.px) < 8) continue // the exact heading is printed there already
            if (d % 90 == 0) label(g, e, 5, 7) { x, y -> PixelFont.cardinal(g, "NESW"[d / 90], x, y, ink) }
            // Runway numbers: 03 is 030 degrees. Two digits read faster at a glance.
            else label(g, e, 7, 5) { x, y -> g.text((d / 10).toString().padStart(2, '0'), x, y, f.muted) }
        }
    }

    private fun words(g: PixelGrid, f: Frame) {
        for ((a, word) in listOf(0f to "AHEAD", 90f to "RIGHT", 180f to "BEHIND", 270f to "LEFT")) {
            edge(g, f, a, e)
            if (a != 0f) label(g, e, PixelGrid.textWidth(word), 5) { x, y -> g.text(word, x, y, f.ink) }
        }
        for (i in 0 until 8) {
            edge(g, f, i * 45f, e)
            when (e.side) { 0 -> g.box(e.x - 1, 0, 3, TICK, f.ink); 1 -> g.box(g.w - TICK, e.y - 1, TICK, 3, f.ink); 2 -> g.box(e.x - 1, g.h - TICK, 3, TICK, f.ink); else -> g.box(0, e.y - 1, TICK, 3, f.ink) }
        }
    }

    private inline fun label(g: PixelGrid, e: Edge, w: Int, h: Int, put: (Int, Int) -> Unit) {
        val gap = TICK + 2
        val x = when (e.side) { 1 -> g.w - gap - w; 3 -> gap; else -> e.x - w / 2 }
        val y = when (e.side) { 0 -> gap; 2 -> g.h - gap - h; else -> e.y - h / 2 }
        put(x.coerceIn(gap, g.w - gap - w), y.coerceIn(gap, g.h - gap - h))
    }

    /** Dashes along the edge: the car is somewhere in this stretch. */
    private fun doubt(g: PixelGrid, f: Frame) {
        if (f.doubt < 2f) return
        var a = -min(f.doubt, 180f)
        val end = -a
        while (a <= end) {
            edge(g, f, f.relative + a, e)
            if ((e.x + e.y) % 4 < 2) when (e.side) { 0 -> g.dot(e.x, 0, f.signal); 1 -> g.dot(g.w - 1, e.y, f.signal); 2 -> g.dot(e.x, g.h - 1, f.signal); else -> g.dot(0, e.y, f.signal) }
            a += .25f
        }
    }

    /** The bay with your car in it. It rides the edge, and on arrival it comes to the middle. */
    private fun rider(g: PixelGrid, f: Frame) {
        edge(g, f, f.relative, e)
        val t = f.arrival * f.arrival * (3 - 2 * f.arrival)
        val x = e.x + (f.px - e.x) * t
        val y = e.y + (f.py - e.y) * t
        if (t < .02f) {
            // Cleared first, so the bay never tangles with a number behind it.
            val (bx, by) = when (e.side) { 0 -> e.x - 6 to 0; 1 -> g.w - 14 to e.y - 6; 2 -> e.x - 6 to g.h - 14; else -> 0 to e.y - 6 }
            val wide = e.side == 0 || e.side == 2
            g.box(bx, by, if (wide) 13 else 14, if (wide) 14 else 13, f.ground)
            val c = f.signal
            when (e.side) {
                0 -> { g.box(e.x - 5, 0, 11, 2, c); g.box(e.x - 5, 0, 2, 12, c); g.box(e.x + 4, 0, 2, 12, c); g.box(e.x - 1, 4, 3, 7, c) }
                2 -> { g.box(e.x - 5, g.h - 2, 11, 2, c); g.box(e.x - 5, g.h - 12, 2, 12, c); g.box(e.x + 4, g.h - 12, 2, 12, c); g.box(e.x - 1, g.h - 11, 3, 7, c) }
                1 -> { g.box(g.w - 2, e.y - 5, 2, 11, c); g.box(g.w - 12, e.y - 5, 12, 2, c); g.box(g.w - 12, e.y + 4, 12, 2, c); g.box(g.w - 11, e.y - 1, 7, 3, c) }
                else -> { g.box(0, e.y - 5, 2, 11, c); g.box(0, e.y - 5, 12, 2, c); g.box(0, e.y + 4, 12, 2, c); g.box(4, e.y - 1, 7, 3, c) }
            }
        } else bay(g, x, y, 6f + (max(9f, f.reach * .42f) - 6f) * t, 1f, 1f, f, f.signal)
    }

    /** Three painted lines. [drawn] paints them in one stroke: up the left, across the end, down the right. */
    fun bay(g: PixelGrid, cx: Float, cy: Float, half: Float, drawn: Float, car: Float, f: Frame, color: Int) {
        val hw = (half * .72f).roundToInt()
        val hh = half.roundToInt()
        val x0 = cx.roundToInt() - hw
        val x1 = cx.roundToInt() + hw
        val y0 = cy.roundToInt() - hh
        val y1 = cy.roundToInt() + hh
        val t = if (half > 14) 3 else 2
        val total = 2 * (2 * hh) + 2 * hw
        var left = (total * drawn.coerceIn(0f, 1f)).roundToInt()
        val a = min(left, 2 * hh); g.box(x0, y1 - a, t, a, color); left -= a
        val b = min(left, 2 * hw); if (b > 0) g.box(x0, y0, b + 1, t, color); left -= b
        if (left > 0) g.box(x1 - t + 1, y0, t, min(left, 2 * hh), color)
        if (car > .01f) car(g, cx, cy + (1 - car) * half * 1.4f, half * .62f, color, f.ground)
    }

    /** From above, the way a bay sees it. */
    private fun car(g: PixelGrid, cx: Float, cy: Float, half: Float, c: Int, ground: Int) {
        val hw = max(1, (half * .56f).roundToInt())
        val hh = max(2, half.roundToInt())
        val x = cx.roundToInt(); val y = cy.roundToInt()
        g.box(x - hw + 1, y - hh, 2 * hw - 1, 2 * hh, c)
        g.box(x - hw, y - hh + 1, 2 * hw + 1, 2 * hh - 2, c)
        if (hh >= 7) {
            g.box(x - hw + 2, y - hh / 2, 2 * hw - 3, max(2, hh / 4), ground)
            g.box(x - hw + 2, y + hh / 2, 2 * hw - 3, max(1, hh / 6), ground)
        }
    }

    private fun error(g: PixelGrid, f: Frame) {
        val r = min(f.errorRadius, f.reach * 1.02f)
        g.ring(f.px, f.py, r, if (f.carInBay > .5f) f.signal else f.muted, 3f)
    }

    /**
     * A floor arrow, the painted kind. [Frame.paint] is how much paint is left on it. The wear is
     * fixed to the arrow, so it turns with it like a real mark and does not crawl.
     */
    private fun arrow(g: PixelGrid, f: Frame) {
        val r = f.reach
        val a = Math.toRadians(f.relative.toDouble())
        val s = sin(a).toFloat(); val c = cos(a).toFloat()
        val n = r.roundToInt() + 1
        val ix = f.px.roundToInt(); val iy = f.py.roundToInt()
        for (y in -n..n) for (x in -n..n) {
            // Into the arrow's own frame: v points at the car.
            val u = (x * c + y * s) / r
            val v = (x * s - y * c) / r
            if (!inside(u, v)) continue
            if (f.paint < .995f && wear(u, v) > f.paint) continue
            g.dot(ix + x, iy + y, f.signal)
        }
    }

    /** Head from 1.0 down to 0.22, a notch, then a stem that stops short: the gap is where paint was cut by a stencil. */
    private fun inside(u: Float, v: Float): Boolean {
        val w = abs(u)
        return when {
            v > 1f || v < -.92f -> false
            v >= .20f -> w <= (1f - v) * .80f
            v >= .11f -> false
            else -> w <= .205f
        }
    }

    private const val N = 96
    private val scratches: FloatArray = run {
        // Smooth noise stretched along the arrow, the way tyres wear a mark, plus fine grit. Ranked, so
        // "paint = 0.4" leaves exactly 40% of it.
        val rnd = java.util.Random(1989)
        fun field(w: Int, h: Int): (Float, Float) -> Float {
            val v = FloatArray((w + 1) * (h + 1)) { rnd.nextFloat() }
            return { x, y ->
                val fx = x * w; val fy = y * h
                val i = min(fx.toInt(), w - 1); val j = min(fy.toInt(), h - 1)
                val tx = (fx - i).let { it * it * (3 - 2 * it) }; val ty = (fy - j).let { it * it * (3 - 2 * it) }
                val p = v[j * (w + 1) + i] * (1 - tx) + v[j * (w + 1) + i + 1] * tx
                val q = v[(j + 1) * (w + 1) + i] * (1 - tx) + v[(j + 1) * (w + 1) + i + 1] * tx
                p * (1 - ty) + q * ty
            }
        }
        val big = field(9, 6); val mid = field(22, 14)
        val raw = FloatArray(N * N) { k -> big((k % N) / N.toFloat(), (k / N) / N.toFloat()) * .45f + mid((k % N) / N.toFloat(), (k / N) / N.toFloat()) * .33f + rnd.nextFloat() * .22f }
        val rank = raw.indices.sortedBy { raw[it] }
        FloatArray(N * N).also { out -> rank.forEachIndexed { i, k -> out[k] = i / (N * N).toFloat() } }
    }

    private fun wear(u: Float, v: Float): Float {
        val x = ((u + 1) / 2 * (N - 1)).toInt().coerceIn(0, N - 1)
        val y = ((v + 1) / 2 * (N - 1)).toInt().coerceIn(0, N - 1)
        return scratches[y * N + x]
    }

    /** The mark you read against: straight ahead. It carries the exact heading. */
    private fun lubber(g: PixelGrid, f: Frame) {
        val x = f.px.roundToInt()
        val c = if (f.aligned) f.signal else f.ink
        if (f.still) return
        val text = if (f.hasHeading) Geo.degrees(f.shownHeading) else "---"
        val w = PixelGrid.textWidth(text, 2)
        // Below the strip the bay rides in, so the two never meet.
        g.box(x - w / 2 - 3, HEADING_TOP - 1, w + 6, 12, f.ground)
        val bayHere = !f.relative.isNaN() && f.arrival < .1f && run { edge(g, f, f.relative, e); e.side == 0 && abs(e.x - x) < 9 }
        g.text(text, x - w / 2, HEADING_TOP, c, 2)
        if (!bayHere) for (i in 0 until 3) g.box(x - i, TICK + i, 2 * i + 1, 1, c)
    }

    /** Paint needed for a given confidence. */
    const val SOLID = 1f
    const val ROUGH = .58f
    const val GHOST = .22f
}
