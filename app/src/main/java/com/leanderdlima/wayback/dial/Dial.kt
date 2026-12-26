package com.leanderdlima.wayback.dial

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.core.Geo
import com.leanderdlima.wayback.data.Bend
import com.leanderdlima.wayback.data.Detail
import com.leanderdlima.wayback.data.Finish
import com.leanderdlima.wayback.ui.Ink
import com.leanderdlima.wayback.ui.sans
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

private val canBlur = Build.VERSION.SDK_INT >= 31

/** Room between the ring and the edge of the box, for the marker and the swell. */
private const val EDGE = .10f
fun ringRadius(side: Float) = side / 2 * (1 - EDGE)

/**
 * The compass. Three depths: the ring at the back, a disc of glass, and the arrow floating in front. They shift
 * against each other as the phone leans, by a few pixels, which is all it takes to feel like an object.
 */
@Composable
fun Dial(motion: Motion, detail: Detail, modifier: Modifier) {
    Box(
        modifier.graphicsLayer {
            motion.revision
            rotationY = motion.look.leanX * 26f * motion.look.sway
            rotationX = motion.look.leanY * 26f * motion.look.sway
            cameraDistance = 14f * density
        },
    ) {
        Ring(motion, detail)
        Centre(motion)
    }
}

@Composable
private fun Ring(motion: Motion, detail: Detail) {
    val measure = rememberTextMeasurer()
    Box(Modifier.fillMaxSize().drawWithCache {
        val r = ringRadius(size.minDimension)
        // Part of the drawing, so it scales with the dial and not with the phone's text size. Small dials drop the numbers.
        val roomy = r > 118.dp.toPx()
        val k = (r / 150.dp.toPx()).coerceIn(.62f, 1.15f) / fontScale
        fun type(size: Int, weight: Int) = sans(size, weight, Color.White).let { it.copy(fontSize = it.fontSize * k) }
        val letters = listOf("N", "E", "S", "W").mapIndexed { i, s -> measure.measure(s, type(if (i == 0) 25 else 21, if (i == 0) 700 else 600)) }
        val numbers = if (!roomy || detail == Detail.MINIMAL) emptyMap() else (0 until 12).filter { it % 3 != 0 }.associateWith { measure.measure("${it * 30}", type(11, 500)) }
        val inset = (k * fontScale).coerceAtMost(1f)
        val c = Offset(size.width / 2, size.height / 2)
        val long = 17.dp.toPx() * inset; val middle = 10.dp.toPx() * inset; val short = 5.dp.toPx() * inset; val swell = 13.dp.toPx()
        onDrawBehind {
            motion.revision
            val started = System.nanoTime()
            val l = motion.look
            val known = if (l.hasHeading) 1f else .45f
            // How wide the swell is: the car is somewhere under it, and doubt makes it lower and broader.
            val width = l.doubt.coerceIn(7f, 60f)
            val height = l.beacon * (7f / width).coerceIn(.25f, 1f)

            for (d in 0 until 360 step (if (roomy) 2 else 5)) {
                val a = Geo.delta(0f, d - l.heading)
                // Switching on, the scale lights up from the mark outwards.
                val on = ((l.boot * 1.35f - abs(a) / 180f) / .35f).coerceIn(0f, 1f)
                if (on <= 0f) continue
                val off = abs(Geo.delta(l.lamp, a))
                val car = if (l.beacon * (1 - l.sun) > .01f) exp(-(off / width) * (off / width)) * l.beacon * (1 - l.sun) else 0f
                // The lamp also simply lights the marks near it, less with the square of the distance.
                val chord = 2 * sin(Math.toRadians(off / 2.0)).toFloat()
                val lit = l.light * l.beacon * (1 - l.haze * .5f) * lambert(chord * chord / .30f)
                // The scale is brightest where you read it, at the top, and falls away towards the back.
                val top = exp(-(a / 46f) * (a / 46f))
                val main = d % 30 == 0
                val mid = d % 10 == 0
                val alpha = ((if (main) .80f else if (mid) .38f else .17f) + top * (if (mid) .30f else .22f)) * known * on * (1 - .72f * l.home)
                val len = (if (main) long else if (mid) middle else short) * (1f + top * .16f) * (.4f + .6f * on)
                val rise = car * height * swell * 1.4f
                val rad = Math.toRadians(a.toDouble())
                val s = sin(rad).toFloat(); val k = -cos(rad).toFloat()
                val red = maxOf(car * 1.15f, lit * .85f).coerceIn(0f, 1f)
                val plain = Color.White.copy(alpha = alpha.coerceIn(0f, 1f))
                drawLine(
                    // Mixing colours is the dearest part of a tick, and most ticks are nowhere near the light.
                    if (red < .0015f) plain else lerp(plain, l.tint, red),
                    Offset(c.x + s * (r - len), c.y + k * (r - len)), Offset(c.x + s * (r + rise), c.y + k * (r + rise)),
                    (if (main) 2.6f else if (mid) 1.6f else 1.2f).dp.toPx() * (1f + car * .5f), StrokeCap.Round,
                )
            }
            // Letters ride the ring but stay upright. A tilted letter takes longer to read.
            for (i in 0 until 12) {
                val a = Geo.delta(0f, i * 30 - l.heading)
                val on = ((l.boot * 1.35f - abs(a) / 180f) / .35f).coerceIn(0f, 1f)
                val t = if (i % 3 == 0) letters[i / 3] else numbers[i] ?: continue
                val rad = Math.toRadians(a.toDouble())
                val q = r - (if (i % 3 == 0) 36 else 30).dp.toPx() * inset
                val top = exp(-(a / 40f) * (a / 40f))
                drawText(t, alpha = ((if (i == 0) 1f else if (i % 3 == 0) .88f else .24f) + top * .3f).coerceAtMost(1f) * known * on * (1 - .72f * l.home),
                    topLeft = Offset(c.x + sin(rad).toFloat() * q - t.size.width / 2f, c.y - cos(rad).toFloat() * q - t.size.height / 2f))
            }
            arc(l, c, r)
            course(l, c, r)
            closed(l, c, r)
            mark(l, c, r)
            motion.drew(System.nanoTime() - started)
        }
    })
}

