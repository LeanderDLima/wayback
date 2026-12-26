package com.leanderdlima.wayback.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.Air
import com.leanderdlima.wayback.core.CompassState
import com.leanderdlima.wayback.core.GpsState
import com.leanderdlima.wayback.data.Extra
import com.leanderdlima.wayback.data.SunLight
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/** What a gauge has to show. [at] is the part that moves, [mark] a second value that some of them need. */
private class Shown(val at: Float, val mark: Float = 0f, val tone: Color = Ink.white)

private fun shown(vm: WaybackModel, x: Extra): Shown? = when (x) {
    Extra.HEIGHT -> vm.aboveCar?.let { Shown((it.metres / 12).toFloat().coerceIn(-1f, 1f), 1f) } ?: vm.sinceOpening?.let { Shown((it.metres / 12).toFloat().coerceIn(-1f, 1f)) }
    Extra.PRESSURE -> vm.barometer.hpa.takeIf { !it.isNaN() }?.let { p -> val low = if (p < 960f) 600f else 960f; Shown(((p - low) / (1060f - low)).coerceIn(0f, 1f), (1013.25f - low) / (1060f - low)) }
    Extra.SATELLITES -> vm.sats?.let { Shown(it.first.toFloat(), it.second.toFloat()) }
    Extra.SIGNAL -> vm.sky?.let { Shown(((it.strength - 10) / 35f).coerceIn(0f, 1f), tone = if (it.strength < 25) Ink.unsure else Ink.white) }
    Extra.BEARING -> vm.guidance?.takeIf { vm.capture == null && !vm.leaving && !it.arrived }?.bearing?.let { Shown(vm.onDial(it)) }
    Extra.WALK -> vm.guidance?.takeIf { vm.capture == null && !vm.leaving && !it.arrived }?.distance?.let { Shown((it / 1.3 / 60).toFloat().coerceIn(0f, 7f)) }
    // Half way is what the Earth's field should be here, so anything off the middle is steel.
    Extra.FIELD -> vm.heading.fieldUt?.let { Shown((it / (vm.heading.expectedUt ?: 45f) / 2).coerceIn(0f, 1f), tone = if (vm.heading.state == CompassState.INTERFERENCE) Ink.fault else Ink.white) }
    Extra.SPEED -> vm.fix?.takeIf { vm.gps == GpsState.LIVE }?.speed?.let { Shown(sqrt((it * 3.6f / 120f).coerceIn(0f, 1f))) }
    Extra.ALTITUDE -> vm.fix?.altitude?.let { Shown(sqrt((it.toFloat() / 3000f).coerceIn(0f, 1f))) }
    Extra.SUN -> vm.sun?.let { Shown(it.height, it.bearing, if (vm.settings.sun == SunLight.YELLOW) Ink.sun else Ink.white) }
    Extra.LIGHT -> vm.dusk.lux?.let { Shown((log10(it + 1f) / 4.5f).coerceIn(0f, 1f)) }
    Extra.AGE -> vm.fix?.let { val s = it.ageMs(vm.elapsedNow) / 1000f; Shown((1 - s / 30f).coerceIn(0f, 1f), tone = if (s > 10) Ink.unsure else Ink.white) }
    Extra.DUSK -> vm.sunNext?.let { Shown((1 - (it.at - vm.wallNow) / 43_200_000f).coerceIn(0f, 1f), if (it.rises) 1f else 0f, if (vm.settings.sun == SunLight.YELLOW) Ink.sun else Ink.white) }
}

/**
 * Each sensor drawn the way it works: a bar of air, a dome of satellites, a needle that steel pushes aside. The number
 * beside it is the exact one, so screen readers skip the picture. The accent stays what it always is, your car.
 */
@Composable
fun Gauge(vm: WaybackModel, x: Extra, modifier: Modifier = Modifier) {
    val s = shown(vm, x)
    val at by animateFloatAsState(s?.at ?: 0f, if (LocalStill.current || x == Extra.BEARING) snap() else spring(.8f, 120f, .002f), label = "gauge")
    Canvas(modifier.size(48.dp, 26.dp)) {
        val mark = s?.mark ?: 0f
        val ink = s?.tone ?: Color.Transparent
        when (x) {
            Extra.HEIGHT -> floors(at, mark > 0f, s != null)
            Extra.PRESSURE -> air(at, mark, ink)
            Extra.SATELLITES -> dome(at, mark, ink)
            Extra.SIGNAL -> bars(at, ink)
            Extra.BEARING -> pointer(at, s != null)
            Extra.WALK -> path(at, s != null)
            Extra.FIELD -> needle(at, ink)
            Extra.SPEED -> chevrons(at, ink)
            Extra.ALTITUDE -> peak(at, s != null)
            Extra.SUN -> sky(at, mark, ink)
            Extra.LIGHT -> lamp(at, ink)
            Extra.AGE -> clock(at, ink)
            Extra.DUSK -> horizon(at, mark > 0f, ink)
        }
    }
}

