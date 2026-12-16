package com.leanderdlima.wayback.dial

import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.Path
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The arrow as a real object. The outline from [Shape] is raised into a solid with a ridge, faces and a rounded
 * rim, turned in three dimensions, and lit point by point:
 *
 * - the car is a coloured lamp standing on the ring, so the side facing the car gleams in its colour;
 * - the room has white lamps that stay put in the world, so their reflections slide over the faces as you turn.
 *
 * All of it is plain arithmetic on about two thousand points, the same on every phone and in the tests.
 */
class Solid {
    private val n = Shape.N / 2
    private val ring = floatArrayOf(0f, .12f, .26f, .40f, .54f, .67f, .78f, .86f, .91f, .95f, .98f, 1f)
    private val k = ring.size
    private val count = n * (k + 1)
    private val x = FloatArray(count); private val y = FloatArray(count); private val z = FloatArray(count)
    private val ox = FloatArray(n); private val oy = FloatArray(n)
    private val flat = FloatArray(count * 2)
    private val colour = IntArray(count)
    private val rot = FloatArray(9)
    private val rim = Path()
    private val paint = Paint().apply { color = -1 }
    private val index = ShortArray(n * k * 6).also { t ->
        var i = 0
        for (r in 0 until k) for (a in 0 until n) {
            val b = (a + 1) % n
            val p = (r * n + a).toShort(); val q = (r * n + b).toShort(); val u = ((r + 1) * n + a).toShort(); val v = ((r + 1) * n + b).toShort()
            t[i++] = p; t[i++] = u; t[i++] = q; t[i++] = q; t[i++] = u; t[i++] = v
        }
    }

    class Pose {
        /** In the plane of the screen, degrees clockwise from up, and how far the tail is behind. */
        var angle = 0f; var trail = 0f
        var arrow = 0f; var drop = 0f; var dot = 0f; var tile = 0f
        /** Radians. Roll about the arrow's own axis, nose up or down, and the lean of the phone. */
        var bank = 0f; var nod = 0f; var leanX = 0f; var leanY = 0f
        /** Compass heading, for the lamps that stay in the world. */
        var heading = 0f
        /** Direction of the car lamp and its strength. */
        var lampAngle = 0f; var lamp = 0f; var lampReach = 1f
        var r = 1f; var g = 1f; var b = 1f       // the lamp's colour
        var mr = 1f; var mg = 1f; var mb = 1f    // what the arrow is made of
    }

    private fun edge(s: Float) = if (s < .80f) 1f else sqrt(max(0f, 1f - ((s - .80f) / .20f).let { it * it }))

    /** Draws at [cx],[cy] with [unit] pixels to one unit of shape, and returns the silhouette. */
    fun draw(canvas: Canvas?, p: Pose, cx: Float, cy: Float, unit: Float): Path {
        val sum = (p.arrow + p.drop + p.dot + p.tile).takeIf { it > .001f } ?: 1f
        val wa = p.arrow / sum; val wd = p.drop / sum; val wo = p.dot / sum; val wt = p.tile / sum
        for (i in 0 until n) {
            val j = i * 2
            val r = wa * Shape.arrow[j] + wd * Shape.drop[j] + wo * Shape.dot[j] + wt * Shape.tile[j]
            val px = r * Shape.sines[j]; val py = -r * Shape.cosines[j]
            val back = ((py + 1f) / 1.8f).coerceIn(0f, 1f)
            val t = Math.toRadians((p.angle + p.trail * back * back).toDouble())
            val s = sin(t).toFloat(); val c = cos(t).toFloat()
            ox[i] = px * c - py * s; oy[i] = px * s + py * c
        }
        // Height above the glass at each ring: a faceted ridge, a soft drop, a ball, or a pillow.
        for (q in 0 until k) {
            val s = ring[q]; val e = edge(s)
            val h = wa * (.34f * (1f - s) + .13f * e) + wd * (.26f * (1f - s * s) + .12f * e) + wo * (.34f * sqrt(1f - s * s)) + wt * (.06f * (1f - s * s) + .16f * e)
            for (i in 0 until n) { val v = q * n + i; x[v] = ox[i] * s; y[v] = oy[i] * s; z[v] = h }
        }
        turn(p)
        shade(p, cx, cy, unit)
        rim.rewind()
        for (i in 0 until n) {
            val v = (k - 1) * n + i
            if (i == 0) rim.moveTo(flat[2 * v], flat[2 * v + 1]) else rim.lineTo(flat[2 * v], flat[2 * v + 1])
            // A thin skirt outside the rim, so the silhouette can be cut cleanly out of it.
            val w = k * n + i
            val dx = flat[2 * v] - cx; val dy = flat[2 * v + 1] - cy
            val g = 1f + 3f / max(8f, sqrt(dx * dx + dy * dy))
            flat[2 * w] = cx + dx * g; flat[2 * w + 1] = cy + dy * g; colour[w] = colour[v]
        }
        rim.close()
        canvas?.drawVertices(Canvas.VertexMode.TRIANGLES, count * 2, flat, 0, null, 0, colour, 0, index, 0, index.size, paint)
        return rim
    }

    private fun turn(p: Pose) {
        val a = Math.toRadians(p.angle.toDouble())
        val ux = sin(a).toFloat(); val uy = -cos(a).toFloat() // where the tip points
        val lean = axis(0f, 1f, p.leanX).times(axis(1f, 0f, p.leanY))
        val own = axis(ux, uy, p.bank).times(axis(-uy, ux, p.nod))
        lean.times(own).copyInto(rot)
    }

