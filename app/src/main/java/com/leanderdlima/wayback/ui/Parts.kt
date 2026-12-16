package com.leanderdlima.wayback.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---- touch you can feel ----

/** Uses the phone's own touch feedback, so no vibration permission, and the system setting is respected. */
object Touch {
    fun down(v: View) { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
    fun up(v: View) { if (Build.VERSION.SDK_INT >= 27) v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY_RELEASE) }
    fun detent(v: View) { v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    fun confirm(v: View) {
        v.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
    }
}

/** True when the user asked for no movement, here or in Android's own settings. */
val LocalStill = androidx.compose.runtime.staticCompositionLocalOf { false }

// ---- text ----

@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: Color = pal.muted, maxLines: Int = 1) =
    BasicText(text, modifier, mono(12, color), maxLines = maxLines, overflow = TextOverflow.Ellipsis)

@Composable
fun Body(text: String, modifier: Modifier = Modifier, color: Color = pal.ink, size: Int = 15, weight: Int = 400) =
    BasicText(text, modifier, sans(size, weight, color))

/** "GPS / ACTIVE" */
@Composable
fun Reading(name: String, value: String, modifier: Modifier = Modifier, alarm: Boolean = false) =
    Row(modifier.semantics(mergeDescendants = true) {}) {
        Label("$name / ")
        Label(value, color = if (alarm) pal.signal else pal.ink)
    }

/** Inverse tag with a module number. */
@Composable
fun Tag(text: String, modifier: Modifier = Modifier, fill: Color = pal.plate, on: Color = pal.onPlate) =
    BasicText(text, modifier.background(fill).padding(horizontal = 5.dp, vertical = 1.dp), mono(12, on, 600), maxLines = 1)

/** "> ..." types itself out once, quickly, when the line changes. */
@Composable
fun Console(text: String, modifier: Modifier = Modifier, color: Color = pal.muted) {
    val still = LocalStill.current
    var shown by remember { mutableIntStateOf(if (still) 999 else 0) }
    LaunchedEffect(text) {
        if (still) return@LaunchedEffect
        shown = 0
        while (shown < text.length) { delay(14); shown++ }
    }
    BasicText(
        "> " + text.take(shown),
        modifier.heightIn(min = 16.dp).clearAndSetSemantics { contentDescription = text },
        mono(12, color), maxLines = 3,
    )
}

// ---- lines ----

@Composable
fun Rule(modifier: Modifier = Modifier, dotted: Boolean = false, color: Color = pal.line) =
    Box(modifier.fillMaxWidth().height(1.dp).drawBehind {
        drawLine(
            color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx(),
            pathEffect = if (dotted) PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 3.dp.toPx())) else null,
        )
    })

fun Modifier.frame(color: Color, width: Dp = 1.dp) = border(width, color)