/** Light arriving on a surface beside a lamp, for a distance squared in lamp heights. */
private fun lambert(q: Float): Float = 1f / ((1 + q) * kotlin.math.sqrt(1 + q))
private val FALL = FloatArray(9) { it / 8f }

/** The turn still to make, drawn as a thread from straight ahead to the car. It shortens as you turn. */
private fun DrawScope.arc(l: Look, c: Offset, r: Float) {
    if (l.beacon < .02f) return
    val q = r + 15.dp.toPx()
    val sweep = Geo.delta(0f, l.lamp)
    val clear = (1 - l.haze * .7f * (1 - l.sun)) * l.beacon
    if (abs(sweep) > 4f && l.sun < .98f) drawArc(
        l.tint.copy(alpha = .55f * clear * (1 - l.sun)), -90f, sweep, false, Offset(c.x - q, c.y - q), Size(q * 2, q * 2), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round),
    )
    val a = Math.toRadians(l.lamp.toDouble())
    val at = Offset(c.x + sin(a).toFloat() * q, c.y - cos(a).toFloat() * q)
    val glow = 17.dp.toPx() * (1 + l.haze)
    drawCircle(Brush.radialGradient(listOf(l.tint.copy(alpha = .75f * clear * (.35f + .65f * l.shine)), Color.Transparent), at, glow), glow, at)
    if (l.sun * l.moon > .5f) return moon(l, at, Math.toDegrees(a).toFloat())
    drawCircle(lerp(l.tint, Color.White, .85f * (1 - l.haze)), 4.5.dp.toPx() * l.beacon, at)
    // The sun wears rays, so nobody takes it for a car.
    val rays = l.beacon * l.sun
    if (rays > .05f) for (i in 0 until 8) {
        val t = i * Math.PI / 4 + a; val d = Offset(sin(t).toFloat(), -cos(t).toFloat())
        drawLine(l.tint.copy(alpha = .8f * rays), at + d * 7.5.dp.toPx(), at + d * (7.5f + 3f * rays).dp.toPx(), 1.5.dp.toPx(), StrokeCap.Round)
    }
}