    private fun axis(ax: Float, ay: Float, t: Float): FloatArray {
        val c = cos(t); val s = sin(t); val o = 1 - c
        return floatArrayOf(c + ax * ax * o, ax * ay * o, ay * s, ax * ay * o, c + ay * ay * o, -ax * s, -ay * s, ax * s, c)
    }

    private fun FloatArray.times(m: FloatArray) = FloatArray(9) { i -> this[i / 3 * 3] * m[i % 3] + this[i / 3 * 3 + 1] * m[i % 3 + 3] + this[i / 3 * 3 + 2] * m[i % 3 + 6] }

    private fun shade(p: Pose, cx: Float, cy: Float, unit: Float) {
        val m = rot
        val la = Math.toRadians(p.lampAngle.toDouble())
        val lx = sin(la).toFloat() * 1.95f * p.lampReach; val ly = -cos(la).toFloat() * 1.95f * p.lampReach; val lz = .62f + .9f * (1 - p.lampReach)
        val h = Math.toRadians(p.heading.toDouble()); val hc = cos(h).toFloat(); val hs = sin(h).toFloat()
        // Two lamps hung in the world: a broad one to the north-west and a narrow strip to the south-east.
        fun wx(x: Float, y: Float) = x * hc + y * hs
        fun wy(x: Float, y: Float) = -x * hs + y * hc
        val kx = wx(-.52f, -.50f); val ky = wy(-.52f, -.50f); val kz = .69f
        val sx = wx(.62f, .45f); val sy = wy(.62f, .45f); val sz = .64f
        for (q in 0 until k) for (i in 0 until n) {
            val v = q * n + i
            // The slope of the surface here, from its neighbours along the ring and across it.
            val l = q * n + (i + n - 1) % n; val r = q * n + (i + 1) % n
            val inn = if (q == 0) v else v - n; val out = if (q == k - 1) v else v + n
            var nx: Float; var ny: Float; var nz: Float
            if (q == 0) { nx = 0f; ny = 0f; nz = 1f } else {
                val ax = x[r] - x[l]; val ay = y[r] - y[l]; val az = z[r] - z[l]
                val bx = x[out] - x[inn]; val by = y[out] - y[inn]; val bz = z[out] - z[inn]
                nx = -(ay * bz - az * by); ny = -(az * bx - ax * bz); nz = -(ax * by - ay * bx)
                if (nz < 0) { nx = -nx; ny = -ny; nz = -nz }
                val d = sqrt(nx * nx + ny * ny + nz * nz); if (d > 1e-9f) { nx /= d; ny /= d; nz /= d } else { nx = 0f; ny = 0f; nz = 1f }
            }
            // Turn the point and its slope into the room.
            val X = m[0] * x[v] + m[1] * y[v] + m[2] * z[v]; val Y = m[3] * x[v] + m[4] * y[v] + m[5] * z[v]; val Z = m[6] * x[v] + m[7] * y[v] + m[8] * z[v]
            val a = m[0] * nx + m[1] * ny + m[2] * nz; val b = m[3] * nx + m[4] * ny + m[5] * nz; val c = max(.02f, m[6] * nx + m[7] * ny + m[8] * nz)
            val depth = 5.2f / (5.2f - Z)
            flat[2 * v] = cx + X * depth * unit; flat[2 * v + 1] = cy + Y * depth * unit

            val key = max(0f, a * kx + b * ky + c * kz)
            // What this point mirrors, looking straight down at it.
            val rx = 2 * c * a; val ry = 2 * c * b; val rz = 2 * c * c - 1
            val broad = step(.72f, .97f, rx * kx + ry * ky + rz * kz)
            val strip = step(.90f, .99f, rx * sx + ry * sy + rz * sz)
            val graze = (1 - c).let { it * it * it }
            val dx = lx - X; val dy = ly - Y; val dz = lz - Z
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            val hit = max(0f, (a * dx + b * dy + c * dz) / d)
            val fall = p.lamp * 2.1f / (.55f + d * d)
            val gleam = max(0f, (rx * dx + ry * dy + rz * dz) / d).pow(14) * p.lamp
            val body = .20f + .12f * c + .60f * key
            val shine = broad * .30f + strip * .55f + graze * .22f
            val red = hit * fall * 1.5f
            colour[v] = pack(
                p.mr * body + shine + p.r * (red + gleam * 1.15f) + gleam * .25f,
                p.mg * body + shine + p.g * (red + gleam * 1.15f) + gleam * .25f,
                p.mb * body + shine + p.b * (red + gleam * 1.15f) + gleam * .25f,
            )
        }
    }

    private fun step(a: Float, b: Float, v: Float): Float { val t = ((v - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }

    /** Bright light rolls off instead of clipping, the way it does in a camera. */
    private fun soft(v: Float) = if (v < .8f) v else .8f + .2f * (1 - 1 / (1 + (v - .8f) * 5f))
    private fun pack(r: Float, g: Float, b: Float): Int =
        (0xFF shl 24) or ((soft(r) * 255).toInt().coerceIn(0, 255) shl 16) or ((soft(g) * 255).toInt().coerceIn(0, 255) shl 8) or (soft(b) * 255).toInt().coerceIn(0, 255)
}
