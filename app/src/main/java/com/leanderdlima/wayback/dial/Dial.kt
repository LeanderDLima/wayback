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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.core.Geo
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
fun Dial(motion: Motion, bezel: () -> List<Pair<String, String>?>, detail: Detail, modifier: Modifier) {
    Box(
        modifier.graphicsLayer {
            motion.revision
            rotationY = motion.look.leanX * 26f
            rotationX = motion.look.leanY * 26f
            cameraDistance = 14f * density
        },
    ) {
        Ring(motion, bezel, detail)
        Centre(motion)
    }
}

@Composable
private fun Ring(motion: Motion, bezel: () -> List<Pair<String, String>?>, detail: Detail) {
    val measure = rememberTextMeasurer()
    Box(Modifier.fillMaxSize().drawWithCache {
        val r = ringRadius(size.minDimension)
        // Part of the drawing, so it scales with the dial and not with the phone's text size. Small dials drop the numbers.
        val roomy = r > 118.dp.toPx()
        val k = (r / 150.dp.toPx()).coerceIn(.62f, 1.15f) / fontScale
        fun type(size: Int, weight: Int) = sans(size, weight, Color.White).let { it.copy(fontSize = it.fontSize * k) }
        val letters = listOf("N", "E", "S", "W").mapIndexed { i, s -> measure.measure(s, type(if (i == 0) 21 else 18, if (i == 0) 700 else 600)) }
        val numbers = if (!roomy || detail == Detail.MINIMAL) emptyMap() else (0 until 12).filter { it % 3 != 0 }.associateWith { measure.measure("${it * 30}", type(12, 500)) }
        val glyphs = HashMap<Char, androidx.compose.ui.text.TextLayoutResult>()
        fun glyph(ch: Char) = glyphs.getOrPut(ch) { measure.measure(ch.toString(), type(13, 600)) }
        val inset = (k * fontScale).coerceAtMost(1f)
        val c = Offset(size.width / 2, size.height / 2)
        val long = 15.dp.toPx() * inset; val short = 9.dp.toPx() * inset; val swell = 13.dp.toPx()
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
                val off = abs(Geo.delta(l.angle, a))
                val car = if (l.beacon > .01f) exp(-(off / width) * (off / width)) * l.beacon else 0f
                // The lamp also simply lights the marks near it, less with the square of the distance.
                val chord = 2 * sin(Math.toRadians(off / 2.0)).toFloat()
                val lit = l.light * l.beacon * (1 - l.haze * .5f) * lambert(chord * chord / .30f)
                // The scale is brightest where you read it, at the top, and falls away towards the back.
                val top = exp(-(a / 46f) * (a / 46f))
                val main = d % 30 == 0
                val mid = d % 10 == 0
                val alpha = ((if (main) .62f else if (mid) .40f else .20f) + top * (if (mid) .38f else .30f)) * known * on
                val len = (if (main) long else if (mid) short * 1.25f else short) * (1f + top * .16f) * (.4f + .6f * on)
                val rise = car * height * swell * 1.4f
                val rad = Math.toRadians(a.toDouble())
                val s = sin(rad).toFloat(); val k = -cos(rad).toFloat()
                drawLine(
                    lerp(Color.White.copy(alpha = alpha.coerceIn(0f, 1f)), Ink.accent, maxOf(car * 1.15f, lit * .85f).coerceIn(0f, 1f)),
                    Offset(c.x + s * (r - len), c.y + k * (r - len)), Offset(c.x + s * (r + rise), c.y + k * (r + rise)),
                    (if (main) 2.4f else 1.6f).dp.toPx() * (1f + car * .5f), StrokeCap.Round,
                )
            }
            // Letters ride the ring but stay upright. A tilted letter takes longer to read.
            for (i in 0 until 12) {
                val a = Geo.delta(0f, i * 30 - l.heading)
                val on = ((l.boot * 1.35f - abs(a) / 180f) / .35f).coerceIn(0f, 1f)
                val t = if (i % 3 == 0) letters[i / 3] else numbers[i] ?: continue
                val rad = Math.toRadians(a.toDouble())
                val q = r - (if (i % 3 == 0) 33 else 30).dp.toPx() * inset
                val top = exp(-(a / 40f) * (a / 40f))
                drawText(t, alpha = ((if (i % 3 == 0) .82f else .34f) + top * .3f).coerceAtMost(1f) * known * on,
                    topLeft = Offset(c.x + sin(rad).toFloat() * q - t.size.width / 2f, c.y - cos(rad).toFloat() * q - t.size.height / 2f))
            }
            if (detail != Detail.MINIMAL) level(l, c, r)
            arc(l, c, r)
            mark(l, c, r)
            // Engraved in the four corners a round dial leaves in a square, bent to the same circle.
            if (roomy && detail != Detail.MINIMAL) bezel().forEachIndexed { i, pair -> if (pair != null) engrave(pair.first, pair.second, floatArrayOf(-45f, 45f, 225f, 135f)[i], c, r + 33.dp.toPx() * inset, ::glyph) }
            motion.drew(System.nanoTime() - started)
        }
    })
}