/** The moon with the face it has tonight. Its top points away from the dial, so turned towards it, it leans the way the real one does. */
private fun DrawScope.moon(l: Look, at: Offset, up: Float) {
    val r = 7.dp.toPx(); val show = l.beacon.coerceIn(0f, 1f)
    // The dark part, solid, so the glow behind it does not fill in a thin moon.
    drawCircle(Color(0xFF17191E), r, at, alpha = show)
    drawCircle(l.tint, r, at, alpha = .28f * show, style = Stroke(1.dp.toPx()))
    // Half its edge, and back along the line between day and night, which bulges one way or the other.
    val bulge = 1 - 2 * l.lit
    val face = Path()
    for (i in 0..24) { val t = Math.PI * (i / 24.0 - .5); val x = at.x + r * sin(t).toFloat(); val y = at.y - r * cos(t).toFloat(); if (i == 0) face.moveTo(x, y) else face.lineTo(x, y) }
    for (i in 24 downTo 0) { val t = Math.PI * (i / 24.0 - .5); face.lineTo(at.x + r * sin(t).toFloat(), at.y - r * cos(t).toFloat() * bulge) }
    face.close()
    rotate(up + l.limb, at) { drawPath(face, l.tint, alpha = show) }
}

/** The course you are holding: a white bar across the ring, and a thread to it that shortens as you turn. */
private fun DrawScope.course(l: Look, c: Offset, r: Float) {
    if (l.way < .02f) return
    val q = r + 15.dp.toPx()
    val sweep = Geo.delta(0f, l.wayAngle)
    if (abs(sweep) > 3f) drawArc(Color.White.copy(alpha = .5f * l.way), -90f, sweep, false, Offset(c.x - q, c.y - q), Size(q * 2, q * 2), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    val a = Math.toRadians(l.wayAngle.toDouble()); val d = Offset(sin(a).toFloat(), -cos(a).toFloat())
    drawLine(Color.White.copy(alpha = l.way.coerceIn(0f, 1f)), c + d * (q - 5.dp.toPx() * l.way), c + d * (q + 5.dp.toPx() * l.way), 5.dp.toPx(), StrokeCap.Round)
}

/** Arriving: the thread that led to the car closes into a ring around it. */
private fun DrawScope.closed(l: Look, c: Offset, r: Float) {
    if (l.home < .01f) return
    val q = r + 15.dp.toPx()
    val box = Offset(c.x - q, c.y - q); val span = Size(q * 2, q * 2)
    val half = 180f * l.home.coerceIn(0f, 1f)
    drawArc(l.tint.copy(alpha = .22f * l.home), -90f - half, half * 2, false, box, span, style = Stroke(9.dp.toPx(), cap = StrokeCap.Round))
    drawArc(l.tint, -90f - half, half * 2, false, box, span, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
}

/** Straight ahead. Fixed to the phone. */
private fun DrawScope.mark(l: Look, c: Offset, r: Float) {
    val w = 4.dp.toPx() + 1.5.dp.toPx() * l.lock * l.beacon
    val col = lerp(Color.White, Ink.accent, l.lock * l.beacon)
    drawLine(col.copy(alpha = 1 - l.home), Offset(c.x, c.y - r - 6.dp.toPx()), Offset(c.x, c.y - r + 20.dp.toPx()), w, StrokeCap.Round)
}

@Composable
private fun Centre(motion: Motion) {
    val solid = remember { Solid() }
    val stand = remember { Stand() }
    val pose = remember { Solid.Pose() }
    val glass = remember { Path() }
    val room = remember { Room() }
    val whole = remember { FloatArray(1) }
    // The glass the arrow floats over. It catches the car's light on that side, and the room's lamps on its rim.
    Canvas(Modifier.fillMaxSize()) {
        motion.revision
        val l = motion.look
        val r = ringRadius(size.minDimension) * .60f
        val g = center + Offset(-l.leanX, -l.leanY) * r * 1.6f
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .085f), Color.White.copy(alpha = .02f)), Offset(g.x, g.y - r * .7f), r * 1.7f), r)
        val a = Math.toRadians(l.lamp.toDouble())
        val toward = Offset(sin(a).toFloat(), -cos(a).toFloat())
        val lit = l.light * l.reach * (1 - l.haze * .6f)
        if (lit > .02f) {
            // The same lamp that lights the arrow, at the same place and height, falling on flat glass.
            val reach = r * 3.2f
            val pool = Array(FALL.size) { i -> val d = FALL[i] * 3.2f; FALL[i] to l.tint.copy(alpha = (.62f * lit * lambert(d * d / .9f) * (1 - FALL[i])).coerceIn(0f, 1f)) }
            drawCircle(Brush.radialGradient(*pool, center = center + toward * r * 1.5f, radius = reach), r)
            drawCircle(Brush.linearGradient(listOf(lerp(l.tint, Color.White, .25f).copy(alpha = lit.coerceAtMost(1f)), l.tint.copy(alpha = .25f * lit), Color.Transparent), center + toward * r, center - toward * r * .2f), r, style = Stroke(2.dp.toPx()))
        }
        // Two glints that stay with the room's lamps as the phone turns and tilts.
        room.set(l.heading, l.upX, l.upY, l.upZ)
        for ((lamp, much) in arrayOf(room.key to .42f, room.strip to .26f)) {
            val d = Offset(lamp[0], lamp[1])
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = (much * d.getDistance() * 1.35f).coerceIn(0f, 1f)), Color.Transparent), center + d / d.getDistance().coerceAtLeast(.01f) * r, r * .95f), r, style = Stroke(1.25.dp.toPx()))
        }
        drawCircle(Color.White, r, alpha = .07f, style = Stroke(1.dp.toPx()))
        if (l.halo > .02f) {
            val q = ringRadius(size.minDimension) * l.halo * (1 + l.breath * .05f)
            val tone = lerp(Color.White, Ink.accent, l.tile.coerceIn(0f, 1f))
            drawCircle(tone, q, alpha = .07f + l.breath * .05f)
            drawCircle(tone, q, alpha = .45f, style = Stroke(1.5.dp.toPx()))
        }
    }
    // Its shadow falls on the glass, thrown by the car's lamp. Then the light it gives off itself.
    // It is cut to the glass, so only the glass and the width of the blur need a picture of their own.
    if (canBlur) Canvas(Modifier.layout { m, box ->
        val w = box.maxWidth; val h = box.maxHeight; val side = minOf(w, h)
        whole[0] = side.toFloat()
        val need = minOf(side, (ringRadius(side.toFloat()) * 1.2f + 48.dp.toPx()).toInt())
        val s = need - (side - need) % 2 // the same middle, to the pixel
        val p = m.measure(Constraints.fixed(s, s))
        layout(w, h) { p.place((w - s) / 2, (h - s) / 2) }
    }.graphicsLayer { renderEffect = BlurEffect(9.dp.toPx(), 9.dp.toPx(), TileMode.Decal) }) {
        motion.revision
        val l = motion.look
        fill(pose, l)
        val ring = ringRadius(whole[0])
        val unit = ring * .5f * l.size
        val a = Math.toRadians(l.angle.toDouble())
        val go = Offset(sin(a).toFloat(), -cos(a).toFloat()) * (l.push * unit * .5f)
        val dark = .88f * (1 - l.dot.coerceIn(0f, 1f) * .5f)
        if (Build.VERSION.SDK_INT >= 29) {
            glass.rewind(); glass.addOval(androidx.compose.ui.geometry.Rect(center, ring * .60f))
            clipPath(glass) { solid.shadow(drawContext.canvas.nativeCanvas, pose, center.x + go.x, center.y + go.y, unit, dark) }
        } else drawPath(solid.draw(null, pose, center.x + go.x, center.y + go.y, unit), Color.Black, alpha = dark)
    }
    if (canBlur) Canvas(Modifier.fillMaxSize().graphicsLayer {
        motion.revision
        // Most of the time the arrow gives off no light, and then there is nothing to blur.
        renderEffect = if (maxOf(motion.look.lock, motion.look.tile) < .02f) null else BlurEffect(34.dp.toPx(), 34.dp.toPx(), TileMode.Decal)
    }) {
        motion.revision
        val l = motion.look
        val own = maxOf(l.lock, l.tile).coerceIn(0f, 1f)
        if (own < .02f) return@Canvas
        fill(pose, l)
        drawPath(solid.draw(null, pose, center.x, center.y, ringRadius(size.minDimension) * .5f * l.size), Ink.accent, alpha = .62f * own)
    }
    Canvas(
        Modifier.fillMaxSize().graphicsLayer {
            motion.revision
            val l = motion.look
            translationX = -l.leanX * 46.dp.toPx() * l.sway
            translationY = l.leanY * 46.dp.toPx() * l.sway
            alpha = 1f - l.haze * .42f
            // Not sure where the car is? Then the arrow is literally not in focus.
            val soft = l.haze * 15.dp.toPx()
            renderEffect = if (canBlur && soft > .5f) BlurEffect(soft, soft, TileMode.Decal) else null
            compositingStrategy = CompositingStrategy.Offscreen
        },
    ) {
        motion.revision
        val l = motion.look
        fill(pose, l)
        val unit = ringRadius(size.minDimension) * .5f * l.size
        val a = Math.toRadians(upright(l).toDouble())
        val go = l.push * unit * .5f
        val c = center + Offset(sin(a).toFloat(), -cos(a).toFloat()) * go
        if (Build.VERSION.SDK_INT >= 29) {
            val rim = drawIntoCanvas { solid.draw(it.nativeCanvas, pose, c.x, c.y, unit) }
            // Triangles have rough edges. Rubbing out everything around the outline gives a clean one. It has to be the
            // outside that is painted: keeping only the inside would leave the pixels beyond the outline untouched.
            rim.fillType = PathFillType.EvenOdd
            rim.addRect(androidx.compose.ui.geometry.Rect(c, unit * 1.7f))
            drawPath(rim, Color.Black, blendMode = BlendMode.DstOut)
        } else drawPath(solid.draw(null, pose, c.x, c.y, unit), Color(pose.mr, pose.mg, pose.mb))
        if (l.tile > .35f) car(solid, pose, c, unit, ((l.tile - .35f) / .65f).coerceIn(0f, 1.1f), stand)
    }
}

