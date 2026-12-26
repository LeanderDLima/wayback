package com.leanderdlima.wayback.ui

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.dial.Motion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay

/*
 * One ticket. It slides up when you park, its number and line become the head of the card at the bottom, and when you find
 * the car it flies off. Its record is then a slide in the log, see SlideBox.
 */

private fun dashes(d: Density) = with(d) { PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())) }

@Composable
fun Perforation(modifier: Modifier = Modifier.padding(vertical = 10.dp)) = Canvas(modifier.fillMaxWidth().height(1.dp)) {
    drawLine(Ink.line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx(), pathEffect = dashes(this))
}

// ---- the ticket ----

private val WIDE = 272.dp
private val ROUND = 22.dp
private val BITE = 7.dp

/** One half: the whole of it, and its cut edge. */
private class Half(val body: Path, val rim: Path)

private fun half(size: Size, d: Density, upper: Boolean, foot: Dp): Half = with(d) {
    val w = size.width; val h = size.height; val r = ROUND.toPx(); val b = BITE.toPx(); val f = foot.toPx()
    val y = if (upper) h else 0f
    fun Path.cut() {
        moveTo(b, y)
        if (upper) {
            arcTo(Rect(Offset(0f, h), b), 0f, -90f, false); lineTo(0f, r); arcTo(Rect(0f, 0f, 2 * r, 2 * r), 180f, 90f, false)
            lineTo(w - r, 0f); arcTo(Rect(w - 2 * r, 0f, w, 2 * r), 270f, 90f, false); lineTo(w, h - b); arcTo(Rect(Offset(w, h), b), 270f, -90f, false)
        } else {
            arcTo(Rect(Offset(0f, 0f), b), 0f, 90f, false); lineTo(0f, h - f)
            if (f > 0f) arcTo(Rect(0f, h - 2 * f, 2 * f, h), 180f, -90f, false)
            lineTo(w - f, h)
            if (f > 0f) arcTo(Rect(w - 2 * f, h - 2 * f, w, h), 90f, -90f, false)
            lineTo(w, b); arcTo(Rect(Offset(w, 0f), b), 90f, 90f, false)
        }
    }
    // The upper half reaches a pixel under the lower one, or a seam would show while they are still one piece.
    val under = if (upper) 1f else 0f
    Half(
        Path().apply { cut(); lineTo(w - b, y + under); lineTo(b, y + under); close() },
        Path().apply { cut() },
    )
}

/**
 * What the ticket is made of: the same dark glass as the card you can share, with the car's lamp on it. The light comes
 * from where the car is on the dial above.
 */
private fun Modifier.sheet(upper: Boolean, foot: Dp, motion: Motion) = drawWithCache {
    val half = half(size, this, upper, foot)
    val dash = dashes(this)
    val line = 1.dp.toPx()
    onDrawBehind {
        motion.revision
        val w = size.width
        val lamp = Offset(w * (.5f + .5f * sin(Math.toRadians(motion.look.lamp.toDouble())).toFloat()), (if (upper) -12 else -76).dp.toPx())
        drawPath(half.body, Brush.verticalGradient(if (upper) listOf(Color(0xFF1E1E21), Color(0xFF18181B)) else listOf(Color(0xFF18181B), Color(0xFF111113))))
        drawPath(half.body, Brush.radialGradient(0f to Ink.accent.copy(alpha = .38f), .5f to Ink.accent.copy(alpha = .10f), 1f to Color.Transparent, center = lamp, radius = w * .95f))
        drawPath(half.rim, Brush.radialGradient(0f to lerp(Ink.accent, Color.White, .5f).copy(alpha = .9f), 1f to Color.White.copy(alpha = .16f), center = lamp, radius = w), style = Stroke(line))
        if (!upper) drawLine(Color.White.copy(alpha = .26f), Offset(BITE.toPx() * 1.8f, 0f), Offset(w - BITE.toPx() * 1.8f, 0f), line, pathEffect = dash)
    }
}