private val off = Color(0x33FFFFFF)
private val DrawScope.thin get() = 1.5.dp.toPx()
private fun polar(c: Offset, r: Float, deg: Float): Offset { val a = Math.toRadians(deg.toDouble()); return Offset(c.x + r * sin(a).toFloat(), c.y - r * cos(a).toFloat()) }

/** Floors, seen from the side. You are the dot, the car is the block. With no car, the ring is where you started. */
private fun DrawScope.floors(at: Float, car: Boolean, on: Boolean) {
    val step = (size.height - 2.dp.toPx()) / 4
    for (i in 0..4) (1.dp.toPx() + i * step).let { y -> drawLine(off, Offset(8.dp.toPx(), y), Offset(size.width - 8.dp.toPx(), y), 1.dp.toPx()) }
    if (!on) return
    val m = size.height / 2; val go = at * (m - 4.dp.toPx())
    if (car) {
        val b = Size(10.dp.toPx(), 6.dp.toPx())
        drawRoundRect(Ink.accent, Offset(center.x + 4.dp.toPx(), m + go - b.height / 2), b, CornerRadius(2.dp.toPx()))
        drawCircle(Ink.white, 3.dp.toPx(), Offset(center.x - 8.dp.toPx(), m))
    } else {
        drawCircle(Ink.faint, 3.dp.toPx(), Offset(center.x - 8.dp.toPx(), m), style = Stroke(thin))
        drawCircle(Ink.white, 3.dp.toPx(), Offset(center.x + 8.dp.toPx(), m - go))
    }
}

/** Air as a bar. The notch is the usual pressure at sea level: left of it is unsettled weather, or a hill. */
private fun DrawScope.air(at: Float, usual: Float, ink: Color) {
    val h = 9.dp.toPx(); val y = 4.dp.toPx(); val r = CornerRadius(h / 2)
    drawRoundRect(off, Offset(0f, y), Size(size.width, h), r)
    if (ink != Color.Transparent) {
        clipRect(right = size.width * at) { drawRoundRect(ink, Offset(0f, y), Size(size.width, h), r) }
        (size.width * usual).let { drawLine(Ink.white, Offset(it, y + h + 3.dp.toPx()), Offset(it, y + h + 9.dp.toPx()), 2.dp.toPx(), StrokeCap.Round) }
    }
    for (i in 1..9) (size.width * i / 10).let { drawLine(off, Offset(it, y + h + 3.dp.toPx()), Offset(it, y + h + 6.dp.toPx()), 1.dp.toPx()) }
}

/** The sky from the side. Every dot is a satellite it hears, and the bright ones are in use. */
private fun DrawScope.dome(used: Float, heard: Float, ink: Color) {
    val c = Offset(center.x, size.height - 1.dp.toPx())
    val rows = intArrayOf(6, 10, 14, 18)
    var n = 0
    for ((i, count) in rows.withIndex()) {
        val r = (8 + i * 5).dp.toPx()
        for (k in 0 until count) {
            val p = polar(c, r, -84f + 168f * k / (count - 1))
            if (n < heard.toInt()) drawCircle(if (n < used.toInt()) ink else Ink.faint.copy(alpha = .35f), (if (n < used.toInt()) 1.6f else 1.2f).dp.toPx(), p)
            n++
        }
    }
    if (heard < 1f) drawArc(off, 180f, 180f, false, Offset(c.x - 23.dp.toPx(), c.y - 23.dp.toPx()), Size(46.dp.toPx(), 46.dp.toPx()), style = Stroke(1.dp.toPx()))
}