/** Light arriving on a surface beside a lamp, for a distance squared in lamp heights. */
private fun lambert(q: Float): Float = 1f / ((1 + q) * kotlin.math.sqrt(1 + q))
private val FALL = FloatArray(9) { it / 8f }

/**
 * A spirit level bent around the glass. Flat, the bubble spreads into an even ring. Tilt the phone and it gathers
 * on the high side, shorter and brighter the steeper you hold it.
 */
private fun DrawScope.level(l: Look, c: Offset, r: Float) {
    if (l.level < .01f) return
    val q = r * .60f + 9.dp.toPx() * (r / 150.dp.toPx()).coerceIn(.55f, 1.1f)
    val box = Offset(c.x - q, c.y - q); val span = Size(q * 2, q * 2)
    val steep = kotlin.math.hypot(l.bubbleX, l.bubbleY).coerceAtMost(1f)
    val half = 7f + 173f * exp(-steep / .13f)
    val at = Math.toDegrees(kotlin.math.atan2(l.bubbleX, l.bubbleY).toDouble()).toFloat() - 90f
    drawCircle(Color.White, q, c, alpha = .07f, style = Stroke(1.dp.toPx()))
    val bright = .15f + .77f * (1 - exp(-steep / .16f))
    val w = (1.5f + 2.5f * (1 - exp(-steep / .2f))).dp.toPx()
    drawArc(Color.White.copy(alpha = bright), at - half, half * 2, false, box, span, style = Stroke(w, cap = StrokeCap.Round))
}

/** Text along a circle. Below the middle it runs the other way round, so it is never upside down. */
private fun DrawScope.engrave(name: String, value: String, middle: Float, c: Offset, r: Float, glyph: (Char) -> androidx.compose.ui.text.TextLayoutResult) {
    val text = "$name  $value"
    val low = abs(Geo.delta(0f, middle)) > 90
    val way = if (low) -1f else 1f
    val gap = .5.dp.toPx()
    val per = Math.toDegrees(1.0 / r).toFloat()
    var at = middle - way * text.sumOf { (glyph(it).size.width + gap).toDouble() }.toFloat() * per / 2
    for ((i, ch) in text.withIndex()) {
        val t = glyph(ch)
        val mid = at + way * t.size.width * per / 2
        if (ch != ' ') rotate(if (low) mid - 180 else mid, c) {
            drawText(t, alpha = if (i < name.length) .42f else .92f, topLeft = Offset(c.x - t.size.width / 2f, (if (low) c.y + r else c.y - r) - t.size.height / 2f))
        }
        at += way * (t.size.width + gap) * per
    }
}

/** The turn still to make, drawn as a thread from straight ahead to the car. It shortens as you turn. */
private fun DrawScope.arc(l: Look, c: Offset, r: Float) {
    if (l.beacon < .02f) return
    val q = r + 15.dp.toPx()
    val sweep = Geo.delta(0f, l.angle)
    val clear = (1 - l.haze * .7f) * l.beacon
    if (abs(sweep) > 4f) drawArc(
        Ink.accent.copy(alpha = .55f * clear), -90f, sweep, false, Offset(c.x - q, c.y - q), Size(q * 2, q * 2), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round),
    )
    val a = Math.toRadians(l.angle.toDouble())
    val at = Offset(c.x + sin(a).toFloat() * q, c.y - cos(a).toFloat() * q)
    val glow = 17.dp.toPx() * (1 + l.haze)
    drawCircle(Brush.radialGradient(listOf(Ink.accent.copy(alpha = .75f * clear * (.35f + .65f * l.shine)), Color.Transparent), at, glow), glow, at)
    drawCircle(lerp(Ink.accent, Color.White, .85f * (1 - l.haze)), 4.5.dp.toPx() * l.beacon, at)
}