/** A small word over what it means, the way the rest of the app writes a reading. */
@Composable
private fun Reading(what: Pair<String, String>, modifier: Modifier, side: Alignment.Horizontal) = Column(modifier, horizontalAlignment = side) {
    Say(what.first, size = 12, color = Ink.faint, lines = 1)
    Say(what.second, size = 17, weight = 600, lines = 1)
}

/** The ticket itself: the number on top, and under the line what goes with it. */
@Composable
private fun Slip(
    name: String, left: Pair<String, String>, right: Pair<String, String>, foot: Dp, motion: Motion,
    modifier: Modifier = Modifier,
) = Column(modifier.width(WIDE)) {
    Row(Modifier.fillMaxWidth().sheet(true, 0.dp, motion).padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        BasicText(name, Modifier.weight(1f).padding(end = 12.dp), style = pixel(if (name.length > 11) 19 else 28), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.size(9.dp).background(Ink.accent, CircleShape))
    }
    Row(Modifier.fillMaxWidth().sheet(false, foot, motion).padding(start = 18.dp, end = 18.dp, top = 13.dp, bottom = 15.dp), Arrangement.spacedBy(12.dp)) {
        Reading(left, Modifier.weight(1f), Alignment.Start)
        Reading(right, Modifier.weight(1f), Alignment.End)
    }
}

/** Blurs along the way something is moving, by how many pixels it went since the last frame. Standing still it is sharp. */
private fun GraphicsLayerScope.smear(x: Float, y: Float) {
    val most = 16.dp.toPx()
    val bx = (abs(x) * .55f).coerceAtMost(most); val by = (abs(y) * .55f).coerceAtMost(most)
    renderEffect = if (Build.VERSION.SDK_INT < 31 || maxOf(bx, by) < .8f) null else BlurEffect(bx, by, TileMode.Decal)
}

/** A blur is cut off at the edge of what it is drawn on. This gives the ticket some air around it, without taking up more room. */
private fun Modifier.airy(air: Dp, layer: GraphicsLayerScope.() -> Unit) = layout { m, room ->
    val e = air.roundToPx()
    val p = m.measure(room.offset(2 * e, 2 * e))
    layout(p.width - 2 * e, p.height - 2 * e) { p.place(-e, -e) }
}.graphicsLayer(layer).padding(air)

// ---- parking ----

/**
 * You parked, so here is your ticket. It slides up out of the top edge of the glass at the bottom in one go, stays long
 * enough to read the number, and slides back into the glass, where the same number is then the head of the card. Only to look
 * at: it takes no touches, and the same is said elsewhere. [onShow] says when it is out.
 */
@Composable
fun Printed(vm: WaybackModel, motion: Motion, onShow: (Boolean) -> Unit, slot: () -> Rect) {
    val still = LocalStill.current
    val view = LocalView.current
    val id = vm.capture?.spotId
    var seen by remember { mutableStateOf(id) } // turning the phone does not print it again
    var ticket by remember { mutableStateOf<Spot?>(null) }
    val out = remember { Animatable(0f) }
    LaunchedEffect(id) {
        if (id != null && id != seen) {
            seen = id
            // Taking the position again is not a new ticket.
            val spot = vm.spot(id)?.takeIf { System.currentTimeMillis() - it.created < 10_000 }
            if (spot != null) {
                out.snapTo(0f); ticket = spot; onShow(true)
                if (still) { out.snapTo(1f); delay(2_000); out.snapTo(0f) }
                else {
                    delay(300) // the glass is still growing
                    Touch.out(view)
                    out.animateTo(1f, tween(620, easing = LinearOutSlowInEasing))
                    delay(1_700)
                    out.animateTo(0f, tween(460, easing = FastOutLinearInEasing))
                }
            }
        } else if (id == null) {
            seen = null
            if (out.value > 0f && !still) out.animateTo(0f, tween(280, easing = FastOutLinearInEasing)) else out.snapTo(0f)
        }
        ticket = null
        onShow(false)
    }
    val s = ticket ?: return
    val now = vm.spot(s.id) ?: s
    val garage = vm.sites.firstOrNull { it.id == now.site }?.name
    Box(Modifier.clearAndSetSemantics {}.above(slot).clipToBounds()) {
        Slip(
            now.serial, "Parked" to vm.clock(s.created), if (garage != null) "Garage" to garage else "Date" to stamp(s.created).substringBefore(','), 0.dp, motion,
            Modifier.graphicsLayer { translationY = size.height * (1f - out.value); smear(0f, if (out.isRunning) out.velocity * size.height / 60f else 0f) },
        )
    }
}

