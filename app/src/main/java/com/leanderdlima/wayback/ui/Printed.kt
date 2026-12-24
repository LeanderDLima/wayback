package com.leanderdlima.wayback.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.data.Spot
import kotlinx.coroutines.delay

/*
 * One ticket, from parking to the log. It prints when you park, its number and tear line become the head of the card at
 * the bottom, it tears when you find the car, and the half you keep is the row in the log.
 */

// ---- paper ----

/** Paper with a bite out of its edge at both ends of the tear line, wherever that runs. */
private class Bitten(private val top: Dp, private val bottom: Dp, private val at: (Size, Density) -> List<Offset>) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val t = with(density) { CornerRadius(top.toPx()) }
        val b = with(density) { CornerRadius(bottom.toPx()) }
        val bite = with(density) { 6.dp.toPx() }
        val sheet = Path().apply { addRoundRect(RoundRect(Rect(0f, 0f, size.width, size.height), t, t, b, b)) }
        val bites = Path().apply { at(size, density).forEach { addOval(Rect(it, bite)) } }
        return Outline.Generic(Path.combine(PathOperation.Difference, sheet, bites))
    }
}

private val Paper = Color(0xFF232326)
private val atFoot = { s: Size, _: Density -> listOf(Offset(0f, s.height), Offset(s.width, s.height)) }
private val atHead = { s: Size, _: Density -> listOf(Offset(0f, 0f), Offset(s.width, 0f)) }
private val UpperHalf: Shape = Bitten(16.dp, 0.dp, atFoot)
private val LowerHalf: Shape = Bitten(0.dp, 16.dp, atHead)
/** Still in the machine, so its lower edge is straight. */
private val Emerging: Shape = Bitten(0.dp, 0.dp, atHead)

/** How far into a stub in the log the tear line runs. */
val STUB_TEAR = 72.dp
/** A row in the log: the tear line runs from top to bottom, with the level on one side and the rest on the other. */
val StubShape: Shape = Bitten(22.dp, 22.dp) { s, d -> with(d) { STUB_TEAR.toPx() }.let { listOf(Offset(it, 0f), Offset(it, s.height)) } }

private fun dashes(d: Density) = with(d) { PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())) }

@Composable
fun Perforation(modifier: Modifier = Modifier.padding(vertical = 10.dp)) = Canvas(modifier.fillMaxWidth().height(1.dp)) {
    drawLine(Ink.line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx(), pathEffect = dashes(this))
}

/** The tear line of a stub in the log, from bite to bite. */
fun Modifier.stubTear() = drawBehind {
    val x = STUB_TEAR.toPx(); val inn = 10.dp.toPx()
    drawLine(Ink.line, Offset(x, inn), Offset(x, size.height - inn), 1.dp.toPx(), pathEffect = dashes(this))
}

/** The ticket itself, in the two halves it tears into. Whoever shows it decides where each half goes. */
@Composable
private fun Slip(serial: String, left: String, right: String, foot: Shape, modifier: Modifier = Modifier, upper: Modifier = Modifier, lower: Modifier = Modifier) = Column(modifier.width(216.dp)) {
    Row(upper.fillMaxWidth().background(Paper, UpperHalf).padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        BasicText(serial, style = pixel(22))
        Box(Modifier.size(8.dp).background(Ink.accent, CircleShape))
    }
    Column(lower.fillMaxWidth().background(Paper, foot)) {
        Perforation(Modifier.padding(horizontal = 12.dp))
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 11.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Say(left, Modifier.weight(1f).padding(end = 10.dp), size = 14, weight = 600, lines = 1)
            BasicText(right, style = pixel(12, Ink.soft), maxLines = 1, softWrap = false)
        }
    }
}

// ---- parking ----

private const val LINES = 7

/**
 * You parked, so here is your ticket. It prints out of the top edge of the glass at the bottom, line by line, stays long
 * enough to read the number, and slides into the glass, where the same number is then the head of the card. Only to look
 * at: it takes no touches, and the same is said elsewhere. [onShow] says when it is out.
 */
@Composable
fun Printed(vm: WaybackModel, onShow: (Boolean) -> Unit, slot: () -> Rect) {
    val still = LocalStill.current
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
                    delay(260) // the glass is still growing
                    for (i in 1..LINES) { out.animateTo(i / LINES.toFloat(), tween(55, easing = LinearEasing)); delay(35) }
                    delay(1_500)
                    out.animateTo(0f, tween(280, easing = FastOutLinearInEasing))
                }
            }
        } else if (id == null) {
            seen = null
            if (out.value > 0f && !still) out.animateTo(0f, tween(160, easing = FastOutLinearInEasing)) else out.snapTo(0f)
        }
        ticket = null
        onShow(false)
    }
    val s = ticket ?: return
    val garage = vm.sites.firstOrNull { it.id == (vm.spot(s.id) ?: s).site }?.name
    Box(Modifier.clearAndSetSemantics {}.above(slot).clipToBounds()) {
        Slip(s.serial, garage ?: "Parked", vm.clock(s.created), Emerging, Modifier.graphicsLayer { translationY = size.height * (1f - out.value) })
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

/**
 * You found it. The ticket comes up once more, tears along its line, and the half with the number goes up into the
 * menu, where the log is. [log] is where that button stands. Only to look at, like the printing.
 */
@Composable
fun Torn(vm: WaybackModel, log: () -> Rect, slot: () -> Rect) {
    val s = vm.torn ?: return
    val still = LocalStill.current
    val view = LocalView.current
    val rise = remember(s) { Animatable(0f) }
    val rip = remember(s) { Animatable(0f) }
    val go = remember(s) { Animatable(0f) }
    val home = remember(s) { floatArrayOf(0f, 0f) }
    LaunchedEffect(s) {
        if (still) { rise.snapTo(1f); delay(1_800) }
        else {
            rise.animateTo(1f, tween(200, easing = LinearOutSlowInEasing))
            delay(420)
            Touch.tear(view)
            rip.animateTo(1f, tween(150, easing = LinearEasing))
            delay(60)
            go.animateTo(1f, tween(440, easing = FastOutSlowInEasing))
        }
        vm.tornAway()
    }
    Box(Modifier.clearAndSetSemantics {}.above(slot, 12.dp) { home[0] = it.x; home[1] = it.y }) {
        Slip(
            s.serial, "Found", Readout.age((s.foundAt ?: s.created) - s.created).calm(), LowerHalf,
            Modifier.graphicsLayer { alpha = rise.value; translationY = (1f - rise.value) * 26.dp.toPx() },
            upper = Modifier.graphicsLayer {
                val t = go.value
                val to = log()
                if (!to.isEmpty) {
                    translationX = (to.center.x - home[0] - size.width / 2) * t
                    translationY = (to.center.y - home[1] - size.height / 2) * t
                }
                rotationZ = -3f * rip.value * (1f - t)
                scaleX = 1f - .82f * t; scaleY = scaleX
                alpha = ((1f - t) * 4f).coerceIn(0f, 1f) // there until it is nearly in
            },
            lower = Modifier.graphicsLayer {
                translationY = 7.dp.toPx() * rip.value + 90.dp.toPx() * go.value
                rotationZ = 4f * rip.value + 9f * go.value
                alpha = 1f - go.value
            },
        )
    }
}
