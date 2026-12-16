package com.leanderdlima.wayback.pixel

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The pixel engine. A small grid of cells, drawn by plain integer loops and scaled up by the GPU.
 * Nothing is stored as an image and nothing is redrawn unless a value on it changed.
 */
class PixelGrid(val w: Int, val h: Int) {
    val cells = IntArray(w * h)

    fun clear() = cells.fill(0)

    fun dot(x: Int, y: Int, c: Int) { if (x in 0 until w && y in 0 until h) cells[y * w + x] = c }

    fun box(x: Int, y: Int, bw: Int, bh: Int, c: Int) {
        val x0 = max(0, x); val x1 = min(w, x + bw)
        for (j in max(0, y) until min(h, y + bh)) if (x1 > x0) cells.fill(c, j * w + x0, j * w + x1)
    }

    fun line(x0: Int, y0: Int, x1: Int, y1: Int, c: Int, dash: Int = 1) {
        var x = x0; var y = y0; var n = 0
        val dx = abs(x1 - x0); val dy = -abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1; val sy = if (y0 < y1) 1 else -1
        var e = dx + dy
        while (true) {
            if (n++ % dash == 0) dot(x, y, c)
            if (x == x1 && y == y1) return
            val e2 = 2 * e
            if (e2 >= dy) { e += dy; x += sx }
            if (e2 <= dx) { e += dx; y += sy }
        }
    }

    /** A circle of evenly spaced dots. */
    fun ring(cx: Float, cy: Float, r: Float, c: Int, gap: Float = 1f) {
        val n = max(8, (2 * Math.PI * r / gap).roundToInt())
        for (i in 0 until n) {
            val a = 2 * Math.PI * i / n
            dot((cx + r * cos(a)).roundToInt(), (cy + r * sin(a)).roundToInt(), c)
        }
    }

    fun text(s: String, x: Int, y: Int, c: Int, scale: Int = 1): Int {
        var px = x
        for (ch in s) {
            val g = PixelFont.glyph(ch)
            for (j in 0 until 5) for (i in 0 until PixelFont.W) if (g shr ((4 - j) * 3 + (2 - i)) and 1 == 1) box(px + i * scale, y + j * scale, scale, scale, c)
            px += (PixelFont.W + 1) * scale
        }
        return px - x - scale
    }

    companion object { fun textWidth(s: String, scale: Int = 1) = (s.length * 4 - 1) * scale }
}

/** Three by five, the smallest type that is still type. Each glyph is 15 bits. */
object PixelFont {
    const val W = 3
    private val art = mapOf(
        '0' to "###|#.#|#.#|#.#|###", '1' to ".#.|##.|.#.|.#.|###", '2' to "###|..#|###|#..|###", '3' to "###|..#|.##|..#|###",
        '4' to "#.#|#.#|###|..#|..#", '5' to "###|#..|###|..#|###", '6' to "###|#..|###|#.#|###", '7' to "###|..#|.#.|.#.|.#.",
        '8' to "###|#.#|###|#.#|###", '9' to "###|#.#|###|..#|###",
        'A' to ".#.|#.#|###|#.#|#.#", 'B' to "##.|#.#|##.|#.#|##.", 'C' to "###|#..|#..|#..|###", 'D' to "##.|#.#|#.#|#.#|##.",
        'E' to "###|#..|##.|#..|###", 'F' to "###|#..|##.|#..|#..", 'G' to "###|#..|#.#|#.#|###", 'H' to "#.#|#.#|###|#.#|#.#",
        'I' to "###|.#.|.#.|.#.|###", 'K' to "#.#|#.#|##.|#.#|#.#", 'L' to "#..|#..|#..|#..|###", 'N' to "###|#.#|#.#|#.#|#.#",
        'O' to "###|#.#|#.#|#.#|###", 'R' to "##.|#.#|##.|#.#|#.#", 'S' to "###|#..|###|..#|###", 'T' to "###|.#.|.#.|.#.|.#.",
        'W' to "#.#|#.#|#.#|###|#.#", '-' to "...|...|###|...|...",
    ).mapValues { (_, a) -> a.filter { it != '|' }.fold(0) { n, c -> n * 2 + if (c == '#') 1 else 0 } }

    fun glyph(c: Char) = art[c] ?: 0

    /** Cardinals are painted bigger. Five by seven. */
    private val big = mapOf(
        'N' to "#...#|##..#|##..#|#.#.#|#..##|#..##|#...#", 'E' to "#####|#....|#....|####.|#....|#....|#####",
        'S' to ".####|#....|#....|.###.|....#|....#|####.", 'W' to "#...#|#...#|#...#|#.#.#|#.#.#|##.##|#...#",
    )

    fun cardinal(g: PixelGrid, c: Char, x: Int, y: Int, color: Int) {
        big[c]?.split('|')?.forEachIndexed { j, row -> row.forEachIndexed { i, b -> if (b == '#') g.dot(x + i, y + j, color) } }
    }
}