/** Centred over the glass at the bottom, [gap] above it. Lying on its side the phone may have no room there. Then there is no ticket. */
private fun Modifier.above(slot: () -> Rect, gap: Dp = 0.dp, onPlace: (Offset) -> Unit = {}) = layout { m, room ->
    val p = m.measure(room.copy(minWidth = 0, minHeight = 0))
    layout(room.maxWidth, room.maxHeight) {
        val at = slot()
        val x = (at.center.x - p.width / 2f).toInt()
        val y = at.top.toInt() - p.height - gap.roundToPx()
        if (!at.isEmpty && y >= 0) { onPlace(Offset(x.toFloat(), y.toFloat())); p.place(x, y) }
    }
}

// ---- finding ----

// When what happens, in milliseconds from the moment the car is found.
private const val RISEN = 380f
private const val OFF = 1_450f
private const val AWAY = 2_050f
/** How much of the flight is spent dipping first, the way you draw back before a throw. */
private const val DIP = .26f

private fun part(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
private fun rise(t: Float) = LinearOutSlowInEasing.transform(part(t, 0f, RISEN))
private fun dip(t: Float): Float { val q = part(t, OFF, OFF + (AWAY - OFF) * DIP * 2); return sin(q * PI.toFloat()) }
private fun flight(t: Float): Float { val q = part(t, OFF + (AWAY - OFF) * DIP, AWAY); return q * q * q }

/**
 * You found it. The ticket comes up once more with how long you stayed, draws back a little, and flies off the top of
 * the screen. Only to look at. One clock runs all of it, so it can say how fast it is moving and blur by that much.
 */
@Composable
fun Flown(vm: WaybackModel, motion: Motion, slot: () -> Rect) {
    val s = vm.kept ?: return
    val still = LocalStill.current
    val view = LocalView.current
    val clock = remember(s) { Animatable(0f) }
    val home = remember(s) { floatArrayOf(0f) }
    LaunchedEffect(s) {
        if (still) { clock.snapTo(RISEN); delay(1_800) }
        else {
            clock.animateTo(OFF, tween(OFF.toInt(), easing = LinearEasing))
            Touch.fly(view)
            clock.animateTo(AWAY, tween((AWAY - OFF).toInt(), easing = LinearEasing))
        }
        vm.putAway()
    }
    val found = s.foundAt ?: s.created
    Box(Modifier.clearAndSetSemantics {}.above(slot, 14.dp) { home[0] = it.y }) {
        Slip(
            s.serial, "Stayed" to Readout.age(found - s.created).calm(), "Found" to vm.clock(found), ROUND, motion,
            Modifier.airy(AIR) {
                val t = clock.value
                val up = home[0] + size.height + 40.dp.toPx() // all of it past the top, tilted as it is
                fun y(m: Float) = (1f - rise(m)) * 34.dp.toPx() + dip(m) * 12.dp.toPx() - flight(m) * up
                val go = flight(t)
                alpha = rise(t)
                translationY = y(t); translationX = go * 46.dp.toPx()
                rotationZ = -1.5f * dip(t) + 9f * go
                smear(0f, y(t) - y(t - 16f))
            },
        )
    }
}

private val AIR = 18.dp
