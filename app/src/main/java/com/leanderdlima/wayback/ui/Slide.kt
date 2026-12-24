package com.leanderdlima.wayback.ui

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.dial.LocalBackdrop
import com.leanderdlima.wayback.dial.Melt
import com.leanderdlima.wayback.dial.molten
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/*
 * One slide of glass, from parking to the log. It comes out of the glass at the bottom when you park and melts back into
 * it. When you find the car it comes up once more, a drop of the car's light is caught in it, and it goes into the box
 * with the others. The log is that box.
 */

private val WIDE = 272.dp
private val TALL = 92.dp
/** The frosted end, where you would write on it. As wide on the slides in the log. */
val FROSTED = 72.dp
/** How far it floats above the glass it came from. */
private val GAP = 14.dp
/** Room around it: the neck spreads to the sides, and it swings a little too high before it settles. */
private val SIDE = 56.dp
private val HEAD = 36.dp
private val FOOT = 26.dp
private val DROP = 23.dp
/** Where on the slide the drop sits. */
private val DROP_AT = 236.dp

private fun soft(from: Float, to: Float, x: Float): Float { val t = ((x - from) / (to - from)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }
private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/** The glass at [p]: 0 is still inside the pane, 1 is afloat, and a little over 1 is the swing before it settles. */
private fun DrawScope.shape(m: Melt, p: Float, spread: Float, pane: Rect) {
    val q = p.coerceIn(0f, 1f)
    val top = (HEAD + TALL + GAP).toPx()
    val w = mix(92f, WIDE.value, soft(.25f, 1f, q)).dp.toPx() * (1f + (p - q) * .25f)
    val h = mix(46f, TALL.value, soft(.1f, .9f, q)).dp.toPx()
    val y = mix(top + 58.dp.toPx(), top - (GAP + TALL / 2).toPx(), p)
    m.card = Rect(size.width / 2 - w / 2, y - h / 2, size.width / 2 + w / 2, y + h / 2)
    m.dock = Rect(size.width / 2 - pane.width / 2, top, size.width / 2 + pane.width / 2, top + maxOf(pane.height, 68.dp.toPx()))
    m.dockRound = 34.dp.toPx()
    m.round = mix(23f, 13f, soft(.4f, 1f, q)).dp.toPx()
    m.cling = 54.dp.toPx() * soft(0f, .18f, q) * (1f - soft(.72f, 1f, q))
    m.label = FROSTED.toPx() * soft(.88f, 1f, q)
    m.drop = Offset(m.card.left + DROP_AT.toPx(), m.card.center.y)
    m.spread = DROP.toPx() * spread
    m.dye = Ink.accent
}

/** Without the shader it is one piece of smoked glass that comes up from behind the pane. */
private fun DrawScope.plain(m: Melt) = clipRect(bottom = m.dock.top) {
    val sheet = Path().apply { addRoundRect(RoundRect(m.card, CornerRadius(m.round))) }
    drawPath(sheet, Color(0xFF161618))
    clipPath(sheet) { frost(m.card.topLeft, Size(m.label, m.card.height)) }
    drawPath(sheet, Brush.verticalGradient(listOf(Color.White.copy(alpha = .34f), Color.White.copy(alpha = .09f)), m.card.top, m.card.bottom), style = Stroke(1.dp.toPx()))
    drop(m.drop, m.spread, m.dye)
}

/** The rough end of a slide, and the line where it stops. */
private fun DrawScope.frost(at: Offset, size: Size) {
    if (size.width < 1f) return
    drawRect(Color.White.copy(alpha = .11f), at, size)
    drawRect(Color.White.copy(alpha = .14f), Offset(at.x + size.width - 1.dp.toPx(), at.y), Size(1.dp.toPx(), size.height))
}

/** A drop of the car's light, pressed flat between two pieces of glass. */
fun DrawScope.drop(at: Offset, r: Float, ink: Color) {
    if (r < .5f) return
    drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = .38f), Color.Transparent), at, r * 2.1f), r * 2.1f, at)
    val edge = Path()
    for (i in 0 until 48) {
        val a = (2 * PI * i / 48).toFloat()
        val k = r * (1f + .035f * sin(2 * a + .6f) + .022f * sin(3 * a + 1.3f) + .010f * sin(5 * a + 4f))
        if (i == 0) edge.moveTo(at.x + k * cos(a), at.y + k * sin(a)) else edge.lineTo(at.x + k * cos(a), at.y + k * sin(a))
    }
    edge.close()
    drawPath(edge, Brush.radialGradient(0f to lerp(ink, Color.White, .10f), .72f to ink, 1f to lerp(ink, Color.Black, .32f), center = at, radius = r * 1.06f))
    drawCircle(Color.White.copy(alpha = .55f), r * .11f, at + Offset(-r * .34f, -r * .58f))
}

