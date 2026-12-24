package com.leanderdlima.wayback.dial

import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The arrow as a real object. The outline from [Shape] is raised into a solid with a ridge, faces and a rounded
 * rim, turned in three dimensions, and lit point by point:
 *
 * - the car is a coloured lamp standing on the ring. Its light falls off with the square of the distance, so the
 *   near side gleams and the far side does not, and it comes back up off the glass underneath;
 * - the [Room] has white lamps that stay put in the world, so their reflections slide as you turn or tilt.
 *
 * Light is added up as light (linear), reflects more at a grazing angle (Fresnel), spreads on a slightly rough
 * surface (GGX), and is only turned into screen values at the end. Plain arithmetic on about two thousand
 * points, the same on every phone and in the tests.
 */
class Solid {
    private val n = Shape.N
    private val ring = floatArrayOf(0f, .12f, .26f, .40f, .54f, .67f, .78f, .86f, .91f, .95f, .98f, 1f)
    private val k = ring.size
    private val count = n * (k + 1)
    private val x = FloatArray(count); private val y = FloatArray(count); private val z = FloatArray(count)
    private val ox = FloatArray(n); private val oy = FloatArray(n)
    private val flat = FloatArray(count * 2)
    private val wide = FloatArray(count); private val high = FloatArray(count); private val tall = FloatArray(count) // after turning
    private val night = IntArray(count) { 0xFF shl 24 }
    private val colour = IntArray(count)
    private val rot = FloatArray(9)
    private val rim = Path()
    private val paint = Paint().apply { color = -1 }
    private val index = ShortArray(n * k * 6).also { t ->
        var i = 0
        // From the glass up, so what stands higher covers what it leans over.
        for (r in k - 1 downTo 0) for (a in 0 until n) {
            val b = (a + 1) % n
            val p = (r * n + a).toShort(); val q = (r * n + b).toShort(); val u = ((r + 1) * n + a).toShort(); val v = ((r + 1) * n + b).toShort()
            t[i++] = p; t[i++] = u; t[i++] = q; t[i++] = q; t[i++] = u; t[i++] = v
        }
    }

    private fun gap(i: Int, j: Int) = ((Shape.turns[j] - Shape.turns[i] + 360) % 360).toFloat()
    private fun next(i: Int, by: Int) = (i + by + n) % n
    /** The neighbours a slope is measured between: 3 degrees off, however close together the points are, so a ridge stays round. */
    private val before = IntArray(n) { i -> var j = next(i, -1); while (gap(j, i) < 2.999f) j = next(j, -1); j }
    private val after = IntArray(n) { i -> var j = next(i, 1); while (gap(i, j) < 2.999f) j = next(j, 1); j }
    /** For every point four others, about 1 and 2 degrees to each side, and how much of their colour it takes. A glint fades out this way and has no edge. */
    private val mates = IntArray(n * 4); private val share = FloatArray(n * 4)
    private val raw = IntArray(n)
    init {
        for (i in 0 until n) for (m in 0 until 4) {
            val side = if (m < 2) 1 else -1; val want = 1f + m % 2
            fun off(j: Int) = if (side > 0) gap(i, j) else gap(j, i)
            var j = next(i, side); while (abs(off(next(j, side)) - want) < abs(off(j) - want)) j = next(j, side)
            mates[4 * i + m] = j; share[4 * i + m] = max(0f, 1f - off(j) / 3f)
        }
    }