/** Straight ahead. Fixed to the phone. */
private fun DrawScope.mark(l: Look, c: Offset, r: Float) {
    val w = 4.dp.toPx() + 1.5.dp.toPx() * l.lock * l.beacon
    val col = lerp(Color.White, Ink.accent, l.lock * l.beacon)
    drawLine(col, Offset(c.x, c.y - r - 6.dp.toPx()), Offset(c.x, c.y - r + 20.dp.toPx()), w, StrokeCap.Round)
}

@Composable
private fun Centre(motion: Motion) {
    val solid = remember { Solid() }
    val ghost = remember { Solid() }
    val pose = remember { Solid.Pose() }
    val glass = remember { Path() }
    val room = remember { Room() }
    // The glass the arrow floats over. It catches the car's light on that side, and the room's lamps on its rim.
    Canvas(Modifier.fillMaxSize()) {
        motion.revision
        val l = motion.look
        val r = ringRadius(size.minDimension) * .60f
        val g = center + Offset(-l.leanX, -l.leanY) * r * 1.6f
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .085f), Color.White.copy(alpha = .02f)), Offset(g.x, g.y - r * .7f), r * 1.7f), r)
        val a = Math.toRadians(l.angle.toDouble())
        val toward = Offset(sin(a).toFloat(), -cos(a).toFloat())
        val lit = l.light * l.reach * (1 - l.haze * .6f)
        if (lit > .02f) {
            // The same lamp that lights the arrow, at the same place and height, falling on flat glass.
            val reach = r * 3.2f
            val pool = Array(FALL.size) { i -> val d = FALL[i] * 3.2f; FALL[i] to Ink.accent.copy(alpha = (.62f * lit * lambert(d * d / .9f) * (1 - FALL[i])).coerceIn(0f, 1f)) }
            drawCircle(Brush.radialGradient(*pool, center = center + toward * r * 1.5f, radius = reach), r)
            drawCircle(Brush.linearGradient(listOf(lerp(Ink.accent, Color.White, .25f).copy(alpha = lit.coerceAtMost(1f)), Ink.accent.copy(alpha = .25f * lit), Color.Transparent), center + toward * r, center - toward * r * .2f), r, style = Stroke(2.dp.toPx()))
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
    if (canBlur) Canvas(Modifier.fillMaxSize().graphicsLayer { renderEffect = BlurEffect(9.dp.toPx(), 9.dp.toPx(), TileMode.Decal) }) {
        motion.revision
        val l = motion.look
        fill(pose, l)
        val unit = ringRadius(size.minDimension) * .5f * l.size
        val a = Math.toRadians(l.angle.toDouble())
        val go = Offset(sin(a).toFloat(), -cos(a).toFloat()) * (l.push * unit * .5f)
        val rim = ghost.draw(null, pose, center.x + go.x, center.y + go.y, unit)
        val dark = .88f * (1 - l.dot.coerceIn(0f, 1f) * .5f)
        if (Build.VERSION.SDK_INT >= 29) {
            glass.rewind(); glass.addOval(androidx.compose.ui.geometry.Rect(center, ringRadius(size.minDimension) * .60f))
            clipPath(glass) { ghost.shadow(drawContext.canvas.nativeCanvas, pose, center.x + go.x, center.y + go.y, unit, dark) }
        } else drawPath(rim, Color.Black, alpha = dark)
    }
    if (canBlur) Canvas(Modifier.fillMaxSize().graphicsLayer { renderEffect = BlurEffect(34.dp.toPx(), 34.dp.toPx(), TileMode.Decal) }) {
        motion.revision
        val l = motion.look
        val own = maxOf(l.lock, l.tile).coerceIn(0f, 1f)
        if (own < .02f) return@Canvas
        fill(pose, l)
        drawPath(ghost.draw(null, pose, center.x, center.y, ringRadius(size.minDimension) * .5f * l.size), Ink.accent, alpha = .62f * own)
    }
    Canvas(
        Modifier.fillMaxSize().graphicsLayer {
            motion.revision
            val l = motion.look
            translationX = -l.leanX * 46.dp.toPx()
            translationY = l.leanY * 46.dp.toPx()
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
            // Triangles have rough edges. Cutting along the outline gives a clean one.
            drawPath(rim, Color.White, blendMode = BlendMode.DstIn)
        } else drawPath(solid.draw(null, pose, c.x, c.y, unit), Color(pose.mr, pose.mg, pose.mb))
        if (l.tile > .35f) car(c + Offset(sin(pose.leanX), -sin(pose.leanY)) * (unit * .2f), unit * ((l.tile - .35f) / .65f).coerceIn(0f, 1.1f))
    }
}