/** A slide lying in the log. [mine] is the one whose car is still out there. */
fun Modifier.slide(mine: Boolean) = drawBehind {
    val r = CornerRadius(13.dp.toPx()); val line = 1.dp.toPx()
    val sheet = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), r)) }
    // Solid, because others stand behind it.
    drawPath(sheet, Brush.verticalGradient(listOf(Color(0xFF242427), Color(0xFF151517))))
    if (mine) drawPath(sheet, Brush.horizontalGradient(listOf(Ink.accent.copy(alpha = .10f), Ink.accent.copy(alpha = .34f))))
    clipPath(sheet) { frost(Offset.Zero, Size(FROSTED.toPx(), size.height)) }
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .38f), Color.White.copy(alpha = .07f))), Offset(line / 2, line / 2), Size(size.width - line, size.height - line), r, style = Stroke(line))
}

/** A thin line across a card, bright in the middle, like light on an edge of glass. */
@Composable
fun Seam(modifier: Modifier = Modifier.padding(vertical = 10.dp)) = Canvas(modifier.fillMaxWidth().height(1.dp)) {
    drawRect(Brush.horizontalGradient(listOf(Color.White.copy(alpha = .05f), Color.White.copy(alpha = .20f), Color.White.copy(alpha = .05f))))
}

/** Blurs along the way something is moving. Standing still it is sharp. */
private fun GraphicsLayerScope.smear(x: Float, y: Float) {
    val most = 14.dp.toPx()
    val bx = abs(x).coerceAtMost(most); val by = abs(y).coerceAtMost(most)
    renderEffect = if (Build.VERSION.SDK_INT < 31 || maxOf(bx, by) < .8f) null else BlurEffect(bx, by, TileMode.Decal)
}

/** The slide over the glass it comes from. The writing comes into focus once the glass has set. */
@Composable
private fun Slide(s: Spot, line: String, rise: () -> Float, spread: () -> Float, slot: () -> Rect, layer: GraphicsLayerScope.() -> Unit = {}) {
    val day = stamp(s.created).substringBefore(',').split(' ')
    Box(Modifier.over(slot).graphicsLayer(layer).width(WIDE + SIDE * 2).height(HEAD + TALL + GAP + FOOT)) {
        Box(Modifier.fillMaxSize().molten({ shape(it, rise(), spread(), slot()) }) { plain(it) })
        Row(Modifier.offset(SIDE, HEAD).size(WIDE, TALL).graphicsLayer {
            val p = rise(); val clear = soft(.84f, 1f, p)
            alpha = clear; translationY = (1f - p) * (58.dp + GAP + TALL / 2).toPx()
            val blur = (1f - clear) * 9.dp.toPx()
            renderEffect = if (Build.VERSION.SDK_INT < 31 || blur < .8f) null else BlurEffect(blur, blur, TileMode.Decal)
        }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(FROSTED).fillMaxHeight(), Arrangement.Center, Alignment.CenterHorizontally) {
                BasicText(day.first(), style = pixel(26), maxLines = 1, softWrap = false)
                BasicText(day.last().uppercase(), style = pixel(12, Ink.soft), maxLines = 1, softWrap = false)
            }
            Column(Modifier.width(DROP_AT - FROSTED - DROP).padding(start = 14.dp, end = 6.dp)) {
                BasicText(s.serial, style = pixel(if (s.serial.length > 7) 14 else 22), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Say(line, size = 13, weight = 500, color = Ink.soft, lines = 1)
            }
        }
    }
}

