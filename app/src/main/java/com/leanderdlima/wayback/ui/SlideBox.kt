package com.leanderdlima.wayback.ui

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.data.Spot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * The log: a box of slides standing one behind the other, newest first. Run a finger over them and each one you pass
 * opens up, rocks, and rattles in your hand. The last one stays open. Near the top or bottom the box moves along.
 * With a screen reader, or in still mode, they simply lie under each other and scroll.
 */
@Composable
fun SlideBox(shown: List<Spot>, modifier: Modifier, onOpen: (Spot) -> Unit) {
    val view = LocalView.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val list = rememberLazyListState()
    val flat = LocalStill.current || remember { (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)?.isTouchExplorationEnabled == true }
    val big = density.fontScale.coerceIn(1f, 1.8f)
    val tall = 88.dp * big
    val pitch = if (flat) tall + 8.dp else 46.dp * big
    val give = if (flat) 0f else with(density) { (tall - pitch + 6.dp).toPx() }
    var picked by remember { mutableIntStateOf(0) }
    /** Which way the finger went over the last one, so that is the way it rocks. */
    var way by remember { mutableIntStateOf(0) }
    var finger by remember { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    val front = picked.coerceIn(0, maxOf(0, shown.lastIndex))

    fun pass(y: Float) {
        val seen = list.layoutInfo
        val now = picked.coerceIn(0, maxOf(0, seen.totalItemsCount - 1))
        val over = (seen.visibleItemsInfo.lastOrNull { y >= it.offset - seen.viewportStartOffset + if (it.index > now) give else 0f } ?: seen.visibleItemsInfo.firstOrNull())?.index ?: return
        if (over != now) { way = if (over > now) 1 else -1; picked = over; Touch.slide(view) }
    }
    // Holding on near an end keeps the box moving, faster the closer you are to it.
    LaunchedEffect(held) {
        while (held) {
            withFrameNanos { }
            val h = list.layoutInfo.viewportSize.height; val zone = with(density) { 84.dp.toPx() }
            val push = when { finger < zone -> finger / zone - 1f; finger > h - zone -> 1f - (h - finger) / zone; else -> 0f }.coerceIn(-1f, 1f)
            if (push != 0f && list.scrollBy(push * with(density) { 15.dp.toPx() }) != 0f) pass(finger)
        }
    }
    val flick = if (flat) Modifier else Modifier.pointerInput(shown) {
        awaitEachGesture {
            // Before the list sees it, so it is the slides that move and not the whole box. A tap goes through untouched.
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var going = false
            try {
                while (true) {
                    val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    val moved = c.position - down.position
                    if (!going && c.pressed && abs(moved.y) > viewConfiguration.touchSlop && abs(moved.y) > abs(moved.x)) going = true
                    if (going) { c.consume(); finger = c.position.y; if (c.pressed) { held = true; pass(finger) } }
                    if (!c.pressed) break
                }
            } finally { held = false }
        }
    }
    LazyColumn(modifier.then(flick), list, PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = if (flat) 20.dp else tall - pitch + 34.dp)) {
        itemsIndexed(shown, key = { _, s -> s.id }) { i, s ->
            val aside by animateFloatAsState(if (i > front) 1f else 0f, if (flat) snap() else spring(.68f, 460f), label = "aside")
            val rock = remember { Animatable(0f) }
            LaunchedEffect(i == front, way) { if (i == front && way != 0 && !flat) { rock.snapTo(way.toFloat()); rock.animateTo(0f, spring(.20f, 520f)) } else rock.animateTo(0f, spring(.35f, 520f)) }
            InBox(s, i == front || flat, tall, 46.dp * big, Modifier.animateItem().standing(tall, pitch).graphicsLayer {
                translationY = aside * give
                transformOrigin = TransformOrigin(.5f, 1f); cameraDistance = 14f
                rotationX = rock.value * 9f; translationX = rock.value * 2.5.dp.toPx()
            }) { onOpen(s) }
        }
    }
}