private fun DrawScope.bars(at: Float, ink: Color) {
    val w = 5.dp.toPx(); val gap = 3.dp.toPx(); val x0 = (size.width - 5 * w - 4 * gap) / 2
    for (i in 0 until 5) {
        val h = size.height * (.28f + .18f * i); val p = Offset(x0 + i * (w + gap), size.height - h); val r = CornerRadius(1.5.dp.toPx())
        drawRoundRect(off, p, Size(w, h), r)
        val fill = (at * 5 - i).coerceIn(0f, 1f)
        if (fill > 0f) clipRect(top = size.height - h * fill) { drawRoundRect(ink, p, Size(w, h), r) }
    }
}

/** A map with north up, and the car on its edge. */
private fun DrawScope.pointer(deg: Float, on: Boolean) {
    val r = 11.dp.toPx()
    drawCircle(off, r, style = Stroke(thin))
    drawLine(Ink.white, polar(center, r - 2.dp.toPx(), 0f), polar(center, r + 2.dp.toPx(), 0f), 2.dp.toPx(), StrokeCap.Round)
    if (!on) return
    drawLine(Ink.accent, center, polar(center, r, deg), 2.dp.toPx(), StrokeCap.Round)
    drawCircle(Ink.accent, 3.5.dp.toPx(), polar(center, r, deg))
}

/** A dot for every minute still to walk, and the car at the end. */
private fun DrawScope.path(minutes: Float, on: Boolean) {
    val y = center.y; val gap = size.width / 8
    for (i in 0 until 7) {
        // Alternate sides, like feet.
        val near = 6 - i
        val lit = ((minutes - near).coerceIn(0f, 1f)).let { if (on && near == 0) 1f else it }
        val p = Offset(gap * (i + .5f), y + (if (i % 2 == 0) -3 else 3).dp.toPx())
        drawCircle(off, 1.5.dp.toPx(), p)
        if (on && lit > 0f) drawCircle(Ink.white, 2.dp.toPx(), p, alpha = lit)
    }
    val b = Size(7.dp.toPx(), 11.dp.toPx())
    drawRoundRect(if (on) Ink.accent else off, Offset(size.width - b.width, y - b.height / 2), b, CornerRadius(2.dp.toPx()))
}