/** Right above the glass at the bottom. Lying on its side the phone may have no room there. Then there is no slide. */
private fun Modifier.over(slot: () -> Rect) = layout { m, room ->
    val p = m.measure(room.copy(minWidth = 0, minHeight = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
    layout(room.maxWidth, room.maxHeight) {
        val at = slot()
        if (roomy(at, (TALL + GAP).toPx())) p.place((at.center.x - p.width / 2f).toInt(), (at.top - (HEAD + TALL + GAP).toPx()).toInt())
    }
}
private fun roomy(at: Rect, need: Float) = !at.isEmpty && at.top >= need

// ---- parking ----

/**
 * You parked. A slide comes out of the glass at the bottom, stays long enough to read, and melts back into it, where the
 * same number is then the head of the card. Only to look at: it takes no touches, and the same is said elsewhere.
 * [onShow] says when it is out.
 */
@Composable
fun Poured(vm: WaybackModel, onShow: (Boolean) -> Unit, slot: () -> Rect) {
    val still = LocalStill.current
    val view = LocalView.current
    val id = vm.capture?.spotId
    var seen by remember { mutableStateOf(id) } // turning the phone does not pour it again
    var shown by remember { mutableStateOf<Spot?>(null) }
    val rise = remember { Animatable(0f) }
    LaunchedEffect(id) {
        if (id != null && id != seen) {
            seen = id
            // Taking the position again is not a new slide.
            val spot = vm.spot(id)?.takeIf { System.currentTimeMillis() - it.created < 10_000 }
            if (spot != null) {
                rise.snapTo(0f); shown = spot; onShow(true)
                if (still) { rise.snapTo(1f); delay(2_000); rise.snapTo(0f) }
                else {
                    delay(300) // the glass is still growing
                    Touch.swell(view)
                    val free = launch { snapshotFlow { rise.value }.first { it > .88f }; Touch.loose(view) }
                    rise.animateTo(1f, spring(.60f, 34f))
                    free.cancel()
                    delay(1_300)
                    rise.animateTo(0f, tween(680, easing = FastOutSlowInEasing))
                }
            }
        } else if (id == null) {
            seen = null
            if (rise.value > 0f && !still) rise.animateTo(0f, tween(360, easing = FastOutSlowInEasing)) else rise.snapTo(0f)
        }
        shown = null
        onShow(false)
    }
    val s = shown ?: return
    val now = vm.spot(s.id) ?: s
    Box(Modifier.clearAndSetSemantics {}) { Slide(now, "Parked ${vm.clock(s.created)}", { rise.value }, { 0f }, slot) }
}

// ---- finding ----

private const val ROW = 6
private val STEP = 19.dp
private val EDGE = 50.dp
/** The middle of the row, above the glass. */
private val SHELF = 44.dp

/**
 * You found it. The slide comes up, a drop of the car's light falls from the dial and is caught in it, and then it turns
 * on its edge and goes in with the ones before. Only to look at, like the rest.
 */
@Composable
fun Kept(vm: WaybackModel, slot: () -> Rect) {
    val s = vm.kept ?: return
    val still = LocalStill.current
    val view = LocalView.current
    val dial = LocalBackdrop.current?.at
    val rise = remember(s) { Animatable(0f) }
    val fall = remember(s) { Animatable(0f) }
    val spread = remember(s) { Animatable(0f) }
    val turn = remember(s) { Animatable(0f) }
    val row = remember(s) { Animatable(0f) }
    val knock = remember(s) { Animatable(0f) }
    val before = remember(s) { vm.spots.count { it.foundAt != null && it.id != s.id }.coerceAtMost(ROW) }
    LaunchedEffect(s) {
        if (still) { rise.snapTo(1f); spread.snapTo(1f); delay(1_900) }
        else {
            Touch.swell(view)
            launch { rise.animateTo(1f, spring(.62f, 46f)) }
            delay(560)
            fall.animateTo(1f, tween(480, easing = LinearEasing))
            Touch.drop(view)
            launch { spread.animateTo(1f, spring(.48f, 130f)) }
            delay(1_050)
            launch { row.animateTo(1f, tween(440, easing = FastOutSlowInEasing)) }
            turn.animateTo(1f, tween(780, easing = FastOutSlowInEasing))
            Touch.clink(view)
            launch { knock.snapTo(1f); knock.animateTo(0f, spring(.30f, 520f)) }
            delay(520)
            row.animateTo(0f, tween(420, easing = FastOutLinearInEasing))
        }
        vm.putAway()
    }
    fun shelf(d: androidx.compose.ui.unit.Density, i: Int) = with(d) { Offset(slot().center.x + (i - before / 2f) * STEP.toPx(), slot().top - SHELF.toPx()) }
    // How the slide moves into the row: narrower until only its edge is left, over the others and down.
    fun path(d: androidx.compose.ui.unit.Density, t: Float) = with(d) {
        val from = Offset(slot().center.x, slot().top - (GAP + TALL / 2).toPx())
        val to = shelf(d, before)
        Offset(mix(from.x, to.x, t), mix(from.y, to.y, t) - sin(t * PI.toFloat()) * 46.dp.toPx())
    }
    Box(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        if (!still) Canvas(Modifier.fillMaxSize()) {
            val at = slot()
            if (roomy(at, (TALL + GAP).toPx())) clipRect(bottom = at.top) {
                val sink = Offset(0f, (1f - row.value) * 74.dp.toPx())
                for (i in 0 until before) edge(shelf(this, i) + sink - Offset(knock.value * (3f - .35f * (before - i)).dp.toPx(), 0f), row.value)
                if (turn.value > .8f) edge(path(this, turn.value) + sink, soft(.82f, 1f, turn.value) * row.value)
            }
        }
        if (turn.value < 1f) Slide(s, "Stayed ${Readout.age((s.foundAt ?: s.created) - s.created).calm()}", { rise.value }, { spread.value }, slot) {
            val t = turn.value
            // Around the middle of the slide itself, not of the room it is drawn in.
            transformOrigin = TransformOrigin(.5f, (HEAD + TALL / 2) / (HEAD + TALL + GAP + FOOT))
            if (t > 0f) {
                val go = path(this, t) - path(this, 0f)
                translationX = go.x; translationY = go.y
                scaleX = mix(1f, .034f, t); scaleY = mix(1f, EDGE / TALL, t)
                alpha = 1f - soft(.85f, 1f, t)
                smear(turn.velocity * 3.dp.toPx(), 0f)
            }
        }
        if (!still && fall.value > 0f && fall.value < 1f) Canvas(Modifier.fillMaxSize()) {
            val at = slot()
            if (roomy(at, (TALL + GAP).toPx())) {
                val f = fall.value
                val to = Offset(at.center.x + (DROP_AT - WIDE / 2).toPx(), at.top - (GAP + TALL / 2).toPx())
                val from = dial?.centre?.takeIf { dial.radius > 0f } ?: Offset(at.center.x, to.y - 220.dp.toPx())
                val here = Offset(mix(from.x, to.x, f), mix(from.y, to.y, f * f))
                bead(here, 8.dp.toPx() * soft(0f, .22f, f), 1f + .7f * f)
            }
        }
    }
}

/** The drop in the air. The faster it falls the longer it gets. */
private fun DrawScope.bead(at: Offset, r: Float, long: Float) {
    if (r < .5f) return
    drawCircle(Brush.radialGradient(listOf(Ink.accent.copy(alpha = .5f), Color.Transparent), at, r * 3.2f), r * 3.2f, at)
    val w = r / kotlin.math.sqrt(long); val h = r * long
    drawOval(Brush.radialGradient(0f to lerp(Ink.accent, Color.White, .55f), .45f to Ink.accent, 1f to lerp(Ink.accent, Color.Black, .35f), center = at - Offset(w * .3f, h * .25f), radius = h * 1.2f), at - Offset(w, h), Size(w * 2, h * 2))
}

/** A slide seen from its edge, with the drop inside as a thin red line. */
private fun DrawScope.edge(at: Offset, there: Float) {
    if (there <= .01f) return
    val w = 9.dp.toPx(); val h = EDGE.toPx(); val r = CornerRadius(2.5.dp.toPx()); val from = at - Offset(w / 2, h / 2)
    drawCircle(Brush.radialGradient(listOf(Ink.accent.copy(alpha = .38f * there), Color.Transparent), at, 20.dp.toPx()), 20.dp.toPx(), at)
    drawRoundRect(Color(0xFF101012).copy(alpha = .85f * there), from, Size(w, h), r)
    drawRoundRect(Brush.horizontalGradient(0f to Color.White.copy(alpha = .36f * there), .2f to Color.White.copy(alpha = .08f * there), .8f to Color.White.copy(alpha = .04f * there), 1f to Color.White.copy(alpha = .20f * there), startX = from.x, endX = from.x + w), from, Size(w, h), r)
    val dw = 2.6.dp.toPx(); val dh = 8.5.dp.toPx()
    drawOval(Ink.accent.copy(alpha = there), at - Offset(dw, dh), Size(dw * 2, dh * 2))
    drawOval(lerp(Ink.accent, Color.White, .75f).copy(alpha = .9f * there), at - Offset(1.4.dp.toPx(), 5.5.dp.toPx()), Size(1.3.dp.toPx(), 4.dp.toPx()))
}