    class Pose {
        /** In the plane of the screen, degrees clockwise from up, and how far the tail is behind. */
        var angle = 0f; var trail = 0f
        var arrow = 0f; var drop = 0f; var dot = 0f; var tile = 0f
        /** Radians. Roll about the arrow's own axis, nose up or down, and the lean of the phone. */
        var bank = 0f; var nod = 0f; var leanX = 0f; var leanY = 0f
        /** Where the white lamps are. */
        val room = Room()
        /** Direction of the car lamp and its strength. */
        var lampAngle = 0f; var lamp = 0f; var lampReach = 1f
        var r = 1f; var g = 1f; var b = 1f       // the lamp's colour
        /** 0 is glazed ceramic, 1 is polished metal, which has no colour of its own and mirrors the room instead. */
        var metal = 0f
        /** How polished the metal is. */
        var polish = .55f
        /** How squarely the arrow faces the lamp, 0 to 1. Metal then mirrors more of it. */
        var facing = 0f
        var mr = 1f; var mg = 1f; var mb = 1f    // what the arrow is made of
    }

    private fun edge(s: Float) = if (s < .80f) 1f else sqrt(max(0f, 1f - ((s - .80f) / .20f).let { it * it }))

    /** The pose the points were last worked out for. One frame draws the same arrow three times: shadow, glow, body. */
    private val formed = FloatArray(10) { Float.NaN }

    private fun same(p: Pose): Boolean {
        val f = formed
        return f[0] == p.arrow && f[1] == p.drop && f[2] == p.dot && f[3] == p.tile && f[4] == p.angle && f[5] == p.trail &&
            f[6] == p.bank && f[7] == p.nod && f[8] == p.leanX && f[9] == p.leanY
    }

