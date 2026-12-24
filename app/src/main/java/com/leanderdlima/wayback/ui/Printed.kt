package com.leanderdlima.wayback.ui

import android.os.Build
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.dial.Motion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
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

// ---- the ticket ----

private val WIDE = 272.dp
private val ROUND = 22.dp
private val BITE = 7.dp
private const val RAGS = 64
/** How the paper gives way, step by step from left to right. Both halves have the same line, so they fit. */
private val ragged = FloatArray(RAGS + 1) { if (it == 0 || it == RAGS) 0f else { val r = sin(it * 12.9898f) * 43758.547f; (r - floor(r)) * 2 - 1 } }

/** One half: the whole of it, its cut edge, and the edge that tears. */
private class Half(val body: Path, val rim: Path, val rip: Path)

private fun half(size: Size, d: Density, upper: Boolean, foot: Dp): Half = with(d) {
    val w = size.width; val h = size.height; val r = ROUND.toPx(); val b = BITE.toPx(); val f = foot.toPx(); val rough = 1.4.dp.toPx()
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
    fun x(i: Int) = b + (w - 2 * b) * i / RAGS
    // The upper half reaches a pixel under the lower one, or a seam would show while they are still one piece.
    val under = if (upper) 1f else 0f
    Half(
        Path().apply { cut(); for (i in RAGS downTo 0) lineTo(x(i), y + ragged[i] * rough + under); close() },
        Path().apply { cut() },
        Path().apply { moveTo(x(0), y); for (i in 1..RAGS) lineTo(x(i), y + ragged[i] * rough) },
    )
}

/**
 * What the ticket is made of: the same dark glass as the card you can share, with the car's lamp on it. The light comes
 * from where the car is on the dial above. [torn] is how far the tear has come, from the left edge to the right.
 */
private fun Modifier.sheet(upper: Boolean, foot: Dp, motion: Motion, torn: () -> Float) = drawWithCache {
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
        val front = w * torn()
        if (!upper && front < w) clipRect(left = front, top = -line) { drawLine(Color.White.copy(alpha = .26f), Offset(BITE.toPx() * 1.8f, 0f), Offset(w - BITE.toPx() * 1.8f, 0f), line, pathEffect = dash) }
        // Freshly torn, the edge is lighter than the face.
        if (front > 0f) clipRect(top = -4 * line, right = front, bottom = size.height + 4 * line) { drawPath(half.rip, Color.White.copy(alpha = .55f), style = Stroke(1.2f * line)) }
    }
}

/** A small word over what it means, the way the rest of the app writes a reading. */
@Composable
private fun Reading(what: Pair<String, String>, modifier: Modifier, side: Alignment.Horizontal) = Column(modifier, horizontalAlignment = side) {
    Say(what.first, size = 12, color = Ink.faint, lines = 1)
    Say(what.second, size = 17, weight = 600, lines = 1)
}