private inline fun <T> DrawScope.drawIntoCanvas(block: (androidx.compose.ui.graphics.Canvas) -> T): T = block(drawContext.canvas)

private fun fill(p: Solid.Pose, l: Look) {
    val lamp = Ink.accent
    val raw = when (l.finish) { Finish.CERAMIC -> Color(0xFFF2F2F5); Finish.METAL -> Color(0xFFC9CDD4); Finish.COLOUR -> lerp(lamp, Color.White, .06f) }
    p.metal = if (l.finish == Finish.METAL) 1f - maxOf(l.lock * .5f, l.tile).coerceIn(0f, 1f) else 0f
    val made = lerp(raw, lamp, maxOf(l.lock * l.reach, l.tile, if (l.reach < .5f) l.lock else 0f).coerceIn(0f, 1f))
    p.angle = upright(l); p.trail = l.trail
    p.arrow = l.arrow.coerceAtLeast(0f); p.drop = l.drop.coerceAtLeast(0f); p.dot = l.dot.coerceAtLeast(0f); p.tile = l.tile.coerceAtLeast(0f)
    p.bank = l.bank; p.nod = l.nod
    p.leanX = (l.leanX * 1.5f).coerceIn(-.42f, .42f); p.leanY = (l.leanY * 1.5f).coerceIn(-.42f, .42f)
    p.room.set(l.heading, l.upX, l.upY, l.upZ)
    p.lampAngle = l.angle; p.lamp = l.light * (1 - l.haze * .5f); p.lampReach = l.reach.coerceIn(0f, 1f)
    p.r = lamp.red; p.g = lamp.green; p.b = lamp.blue
    p.mr = made.red; p.mg = made.green; p.mb = made.blue
}

/** The car tile always stands upright and only an arrow has a direction, so it straightens up as it changes. */
private fun upright(l: Look): Float = Geo.delta(0f, l.angle) * (1f - (l.tile + l.dot).coerceIn(0f, 1f))

/** A car from the front, cut out of the tile. */
private fun DrawScope.car(c: Offset, u: Float) {
    if (u <= 1f) return
    val w = Ink.onAccent
    val roof = Path().apply {
        moveTo(c.x - u * .30f, c.y - u * .02f)
        lineTo(c.x - u * .215f, c.y - u * .235f); quadraticTo(c.x - u * .19f, c.y - u * .30f, c.x - u * .12f, c.y - u * .30f)
        lineTo(c.x + u * .12f, c.y - u * .30f); quadraticTo(c.x + u * .19f, c.y - u * .30f, c.x + u * .215f, c.y - u * .235f)
        lineTo(c.x + u * .30f, c.y - u * .02f)
    }
    drawPath(roof, w, style = Stroke(u * .075f, cap = StrokeCap.Round))
    drawRoundRect(w, Offset(c.x - u * .37f, c.y - u * .05f), Size(u * .74f, u * .27f), androidx.compose.ui.geometry.CornerRadius(u * .10f))
    for (s in listOf(-1f, 1f)) {
        drawRoundRect(w, Offset(c.x + s * u * .265f - u * .06f, c.y + u * .14f), Size(u * .12f, u * .17f), androidx.compose.ui.geometry.CornerRadius(u * .04f))
        drawCircle(Ink.accent, u * .045f, Offset(c.x + s * u * .235f, c.y + u * .085f))
    }
}