private inline fun <T> DrawScope.drawIntoCanvas(block: (androidx.compose.ui.graphics.Canvas) -> T): T = block(drawContext.canvas)

private fun fill(p: Solid.Pose, l: Look) {
    val lamp = Ink.accent
    val raw = when (l.finish) { Finish.CERAMIC -> Color(0xFFF2F2F5); Finish.METAL -> Color(0xFFC9CDD4); Finish.COLOUR -> lerp(lamp, Color.White, .06f) }
    val metal = l.finish == Finish.METAL
    p.metal = if (metal) 1f - l.tile.coerceIn(0f, 1f) else 0f
    p.polish = l.polish; p.facing = (l.lock * l.reach).coerceIn(0f, 1f)
    // Facing the car stains the glaze red. Metal stays metal: its red is only what it mirrors of the lamp.
    val stain = if (metal) l.tile else maxOf(l.lock * l.reach, l.tile, if (l.reach < .5f) l.lock else 0f)
    val made = lerp(raw, lamp, stain.coerceIn(0f, 1f))
    p.angle = upright(l)
    p.arrow = l.arrow.coerceAtLeast(0f); p.drop = l.drop.coerceAtLeast(0f); p.dot = l.dot.coerceAtLeast(0f); p.tile = l.tile.coerceAtLeast(0f)
    // Ceramic is hard. It bends, rolls and nods far less than the other finishes, unless told otherwise.
    val soft = when (l.bend) { Bend.FIRM -> .3f; Bend.LOOSE -> 1f; Bend.USUAL -> if (l.finish == Finish.CERAMIC) .3f else 1f }
    p.trail = l.trail * soft; p.bank = l.bank * soft * l.weight; p.nod = l.nod * soft * l.weight
    val give = 1.5f * l.sway
    p.leanX = (l.leanX * give).coerceIn(-.42f, .42f); p.leanY = (l.leanY * give).coerceIn(-.42f, .42f)
    p.room.set(l.heading, l.upX, l.upY, l.upZ)
    p.lampAngle = l.lamp; p.lamp = l.light * (1 - l.haze * .5f); p.lampReach = l.reach.coerceIn(0f, 1f)
    p.r = l.tint.red; p.g = l.tint.green; p.b = l.tint.blue
    p.mr = made.red; p.mg = made.green; p.mb = made.blue
}