/** The ticket itself, in the two halves it tears into. Whoever shows it decides where each half goes. */
@Composable
private fun Slip(
    name: String, left: Pair<String, String>, right: Pair<String, String>, foot: Dp, motion: Motion,
    modifier: Modifier = Modifier, upper: Modifier = Modifier, lower: Modifier = Modifier, torn: () -> Float = { 0f },
) = Column(modifier.width(WIDE)) {
    Row(upper.fillMaxWidth().sheet(true, 0.dp, motion, torn).padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        BasicText(name, Modifier.weight(1f).padding(end = 12.dp), style = pixel(if (name.length > 11) 19 else 28), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.size(9.dp).background(Ink.accent, CircleShape))
    }
    Row(lower.fillMaxWidth().sheet(false, foot, motion, torn).padding(start = 18.dp, end = 18.dp, top = 13.dp, bottom = 15.dp), Arrangement.spacedBy(12.dp)) {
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

/** A blur is cut off at the edge of what it is drawn on. This gives a half some air around it, without taking up more room. */
private fun Modifier.airy(air: Dp, layer: GraphicsLayerScope.() -> Unit) = layout { m, room ->
    val e = air.roundToPx()
    val p = m.measure(room.offset(2 * e, 2 * e))
    layout(p.width - 2 * e, p.height - 2 * e) { p.place(-e, -e) }
}.graphicsLayer(layer).padding(air)

// ---- parking ----

private const val LINES = 9

/**
 * You parked, so here is your ticket. It prints out of the top edge of the glass at the bottom, line by line, stays long
 * enough to read the number, and slides into the glass, where the same number is then the head of the card. Only to look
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
                    for (i in 1..LINES) { Touch.line(view); out.animateTo(i / LINES.toFloat(), tween(75, easing = LinearEasing)); delay(45) }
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
private const val RISEN = 340f
private const val RIP = 950f
private const val LOOSE = 1_450f
private const val OFF = 1_600f
private const val GONE = 2_350f

private fun part(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
private fun rise(t: Float) = LinearOutSlowInEasing.transform(part(t, 0f, RISEN))
/** The tear starts slowly, catches on the paper here and there, and runs away towards the end. */
private fun rip(t: Float): Float { val q = part(t, RIP, LOOSE); return (q.pow(1.35f) + .012f * sin(q * 18.85f)).coerceIn(0f, 1f) }
/** The halves swing apart behind the tear and not ahead of it. */
private fun apart(t: Float) = rip(t).let { it * it }

/**
 * You found it. The ticket comes up once more and tears along its line from left to right. The lower half drops away, and
 * the half with the number goes up into the menu, where the log is. [log] is where that button stands. Only to look at,
 * like the printing. One clock runs all of it, so every part can say how fast it is moving and blur by that much.
 */
@Composable
fun Torn(vm: WaybackModel, motion: Motion, log: () -> Rect, slot: () -> Rect) {
    val s = vm.torn ?: return
    val still = LocalStill.current
    val view = LocalView.current
    val clock = remember(s) { Animatable(0f) }
    val home = remember(s) { floatArrayOf(0f, 0f) }
    val seam = remember(s) { floatArrayOf(0f) }
    LaunchedEffect(s) {
        if (still) { clock.snapTo(RISEN); delay(1_800) }
        else {
            clock.animateTo(RIP, tween(RIP.toInt(), easing = LinearEasing))
            Touch.tear(view)
            clock.animateTo(GONE, tween((GONE - RIP).toInt(), easing = LinearEasing))
            Touch.tuck(view)
        }
        vm.tornAway()
    }
    val found = s.foundAt ?: s.created
    Box(Modifier.clearAndSetSemantics {}.above(slot, 14.dp) { home[0] = it.x; home[1] = it.y }) {
        Slip(
            s.serial, "Stayed" to Readout.age(found - s.created).calm(), "Found" to vm.clock(found), ROUND, motion,
            Modifier.graphicsLayer {
                val t = clock.value; val far = 34.dp.toPx()
                alpha = rise(t); translationY = (1f - rise(t)) * far
                smear(0f, (rise(t) - rise(t - 16f)) * far)
            },
            upper = Modifier.airy(AIR) {
                val t = clock.value
                val to = log()
                val x = to.center.x - home[0] - size.width / 2 + AIR.toPx(); val y = to.center.y - home[1] - size.height / 2 + AIR.toPx()
                // Not straight there: it swings out a little first, the way paper would.
                fun at(m: Float): Offset { val p = FastOutSlowInEasing.transform(part(m, OFF, GONE)); return if (to.isEmpty) Offset.Zero else Offset(x * p - sin(p * PI.toFloat()) * 30.dp.toPx(), y * p - 6.dp.toPx() * part(m, LOOSE, OFF) * (1f - p)) }
                val p = FastOutSlowInEasing.transform(part(t, OFF, GONE))
                val now = at(t); val was = at(t - 16f)
                translationX = now.x; translationY = now.y
                scaleX = 1f - .84f * p; scaleY = scaleX
                rotationZ = -5f * sin(p * PI.toFloat())
                alpha = ((1f - p) * 5f).coerceIn(0f, 1f) // there until it is nearly in
                smear(now.x - was.x, now.y - was.y)
            }.graphicsLayer { transformOrigin = TransformOrigin(1f, 1f); rotationZ = 1.6f * apart(clock.value) }.onSizeChanged { seam[0] = it.height.toFloat() },
            lower = Modifier.airy(AIR) {
                val t = clock.value
                fun drop(m: Float) = 5.dp.toPx() * part(m, LOOSE, OFF) + 170.dp.toPx() * part(m, LOOSE, GONE).let { it * it }
                val g = part(t, LOOSE, GONE)
                translationY = drop(t); translationX = -16.dp.toPx() * g
                rotationZ = -11f * g * g
                alpha = 1f - g.pow(1.6f)
                smear(0f, drop(t) - drop(t - 16f))
            }.graphicsLayer { transformOrigin = TransformOrigin(1f, 0f); rotationZ = -3.4f * apart(clock.value) },
            torn = { rip(clock.value) },
        )
        if (!still) Canvas(Modifier.matchParentSize()) { fibres(clock.value, seam[0]) }
    }
}

private val AIR = 18.dp

/** Bits of paper that come off where the tear passes, and fall. */
private fun DrawScope.fibres(t: Float, y: Float) {
    if (t < RIP) return
    for (i in 0 until 16) {
        val at = (i + .5f) / 16f
        val age = (t - (RIP + (LOOSE - RIP) * at.pow(1 / 1.35f))) / 460f
        if (age <= 0f || age >= 1f) continue
        val odd = ragged[1 + (i * 7) % (RAGS - 1)]; val other = ragged[1 + (i * 13 + 5) % (RAGS - 1)]
        val side = (1.1f + .7f * other).dp.toPx()
        val x = size.width * at + odd * 22.dp.toPx() * age
        val fall = y + (-16f - 10f * other).dp.toPx() * age + 58.dp.toPx() * age * age
        rotate(odd * 260f * age, Offset(x, fall)) { drawRect(Color.White.copy(alpha = .7f * (1f - age)), Offset(x - side, fall - side / 2), Size(side * 2, side)) }
    }
}