    private fun form(p: Pose) {
        if (same(p)) return
        formed[0] = p.arrow; formed[1] = p.drop; formed[2] = p.dot; formed[3] = p.tile; formed[4] = p.angle; formed[5] = p.trail
        formed[6] = p.bank; formed[7] = p.nod; formed[8] = p.leanX; formed[9] = p.leanY
        val sum = (p.arrow + p.drop + p.dot + p.tile).takeIf { it > .001f } ?: 1f
        val wa = p.arrow / sum; val wd = p.drop / sum; val wo = p.dot / sum; val wt = p.tile / sum
        for (i in 0 until n) {
            val r = wa * Shape.arrow[i] + wd * Shape.drop[i] + wo * Shape.dot[i] + wt * Shape.tile[i]
            val px = r * Shape.sines[i]; val py = -r * Shape.cosines[i]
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
        val m = rot
        for (v in 0 until n * k) {
            wide[v] = m[0] * x[v] + m[1] * y[v] + m[2] * z[v]; high[v] = m[3] * x[v] + m[4] * y[v] + m[5] * z[v]; tall[v] = m[6] * x[v] + m[7] * y[v] + m[8] * z[v]
        }
    }

    /** Draws at [cx],[cy] with [unit] pixels to one unit of shape, and returns the silhouette. Without a canvas it only works out where everything is. */
    fun draw(canvas: Canvas?, p: Pose, cx: Float, cy: Float, unit: Float): Path {
        form(p)
        place(cx, cy, unit)
        if (canvas != null) { shade(p); soften() }
        val foot = (k - 1) * n; val skirt = k * n
        // The silhouette. Lean it over and the rounded rim stands out past its own foot, so look for the furthest ring at every point.
        for (i in 0 until n) {
            val v = foot + i; val a = foot + next(i, -1); val b = foot + next(i, 1)
            val tx = flat[2 * b] - flat[2 * a]; val ty = flat[2 * b + 1] - flat[2 * a + 1]; val l = max(1e-3f, sqrt(tx * tx + ty * ty))
            outX[i] = ty / l; outY[i] = -tx / l
            var most = 0f; var top = v
            for (q in k - 2 downTo k - 6) {
                val o = q * n + i
                val f = (flat[2 * o] - flat[2 * v]) * outX[i] + (flat[2 * o + 1] - flat[2 * v + 1]) * outY[i]
                if (f > most) { most = f; top = o }
            }
            far[i] = most; colour[skirt + i] = colour[top]
        }
        // Evened out along the edge, or it would step wherever another ring takes over.
        repeat(2) { far.copyInto(even); for (i in 0 until n) far[i] = (even[next(i, -1)] + 2 * even[i] + even[next(i, 1)]) / 4 }
        rim.rewind(); rim.fillType = PathFillType.NonZero
        for (i in 0 until n) {
            val v = foot + i; val w = skirt + i
            val sx = flat[2 * v] + outX[i] * far[i]; val sy = flat[2 * v + 1] + outY[i] * far[i]
            if (i == 0) rim.moveTo(sx, sy) else rim.lineTo(sx, sy)
            // A thin skirt outside it, so the silhouette can be cut cleanly out.
            flat[2 * w] = sx + outX[i] * 2.5f; flat[2 * w + 1] = sy + outY[i] * 2.5f
        }
        rim.close()
        canvas?.drawVertices(Canvas.VertexMode.TRIANGLES, count * 2, flat, 0, null, 0, colour, 0, index, 0, index.size, paint)
        return rim
    }

    private val outX = FloatArray(n); private val outY = FloatArray(n); private val far = FloatArray(n); private val even = FloatArray(n)

    private fun soften() {
        for (q in 0 until k) {
            val o = q * n
            colour.copyInto(raw, 0, o, o + n)
            for (i in 0 until n) {
                var sum = 1f; val c = raw[i]
                var r = (c shr 16 and 255).toFloat(); var g = (c shr 8 and 255).toFloat(); var b = (c and 255).toFloat()
                for (m in 4 * i until 4 * i + 4) {
                    val s = share[m]; if (s == 0f) continue
                    val e = raw[mates[m]]
                    sum += s; r += s * (e shr 16 and 255); g += s * (e shr 8 and 255); b += s * (e and 255)
                }
                colour[o + i] = (0xFF shl 24) or ((r / sum + .5f).toInt() shl 16) or ((g / sum + .5f).toInt() shl 8) or (b / sum + .5f).toInt()
            }
        }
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

    private fun place(cx: Float, cy: Float, unit: Float) {
        for (v in 0 until n * k) {
            val depth = 5.2f / (5.2f - tall[v])
            flat[2 * v] = cx + wide[v] * depth * unit; flat[2 * v + 1] = cy + high[v] * depth * unit
        }
    }

    private val from = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, 1f)
    private val to = FloatArray(8)

    /** How a flat sheet lying [h] above the glass inside this solid looks from here: leaned, turned and in perspective with it. */
    fun sheet(p: Pose, h: Float, cx: Float, cy: Float, unit: Float, out: android.graphics.Matrix) {
        form(p)
        for (i in 0 until 4) {
            val a = from[2 * i]; val b = from[2 * i + 1]
            val depth = 5.2f / (5.2f - (rot[6] * a + rot[7] * b + rot[8] * h)) * unit
            to[2 * i] = cx + (rot[0] * a + rot[1] * b + rot[2] * h) * depth; to[2 * i + 1] = cy + (rot[3] * a + rot[4] * b + rot[5] * h) * depth
        }
        out.setPolyToPoly(from, 0, to, 0, 4)
    }

    /**
     * The shadow the car's light throws on the glass: every point of the solid followed along its ray until it
     * lands. So it starts under the arrow, points away from the car, and stretches as the arrow lifts and banks.
     */
    fun shadow(canvas: Canvas, p: Pose, cx: Float, cy: Float, unit: Float, alpha: Float) {
        form(p)
        val a = Math.toRadians(p.lampAngle.toDouble())
        val lx = sin(a).toFloat() * LAMP * p.lampReach; val ly = -cos(a).toFloat() * LAMP * p.lampReach
        for (v in 0 until n * k) {
            val h = (tall[v] + FLOAT).coerceIn(0f, 1f)
            val t = TALL / (TALL - h)
            flat[2 * v] = cx + (lx + (wide[v] - lx) * t) * unit; flat[2 * v + 1] = cy + (ly + (high[v] - ly) * t) * unit
        }
        for (i in 0 until n) { val v = (k - 1) * n + i; val w = k * n + i; flat[2 * w] = flat[2 * v]; flat[2 * w + 1] = flat[2 * v + 1] }
        night.fill((alpha.coerceIn(0f, 1f) * 255).toInt() shl 24)
        canvas.drawVertices(Canvas.VertexMode.TRIANGLES, count * 2, flat, 0, null, 0, night, 0, index, 0, index.size, paint)
    }

    private fun shade(p: Pose) {
        val m = rot
        val la = Math.toRadians(p.lampAngle.toDouble())
        val lx = sin(la).toFloat() * LAMP * p.lampReach; val ly = -cos(la).toFloat() * LAMP * p.lampReach; val lz = .60f + .9f * (1 - p.lampReach)
        val u = p.room.up; val w = p.room.key; val s = p.room.strip
        val lr = linear(p.r); val lg = linear(p.g); val lb = linear(p.b)
        val ar = linear(p.mr) * .92f; val ag = linear(p.mg) * .92f; val ab = linear(p.mb) * .92f
        val power = p.lamp * 3.4f
        val mt = p.metal; val matte = 1 - .88f * mt
        // Polish: metal gathers the car's light into a tighter, harder glint. Glaze spreads it.
        val rough = ROUGH * (1 - p.polish * mt)
        val sr = .04f + (ar - .04f) * mt; val sg = .04f + (ag - .04f) * mt; val sb = .04f + (ab - .04f) * mt
        // How near to the lamp a face has to be looking before it mirrors it. Polish narrows that, facing the car widens it.
        val from = -.15f + .65f * p.polish - .22f * p.facing; val full = from + .75f - .55f * p.polish + .1f * p.facing
        val mirrored = (.55f + .75f * p.polish) * (1f + 1.5f * p.facing) * mt; val covers = (.75f + .17f * p.facing) * mt
        for (q in 0 until k) for (i in 0 until n) {
            val v = q * n + i
            // The slope of the surface here, from its neighbours along the ring and across it.
            val l = q * n + before[i]; val r = q * n + after[i]
            val inn = if (q == 0) v else v - n; val out = if (q == k - 1) v else v + n
            var nx = 0f; var ny = 0f; var nz = 1f
            if (q > 0) {
                val ax = x[r] - x[l]; val ay = y[r] - y[l]; val az = z[r] - z[l]
                val bx = x[out] - x[inn]; val by = y[out] - y[inn]; val bz = z[out] - z[inn]
                nx = -(ay * bz - az * by); ny = -(az * bx - ax * bz); nz = -(ax * by - ay * bx)
                if (nz < 0) { nx = -nx; ny = -ny; nz = -nz }
                val d = sqrt(nx * nx + ny * ny + nz * nz); if (d > 1e-9f) { nx /= d; ny /= d; nz /= d } else { nx = 0f; ny = 0f; nz = 1f }
            }
            val a = m[0] * nx + m[1] * ny + m[2] * nz; val b = m[3] * nx + m[4] * ny + m[5] * nz; val c = max(.02f, m[6] * nx + m[7] * ny + m[8] * nz)
            val px = wide[v]; val py = high[v]; val pz = tall[v]
            // What this point mirrors, looking straight down at it, and how strongly: 4% face on, all of it edge on.
            val rx = 2 * c * a; val ry = 2 * c * b; val rz = 2 * c * c - 1
            val edge = (1 - c).let { val o = it * it; o * o * it }
            val fr = sr + (1 - sr) * edge; val fg = sg + (1 - sg) * edge; val fb = sb + (1 - sb) * edge

            // The room. A lamp has a size, so its reflection is a soft patch and not a dot.
            val key = max(0f, a * w[0] + b * w[1] + c * w[2])
            val side = max(0f, a * s[0] + b * s[1] + c * s[2])
            val over = .5f + .5f * (a * u[0] + b * u[1] + c * u[2])
            val white = .022f + .085f * over + .72f * key + .05f * side
            val mirror = step(.70f, .98f, rx * w[0] + ry * w[1] + rz * w[2]) * 3.2f + step(.88f, .985f, rx * s[0] + ry * s[1] + rz * s[2]) * (7f - 3f * mt) + .25f + mt * .34f * over * over * over

            // The car.
            val dx = lx - px; val dy = ly - py; val dz = lz - pz
            val dd = dx * dx + dy * dy + dz * dz; val d = sqrt(dd)
            val ex = dx / d; val ey = dy / d; val ez = dz / d
            val hit = max(0f, a * ex + b * ey + c * ez)
            val fall = power / (.25f + dd)
            val hl = sqrt(2f + 2f * ez)
            val nh = ((a * ex + b * ey + c * ez + c) / hl).coerceIn(0f, 1f)
            val lh = hl / 2
            val t = nh * nh * (rough - 1) + 1
            val gleam = if (hit <= 0f) 0f else rough / (3.1416f * t * t) * (.04f + .30f * mt + .96f * (1 - lh).let { val o = it * it; o * o * it }) / (4f * max(.08f, lh * lh)) * hit * fall

            // And its light again, off the glass below: a little on everything, more on faces that mirror the floor.
            val bounce = floor(px - lx, py - ly) * p.lamp * (.10f + .30f * (1 - c)) * (1f - .5f * min(1f, pz * 2f))
            val below = if (rz < -.05f) { val go = min(3f, (pz + FLOAT) / -rz); floor(px + rx * go - lx, py + ry * go - ly) * (fr + .04f) * 1.1f * p.lamp } else 0f

            // Metal mirrors the lamp itself, in place of the bit of room that was there. That is all the red it gets.
            val seen = if (mt > 0f) step(from, full, rx * ex + ry * ey + rz * ez) else 0f
            val red = seen * fall * mirrored
            val room = mirror * (1f - covers * seen * min(1f, fall * 1.2f))

            val lit = hit * fall * .62f + bounce
            val spark = gleam * (1.5f + 1.2f * mt) + below
            val hot = gleam * .22f // a bright lamp burns towards white, in the eye and in a camera
            colour[v] = pack(
                ar * matte * (white + lr * lit) + fr * room + lr * (spark + sr * red) + hot,
                ag * matte * (white + lg * lit) + fg * room + lg * (spark + sg * red) + hot,
                ab * matte * (white + lb * lit) + fb * room + lb * (spark + sb * red) + hot,
            )
        }
    }

    /** Light arriving on flat glass at this distance from a lamp standing over it. */
    private fun floor(x: Float, y: Float): Float { val q = 1 + (x * x + y * y) / .85f; return 1 / (q * sqrt(q)) }

    private fun step(a: Float, b: Float, v: Float): Float { val t = ((v - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }

    private fun pack(r: Float, g: Float, b: Float): Int = (0xFF shl 24) or (screen(r) shl 16) or (screen(g) shl 8) or screen(b)

    companion object {
        /** The car lamp: how far out it stands, and how high for the shadow. And how far the arrow floats above the glass. */
        private const val LAMP = 1.95f
        private const val TALL = 1.75f
        private const val FLOAT = .20f
        private const val ROUGH = .055f

        /** Bright light rolls off instead of clipping, the way it does in a camera. Then linear light to screen value. */
        private val table = IntArray(1024) {
            val v = it / 1023f * 4f
            val t = if (v < .6f) v else .6f + .4f * (1 - 1 / (1 + (v - .6f) / .4f))
            ((if (t <= .0031308f) t * 12.92f else 1.055f * t.pow(1 / 2.4f) - .055f) * 255 + .5f).toInt().coerceIn(0, 255)
        }
        private fun screen(v: Float) = table[(v * 255.75f).toInt().coerceIn(0, 1023)]
        fun linear(v: Float) = if (v <= .04045f) v / 12.92f else ((v + .055f) / 1.055f).pow(2.4f)
    }
}