/** Takes up only the strip of it that shows. The rest is behind the one in front. */
private fun Modifier.standing(tall: Dp, pitch: Dp) = layout { m, room ->
    val p = m.measure(room.copy(minHeight = tall.roundToPx(), maxHeight = tall.roundToPx()))
    layout(p.width, pitch.roundToPx()) { p.place(0, 0) }
}

@Composable
private fun InBox(s: Spot, open: Boolean, tall: Dp, strip: Dp, modifier: Modifier, onOpen: () -> Unit) = Box(modifier.fillMaxWidth().height(tall).press(depth = .985f, onClick = onOpen).slide(s.active)) {
    val sign = s.garage.headline()
    val rest = s.garage.rest()
    val title = s.name.trim().ifEmpty { rest }.ifEmpty { stamp(s.created).substringBefore(',') }
    Row(Modifier.fillMaxWidth().height(strip), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(FROSTED), Alignment.Center) {
            if (sign != null) BasicText(sign.second, style = pixel(if (sign.second.length > 3) 14 else 22), maxLines = 1, softWrap = false) else Glyph(Icon.PIN, Ink.faint, 20.dp)
        }
        Say(title, Modifier.weight(1f).padding(start = 14.dp, end = 8.dp), size = 16, weight = 600, lines = 1)
        Say(if (s.active) "Parked" else s.foundAt?.let { Readout.age(it - s.created).calm() }.orEmpty(), size = 13, weight = if (s.active) 600 else 400, color = if (s.active) Ink.accentText else Ink.soft, lines = 1)
        // Found: its drop is in the glass. Still out there: the glass is lit and empty.
        Box(Modifier.width(46.dp).height(strip), Alignment.Center) { if (s.foundAt != null) Canvas(Modifier.size(20.dp)) { drop(center, 8.5.dp.toPx(), Ink.accent) } }
    }
    val shown by animateFloatAsState(if (open) 1f else 0f, spring(1f, 500f), label = "open")
    Row(Modifier.padding(top = strip).fillMaxWidth().height(tall - strip).graphicsLayer { alpha = shown }) {
        Box(Modifier.width(FROSTED), Alignment.TopCenter) { if (sign != null) Say(sign.first, size = 12, color = Ink.faint, lines = 1) }
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(s.number, style = pixel(12, Ink.soft), maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
                Say(stamp(s.created), Modifier.padding(start = 9.dp), size = 13, color = Ink.soft, lines = 1)
            }
            val more = s.garage.notes.ifBlank { if (s.name.isNotBlank()) rest else "" }
            if (more.isNotBlank()) Say(more, size = 13, color = Ink.faint, lines = 1)
        }
    }
}

// ---- one slide ----

/** The frosted end, where you would write on it. */
private val FROSTED = 72.dp

/** The rough end of a slide, and the line where it stops. */
private fun DrawScope.frost(at: Offset, size: Size) {
    if (size.width < 1f) return
    drawRect(Color.White.copy(alpha = .11f), at, size)
    drawRect(Color.White.copy(alpha = .14f), Offset(at.x + size.width - 1.dp.toPx(), at.y), Size(1.dp.toPx(), size.height))
}

/** A drop of the car's light, pressed flat between two pieces of glass. */
private fun DrawScope.drop(at: Offset, r: Float, ink: Color) {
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
private fun Modifier.slide(mine: Boolean) = drawBehind {
    val r = CornerRadius(13.dp.toPx()); val line = 1.dp.toPx()
    val sheet = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), r)) }
    // Solid, because others stand behind it.
    drawPath(sheet, Brush.verticalGradient(listOf(Color(0xFF242427), Color(0xFF151517))))
    if (mine) drawPath(sheet, Brush.horizontalGradient(listOf(Ink.accent.copy(alpha = .10f), Ink.accent.copy(alpha = .34f))))
    clipPath(sheet) { frost(Offset.Zero, Size(FROSTED.toPx(), size.height)) }
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .38f), Color.White.copy(alpha = .07f))), Offset(line / 2, line / 2), Size(size.width - line, size.height - line), r, style = Stroke(line))
}