/** The car tile always stands upright and only an arrow has a direction, so it straightens up as it changes. */
private fun upright(l: Look): Float = Geo.delta(0f, l.angle) * (1f - (l.tile + l.dot).coerceIn(0f, 1f))

/** What drawing the car needs again every frame. */
private class Stand { val m = android.graphics.Matrix(); val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); val rim = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE } }

/**
 * The car on the tile, as a thing with a thickness: cut from solid, standing on the pillow, leaning with it in the
 * same perspective. Its sides are drawn as thin sheets from the bottom up, so you see round it as the phone tilts.
 */
private fun DrawScope.car(solid: Solid, pose: Solid.Pose, c: Offset, unit: Float, grown: Float, s: Stand) {
    if (unit * grown <= 1f) return
    val k = drawContext.canvas.nativeCanvas
    val face = Ink.onAccent; val dark = face.red < .5f
    val key = pose.room.key
    // The overhead lamp, seen from the car's top: how much of it lands there, and which way the shadow falls.
    val top = (.80f + .20f * (key[2] + .35f * (key[0] * sin(pose.leanX) - key[1] * sin(pose.leanY)))).coerceIn(.72f, 1f)
    fun grey(v: Float) = (if (dark) (v * 58).toInt() else (v * 255).toInt().coerceIn(0, 255)).let { android.graphics.Color.rgb(it, it, it) }
    fun at(h: Float, scale: Float, dx: Float = 0f, dy: Float = 0f) { solid.sheet(pose, h, c.x, c.y, unit, s.m); s.m.preTranslate(dx, dy); s.m.preScale(scale * grown, scale * grown) }
    // Its shadow on the pillow, soft because the lamp is not a point.
    s.paint.shader = null
    for (i in 0 until 5) { at(FOOT - .005f, 1.02f + i * .022f, -key[0] * (.02f + i * .008f), -key[1] * (.02f + i * .008f) + .012f); s.paint.color = 0x16000000; k.save(); k.concat(s.m); k.drawPath(CarShape.path, s.paint); k.restore() }
    for (i in 0..SHEETS) {
        val t = i / SHEETS.toFloat()
        // The upper edge is rounded off, and catches more light the more it faces up.
        val round = ((t - .72f) / .28f).coerceIn(0f, 1f)
        at(FOOT + THICK * t, 1f - .030f * round * round)
        s.paint.color = grey(if (t < .72f) .40f + .22f * t else .56f + (top - .56f) * round)
        k.save(); k.concat(s.m); k.drawPath(CarShape.path, s.paint); k.restore()
    }
    // The top face: brighter towards the lamp, with a thin glint along the edge it comes over.
    val gx = key[0] * .5f; val gy = key[1] * .5f
    s.paint.shader = android.graphics.LinearGradient(gx, gy, -gx, -gy, grey(1f), grey(top * .86f), android.graphics.Shader.TileMode.CLAMP)
    s.rim.strokeWidth = .012f; s.rim.shader = android.graphics.LinearGradient(gx, gy, -gx, -gy, if (dark) 0x8CFFFFFF.toInt() else -1, 0, android.graphics.Shader.TileMode.CLAMP)
    k.save(); k.concat(s.m); k.drawPath(CarShape.path, s.paint); k.drawPath(CarShape.path, s.rim); k.restore()
}
private const val SHEETS = 14
private const val FOOT = .185f
private const val THICK = .125f