/** Straight up is normal for this place. Steel swings it. */
private fun DrawScope.needle(at: Float, ink: Color) {
    val c = Offset(center.x, size.height - 3.dp.toPx()); val r = 20.dp.toPx()
    val box = Offset(c.x - r, c.y - r); val s = Size(r * 2, r * 2)
    drawArc(off, 190f, 160f, false, box, s, style = Stroke(thin, cap = StrokeCap.Round))
    drawArc(Ink.soft, 247f, 46f, false, box, s, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
    if (ink == Color.Transparent) return
    drawLine(ink, c, polar(c, r - 4.dp.toPx(), -80f + 160f * at), 2.dp.toPx(), StrokeCap.Round)
    drawCircle(ink, 2.5.dp.toPx(), c)
}

private fun DrawScope.chevrons(at: Float, ink: Color) {
    val h = 6.dp.toPx(); val w = 5.dp.toPx(); val gap = 8.5.dp.toPx(); val x0 = center.x - (4 * gap + w) / 2
    for (i in 0 until 5) {
        val x = x0 + i * gap
        val p = Path().apply { moveTo(x, center.y - h); lineTo(x + w, center.y); lineTo(x, center.y + h) }
        val line = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(p, off, style = line)
        val lit = (at * 5 - i).coerceIn(0f, 1f)
        if (lit > .02f && ink != Color.Transparent) drawPath(p, ink, alpha = lit, style = line)
    }
}

/** A mountain filled to your height. */
private fun DrawScope.peak(at: Float, on: Boolean) {
    val b = size.height - 1.dp.toPx(); val t = 2.dp.toPx(); val w = size.width
    val p = Path().apply { moveTo(w * .06f, b); lineTo(w * .40f, t); lineTo(w * .56f, b * .52f); lineTo(w * .68f, b * .34f); lineTo(w * .94f, b); close() }
    if (on) clipRect(top = b - (b - t) * at.coerceAtLeast(.06f)) { drawPath(p, Ink.white) }
    drawPath(p, off, style = Stroke(thin, join = StrokeJoin.Round))
}

/** The sun's real height over the horizon: morning on the left, evening on the right, noon near the top. */
private fun DrawScope.sky(height: Float, bearing: Float, ink: Color) {
    val y = size.height - 4.dp.toPx(); val r = 19.dp.toPx(); val c = Offset(center.x, y)
    drawArc(off, 180f, 180f, false, Offset(c.x - r, y - r), Size(r * 2, r * 2), style = Stroke(1.dp.toPx()))
    drawLine(off, Offset(0f, y), Offset(size.width, y), thin, StrokeCap.Round)
    if (ink == Color.Transparent) return
    val up = height.coerceIn(-10f, 90f)
    val p = polar(c, r, (90 - up) * if (bearing < 180f) -1 else 1)
    if (height > -.8f) { drawCircle(ink, 6.dp.toPx(), p, alpha = .25f); drawCircle(ink, 3.5.dp.toPx(), p) } else drawCircle(Ink.faint, 3.dp.toPx(), p, style = Stroke(thin))
}

/** The brighter it is, the longer the rays. */
private fun DrawScope.lamp(at: Float, ink: Color) {
    drawCircle(off, 3.5.dp.toPx())
    if (ink == Color.Transparent) return
    drawCircle(ink, 3.5.dp.toPx(), alpha = .35f + .65f * at)
    val a = 6.dp.toPx()
    for (i in 0 until 8) if (at > .03f) drawLine(ink, polar(center, a, i * 45f), polar(center, a + 6.5.dp.toPx() * at, i * 45f), 2.dp.toPx(), StrokeCap.Round, alpha = .4f + .6f * at)
}

/** Runs out in half a minute, unless a new position fills it again. */
private fun DrawScope.clock(at: Float, ink: Color) {
    val r = 10.dp.toPx(); val line = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
    drawCircle(off, r, style = Stroke(3.dp.toPx()))
    if (ink != Color.Transparent && at > .01f) drawArc(ink, -90f, 360f * at, false, center - Offset(r, r), Size(r * 2, r * 2), style = line)
}

/** The sun closing in on the horizon, from above for sunset and from below for sunrise. */
private fun DrawScope.horizon(at: Float, rises: Boolean, ink: Color) {
    val y = size.height * .66f; val r = 6.dp.toPx()
    drawLine(Ink.faint, Offset(4.dp.toPx(), y), Offset(size.width - 4.dp.toPx(), y), thin, StrokeCap.Round)
    if (ink == Color.Transparent) return
    val far = (1 - at) * 11.dp.toPx()
    if (rises) drawCircle(ink, r, Offset(center.x, (y + far).coerceAtMost(size.height - r)), alpha = .45f, style = Stroke(thin))
    clipRect(bottom = y) { drawCircle(ink, r, Offset(center.x, y + if (rises) far else -far)) }
    val x = size.width - 9.dp.toPx(); val d = 3.dp.toPx() * if (rises) -1 else 1
    val m = y - 9.dp.toPx()
    drawPath(Path().apply { moveTo(x - 3.dp.toPx(), m - d / 2); lineTo(x, m + d / 2); lineTo(x + 3.dp.toPx(), m - d / 2) }, Ink.soft, style = Stroke(thin, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** A day of air. The line turns thin where the app was closed, because nobody was measuring. */
@Composable
fun AirTrace(air: List<Air.Sample>, now: Long, modifier: Modifier = Modifier) = Canvas(modifier) {
    for (i in 0..4) (size.width * i / 4).let { drawLine(off, Offset(it, 0f), Offset(it, size.height), 1.dp.toPx()) }
    val seen = air.filter { now - it.at in 0..Air.KEEP }
    if (seen.isEmpty()) return@Canvas
    // At least 6 hPa from top to bottom, so a calm day looks calm.
    val mid = (seen.maxOf { it.hpa } + seen.minOf { it.hpa }) / 2; val span = maxOf(6f, seen.maxOf { it.hpa } - seen.minOf { it.hpa })
    fun at(s: Air.Sample) = Offset(size.width * (1 - (now - s.at).toFloat() / Air.KEEP), size.height * (.5f - (s.hpa - mid) / span * .9f))
    seen.zipWithNext { a, b -> if (b.at - a.at < 45 * 60_000) drawLine(Ink.white, at(a), at(b), 2.dp.toPx(), StrokeCap.Round) else drawLine(off, at(a), at(b), 1.dp.toPx()) }
    seen.forEach { drawCircle(Ink.white, 1.5.dp.toPx(), at(it)) }
    drawCircle(Ink.white, 3.5.dp.toPx(), at(seen.last()))
}