/** Section head: tag, title, and a small reading on the right. */
@Composable
fun SectionHead(code: String, title: String, modifier: Modifier = Modifier, trailing: String? = null) =
    Row(modifier.fillMaxWidth().padding(top = 26.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Tag(code)
        Spacer(Modifier.width(8.dp))
        Label(title, Modifier.weight(1f).semantics { heading() }, color = pal.ink)
        if (trailing != null) Label(trailing)
    }

// ---- keys ----

private val TRAVEL = 4.dp

/**
 * A key with real travel: the cap sits above its own edge and drops when pressed.
 * [loud] is the off-white cap. There is one per screen.
 */
@Composable
fun Key(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loud: Boolean = false,
    height: Dp = 52.dp,
    code: String? = null,
    enabled: Boolean = true,
) {
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val drop by animateDpAsState(if (pressed) TRAVEL else 0.dp, tween(if (pressed) 35 else 90, easing = LinearEasing), label = "key")
    LaunchedEffect(source) {
        source.interactions.collect {
            when (it) {
                is androidx.compose.foundation.interaction.PressInteraction.Press -> Touch.down(view)
                is androidx.compose.foundation.interaction.PressInteraction.Release -> Touch.up(view)
            }
        }
    }
    val cap = if (loud) pal.plate else pal.surface
    val edge = if (loud) pal.plateEdge else pal.line
    val ink = if (loud) pal.onPlate else pal.ink
    Box(
        modifier
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .height(height + TRAVEL)
            .drawBehind { drawRect(edge, Offset(0f, TRAVEL.toPx()), Size(size.width, size.height - TRAVEL.toPx())) }
    ) {
        Row(
            Modifier
                .offset { androidx.compose.ui.unit.IntOffset(0, drop.roundToPx()) }
                .fillMaxWidth().height(height)
                .background(cap)
                .then(if (loud) Modifier else Modifier.frame(pal.line))
                .padding(horizontal = if (loud) 18.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (code == null) Arrangement.Center else Arrangement.SpaceBetween,
        ) {
            BasicText(
                label, style = if (loud) sans(22, 600, ink) else mono(12, if (enabled) ink else pal.muted, 600),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (code != null) BasicText(code, style = mono(12, ink, 600), maxLines = 1)
        }
    }
}

/** For things that cannot be undone. Holding fills the key with red, letting go cancels. */
@Composable
fun HoldKey(label: String, onHeld: () -> Unit, modifier: Modifier = Modifier, holding: String = "KEEP HOLDING", height: Dp = 48.dp, quiet: Boolean = false) {
    val rest = if (quiet) pal.ink else pal.signal
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val fill = remember { Animatable(0f) }
    val held by rememberUpdatedState(onHeld)
    var hint by remember { mutableStateOf(false) }
    LaunchedEffect(hint) { if (hint) { delay(1500); hint = false } }
    Box(
        modifier
            .height(height).frame(if (quiet) pal.line else pal.signal)
            .drawBehindFill(pal.signal) { fill.value }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    Touch.down(view)
                    hint = true
                    val run = scope.launch {
                        fill.animateTo(1f, tween(900, easing = LinearEasing))
                        Touch.confirm(view)
                        held()
                        fill.snapTo(0f)
                    }
                    waitForUpOrCancellation()
                    if (run.isActive) {
                        run.cancel()
                        scope.launch { fill.animateTo(0f, tween(120)) }
                    }
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = "$label. Touch and hold to confirm."
                onClick("Show how") { hint = true; true }
                onLongClick(label) { held(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        val text = if (hint) holding else label
        BasicText(text, Modifier.clearAndSetSemantics {}, mono(12, rest, 600), maxLines = 1)
        // The same words again in the fill's own ink, revealed by the fill.
        BasicText(
            text,
            Modifier.clearAndSetSemantics {}.fillMaxWidth().drawWithContent {
                clipRect(right = size.width * fill.value) { this@drawWithContent.drawContent() }
            },
            mono(12, pal.onSignal, 600).merge(TextStyle(textAlign = TextAlign.Center)), maxLines = 1,
        )
    }
}

private fun Modifier.drawBehindFill(color: Color, amount: () -> Float) =
    drawBehind { drawRect(color, size = Size(size.width * amount(), size.height)) }

/** A row of positions on one switch. */
@Composable
fun Selector(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val view = LocalView.current
    Row(modifier.fillMaxWidth().frame(pal.line)) {
        options.forEachIndexed { i, text ->
            val on = i == selected
            Box(
                Modifier.weight(1f).height(44.dp)
                    .background(if (on) pal.plate else Color.Transparent)
                    .clickable(remember { MutableInteractionSource() }, null, role = Role.RadioButton) { Touch.detent(view); onSelect(i) }
                    .semantics { if (on) contentDescription = "$text, selected" },
                contentAlignment = Alignment.Center,
            ) { BasicText(text, style = mono(12, if (on) pal.onPlate else pal.ink, 600), maxLines = 1) }
        }
    }
}

// ---- screen furniture ----

/** Back arrow, module number, title. */
@Composable
fun TopBar(code: String, title: String, onBack: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    val view = LocalView.current
    Column {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(44.dp).height(48.dp)
                    .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { Touch.down(view); onBack() }
                    .semantics { contentDescription = "Back" },
                contentAlignment = Alignment.CenterStart,
            ) { GlyphIcon(Glyphs.left, pal.ink) }
            Tag(code)
            Spacer(Modifier.width(8.dp))
            Label(title, Modifier.weight(1f).semantics { heading() }, color = pal.ink)
            trailing()
        }
        Rule()
    }
}

/**
 * The name. WAY is the modern half, BACK is the old terminal, and the bay after it is empty or taken,
 * exactly like yours.
 */
@Composable
fun Wordmark(parked: Boolean, modifier: Modifier = Modifier) {
    val cell = with(androidx.compose.ui.platform.LocalDensity.current) { cellPx(density).toDp() }
    val type = cellType(1, pal.ink)
    val ink = pal.ink
    val signal = pal.signal
    Row(modifier.clearAndSetSemantics { contentDescription = "WAYBACK"; heading() }, verticalAlignment = Alignment.Bottom) {
        BasicText("WAY", Modifier.alignByBaseline(), sans(22, 600, pal.ink).copy(fontSize = type.fontSize, lineHeight = type.lineHeight), softWrap = false)
        Spacer(Modifier.width(cell * .6f))
        BasicText("BACK", Modifier.alignByBaseline(), type, softWrap = false)
        androidx.compose.foundation.Canvas(Modifier.padding(start = cell).width(cell * 6).height(cell * 8).alignBy { it.measuredHeight }) {
            val u = cell.toPx()
            val c = if (parked) signal else ink
            drawRect(c, Offset.Zero, Size(u * 6, u))
            drawRect(c, Offset.Zero, Size(u, u * 8))
            drawRect(c, Offset(u * 5, 0f), Size(u, u * 8))
            if (parked) drawRect(c, Offset(u * 2, u * 2.5f), Size(u * 2, u * 4.5f))
        }
    }
}
