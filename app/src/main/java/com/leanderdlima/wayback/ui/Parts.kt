package com.leanderdlima.wayback.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.SizeTransform
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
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
import com.leanderdlima.wayback.core.PlusCode
import com.leanderdlima.wayback.data.Garage
import com.leanderdlima.wayback.dial.Glass
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Uses the phone's own touch feedback, so no vibration permission, and the system setting is respected. */
object Touch {
    var feel = com.leanderdlima.wayback.data.Feel.FULL
    private fun say(v: View, full: Int, light: Int) { when (feel) { com.leanderdlima.wayback.data.Feel.OFF -> Unit; com.leanderdlima.wayback.data.Feel.LIGHT -> v.performHapticFeedback(light); else -> v.performHapticFeedback(full) } }
    private val faint = if (Build.VERSION.SDK_INT >= 27) HapticFeedbackConstants.TEXT_HANDLE_MOVE else HapticFeedbackConstants.CLOCK_TICK
    fun down(v: View) = say(v, HapticFeedbackConstants.VIRTUAL_KEY, faint)
    fun detent(v: View) = say(v, HapticFeedbackConstants.CLOCK_TICK, faint)
    fun confirm(v: View) = say(v, if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.CLOCK_TICK)
    /** Uneven on purpose: something is not as good as it should be. */
    fun unsure(v: View) = say(v, if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS, if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.CLOCK_TICK)
}

// ---- text ----

@Composable
fun Say(text: String, modifier: Modifier = Modifier, size: Int = 15, weight: Int = 450, color: Color = Ink.white, lines: Int = Int.MAX_VALUE, align: TextAlign = TextAlign.Start) =
    BasicText(text, modifier, sans(size, if (weight == 450) 400 else weight, color).merge(TextStyle(textAlign = align)), maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) = Say(text, modifier.padding(horizontal = 4.dp), size = 13, color = Ink.faint)

/** Each figure rolls to its next value on its own, in the direction the number is going. */
@Composable
fun Rolling(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val still = LocalStill.current
    Row(modifier.clearAndSetSemantics { contentDescription = text }) {
        text.forEachIndexed { i, ch ->
            // Counted from the right, so 100 to 99 rolls units into units.
            androidx.compose.runtime.key(text.length - i) {
                AnimatedContent(
                    ch, transitionSpec = {
                        if (still) (fadeIn(snap()) togetherWith fadeOut(snap()))
                        else {
                            val up = if (targetState > initialState) 1 else -1
                            (slideInVertically(spring(.82f, 420f)) { it * up / 5 } + fadeIn(tween(130))) togetherWith (slideOutVertically(spring(.82f, 420f)) { -it * up / 5 } + fadeOut(tween(70))) using SizeTransform(clip = false)
                        }
                    }, label = "digit",
                ) { BasicText(it.toString(), style = style, softWrap = false) }
            }
        }
    }
}

/** WAY is clean, BACK is old terminal. The dot after it is the car: lit when one is parked. */
@Composable
fun Wordmark(parked: Boolean, modifier: Modifier = Modifier) = Row(modifier.clearAndSetSemantics { contentDescription = "WAYBACK"; heading() }, verticalAlignment = Alignment.CenterVertically) {
    BasicText("WAY", Modifier.alignByBaseline(), sans(21, 700), softWrap = false)
    Spacer(Modifier.width(1.dp))
    BasicText("BACK", Modifier.alignByBaseline(), pixel(21), softWrap = false)
    val lit by animateFloatAsState(if (parked) 1f else 0f, spring(.6f, 300f), label = "lit")
    Box(Modifier.padding(start = 7.dp).size(7.dp).graphicsLayer { scaleX = .6f + .4f * lit; scaleY = scaleX; alpha = .35f + .65f * lit }.background(if (parked) Ink.accent else Ink.white, CircleShape))
}

// ---- touch ----

/** Everything you can press gives a little, and springs back. */
fun Modifier.press(enabled: Boolean = true, label: String? = null, depth: Float = .955f, onClick: () -> Unit) = composed {
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) depth else 1f, if (LocalStill.current) snap() else spring(.55f, if (down) 1400f else 420f), label = "press")
    LaunchedEffect(source) { source.interactions.collect { if (it is PressInteraction.Press) Touch.down(view) } }
    graphicsLayer { scaleX = s; scaleY = s; alpha = if (down) .86f else 1f }.clickable(source, null, enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onClick)
}

enum class Tone { WHITE, ACCENT, GLASS }

@Composable
fun Pill(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, tone: Tone = Tone.GLASS, height: Dp = 52.dp, enabled: Boolean = true, icon: Icon? = null) {
    val fill = when (tone) { Tone.WHITE -> Ink.white; Tone.ACCENT -> Ink.accent; Tone.GLASS -> Ink.fill }
    val ink = when (tone) { Tone.WHITE -> Color.Black; Tone.ACCENT -> Ink.onAccent; Tone.GLASS -> Ink.white }
    Row(
        modifier.graphicsLayer { if (!enabled) alpha = .4f }.press(enabled, onClick = onClick).heightIn(min = height).clip(CircleShape).background(fill).padding(horizontal = 12.dp, vertical = 8.dp),
        Arrangement.Center, Alignment.CenterVertically,
    ) {
        if (icon != null) { Glyph(icon, ink, 20.dp); Spacer(Modifier.width(8.dp)) }
        BasicText(label, style = sans(if (height >= 60.dp) 19 else 16, 600, ink).merge(TextStyle(textAlign = TextAlign.Center)), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Round(icon: Icon, name: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 46.dp, lit: Boolean = false) =
    Glass(modifier.size(size).press(depth = .88f, onClick = onClick).semantics { contentDescription = name }, corner = size / 2) { if (lit) Box(Modifier.matchParentSize().background(Ink.white, CircleShape)); Glyph(icon, if (lit) Color.Black else Ink.white, 22.dp, modifier = Modifier.align(Alignment.Center)) }

/** For things that should not happen by accident. Holding fills it, letting go cancels. */
@Composable
fun HoldPill(label: String, onHeld: () -> Unit, modifier: Modifier = Modifier, holding: String = "Keep holding", height: Dp = 52.dp, danger: Boolean = false, tone: Tone = Tone.GLASS, ms: Int = 850) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val fill = remember { Animatable(0f) }
    val held by rememberUpdatedState(onHeld)
    var hint by remember { mutableStateOf(false) }
    LaunchedEffect(hint) { if (hint) { delay(1500); hint = false } }
    val ground = when (tone) { Tone.WHITE -> Ink.white; Tone.ACCENT -> Ink.accent; Tone.GLASS -> Ink.fill }
    val pour = if (danger) Ink.danger else if (tone == Tone.ACCENT) Ink.white else Ink.accent
    val ink = if (danger) Ink.alarm else when (tone) { Tone.WHITE -> Color.Black; Tone.ACCENT -> Ink.onAccent; Tone.GLASS -> Ink.white }
    // What is written on the part that has filled up.
    val over = if (danger) Ink.white else if (tone == Tone.ACCENT) Color.Black else Ink.onAccent
    Box(
        modifier.heightIn(min = height).graphicsLayer { scaleX = 1f - .03f * fill.value; scaleY = scaleX }.clip(CircleShape).background(ground)
            .drawBehind { drawRect(pour, size = Size(size.width * fill.value, size.height)) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    Touch.down(view)
                    hint = true
                    val run = scope.launch {
                        fill.animateTo(1f, tween(ms, easing = LinearEasing))
                        Touch.confirm(view)
                        held()
                        fill.snapTo(0f)
                    }
                    waitForUpOrCancellation()
                    if (run.isActive) { run.cancel(); scope.launch { fill.animateTo(0f, spring(1f, 500f)) } }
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
        AnimatedContent(if (hint) holding else label, transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(90)) }, label = "hold") {
            // Written twice, each half cut where the fill ends, so the words stay readable as it passes under them.
            val style = sans(if (height >= 60.dp) 19 else 16, 600).merge(TextStyle(textAlign = TextAlign.Center))
            Box(Modifier.clearAndSetSemantics {}.fillMaxWidth()) {
                for (top in listOf(false, true)) BasicText(it, Modifier.fillMaxWidth().drawWithContent {
                    val x = size.width * fill.value
                    if (top) { if (x > 0f) clipRect(right = x) { this@drawWithContent.drawContent() } } else clipRect(left = x) { this@drawWithContent.drawContent() }
                }.padding(horizontal = 8.dp), style.copy(color = if (top) over else ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** One switch, several positions, and a thumb that slides between them. */
@Composable
fun Segments(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, small: Boolean = false) {
    val view = LocalView.current
    val at by animateFloatAsState(selected.toFloat(), if (LocalStill.current) snap() else spring(.78f, 480f), label = "thumb")
    Box(modifier.fillMaxWidth().height(if (small) 38.dp else 44.dp).clip(CircleShape).background(Ink.fill).drawBehind {
        val w = size.width / options.size; val m = 3.dp.toPx()
        if (selected >= 0) drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(w * at + m, m), Size(w - 2 * m, size.height - 2 * m), androidx.compose.ui.geometry.CornerRadius(size.height))
    }) {
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, text ->
                val on = i == selected
                Box(
                    Modifier.weight(1f).fillMaxSize().clickable(remember { MutableInteractionSource() }, null, role = Role.RadioButton) { Touch.detent(view); onSelect(i) }
                        .semantics { contentDescription = if (on) "$text, selected" else text },
                    contentAlignment = Alignment.Center,
                ) { BasicText(text, style = sans(if (small) 12 else 14, 600, if (on) Color.Black else Ink.soft), maxLines = 1) }
            }
        }
    }
}

// ---- lists inside sheets ----

@Composable
fun Group(title: String? = null, note: String? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
    if (title != null) Say(title, Modifier.padding(start = 4.dp, bottom = 8.dp).semantics { heading() }, size = 15, weight = 600, color = Ink.soft)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Ink.fill), content = content)
    if (note != null) Hint(note, Modifier.padding(top = 8.dp))
}

@Composable
fun Split() = Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(1.dp).background(Ink.line))

@Composable
fun Fact(name: String, value: String, alarm: Boolean = false, last: Boolean = false, tone: Color = Ink.unsure) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 13.dp), Arrangement.SpaceBetween) {
        Say(name)
        Spacer(Modifier.width(16.dp))
        Say(value, Modifier.weight(1f, fill = false), color = if (alarm) tone else Ink.soft, align = TextAlign.End)
    }
    if (!last) Split()
}

@Composable
fun LinkRow(text: String, remark: String = "", last: Boolean = false, color: Color = Ink.white, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().press(depth = .985f, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Say(text, Modifier.weight(1f), weight = 500, color = color, lines = 1)
        if (remark.isNotEmpty()) Say(remark, Modifier.padding(start = 10.dp), size = 14, color = Ink.faint, lines = 1)
        Glyph(Icon.NEXT, Ink.faint, 18.dp, Modifier.padding(start = 4.dp))
    }
    if (!last) Split()
}

// ---- the two things that outlive GPS ----

/** The level as a solid white tile. It is what you look for on the wall, so it is the brightest thing here. */
@Composable
fun LevelTile(text: String, size: Dp = 64.dp, modifier: Modifier = Modifier) = Box(
    modifier.size(size).clip(RoundedCornerShape(size * .28f)).background(Ink.white), contentAlignment = Alignment.Center,
) { BasicText(text, style = sans(if (text.length <= 2) (size.value * .46f).toInt() else if (text.length == 3) (size.value * .36f).toInt() else (size.value * .25f).toInt(), 700, Color.Black, tight = true), maxLines = 1, softWrap = false) }

/** Which detail goes on the tile. */
fun Garage.headline(): Pair<String, String>? = listOf("Level" to level, "Zone" to zone, "Slot" to slot, "Pillar" to pillar).firstOrNull { it.second.isNotBlank() && it.second.length <= 5 }

fun Garage.rest(): String {
    val skip = headline()
    return listOf("Level" to level, "Zone" to zone, "Row" to row, "Pillar" to pillar, "Slot" to slot).filter { it.second.isNotBlank() && it != skip }.joinToString(", ") { "${it.first.lowercase()} ${it.second}" }.replaceFirstChar { it.uppercase() }
}

/** Sharp where GPS can vouch for it, out of focus where it cannot. */
@Composable
fun CodeText(code: String, accuracy: Float?, modifier: Modifier = Modifier, size: Int = 17, color: Color = Ink.white) {
    val firm = PlusCode.trusted(accuracy)
    val cut = if (firm >= PlusCode.FULL_PRECISION) code.length else if (firm >= 8) firm + 1 else firm
    val style = sans(size, if (color == Ink.white) 600 else 500, color, tight = false)
    Row(modifier.clearAndSetSemantics { contentDescription = "Plus Code $code" + if (cut < code.length) ". Reliable to the first $firm characters." else "" }) {
        BasicText(code.take(cut), style = style, maxLines = 1, softWrap = false)
        if (cut < code.length) BasicText(code.drop(cut), Modifier.blur((size * .13f).dp, BlurredEdgeTreatment.Unbounded).graphicsLayer { alpha = .62f }, style, maxLines = 1, softWrap = false)
    }
}

/** The picture of the pillar, read off the main thread. */
@Composable
fun Photo(photos: com.leanderdlima.wayback.data.Photos, name: String, longest: Int, modifier: Modifier = Modifier, crop: Boolean = true) {
    val map by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, name) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { photos.load(name, longest)?.let { it.asImageBitmap() } }
    }
    Box(modifier.background(Ink.fill)) {
        map?.let { androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize(), contentScale = if (crop) androidx.compose.ui.layout.ContentScale.Crop else androidx.compose.ui.layout.ContentScale.Fit) }
    }
}

/** A round spirit level. The bubble runs to the side that is higher, and sits in the middle when the phone is flat. */
@Composable
fun Bubble(motion: com.leanderdlima.wayback.dial.Motion, modifier: Modifier = Modifier) = Canvas(modifier.size(18.dp)) {
    motion.revision
    val l = motion.look
    if (l.level < .01f) return@Canvas
    val r = size.minDimension / 2
    drawCircle(Ink.faint, r - .75.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
    val x = l.bubbleX; val y = l.bubbleY; val far = kotlin.math.hypot(x, y).coerceAtLeast(.001f)
    val go = (1 - kotlin.math.exp(-far / .30f)) * (r - 5.5.dp.toPx()) / far
    drawCircle(Ink.white, 3.dp.toPx(), center + androidx.compose.ui.geometry.Offset(x * go, -y * go))
}

/** Four blocks, filled from the outside edge in. Square, so it is never mistaken for a tick on the dial. */
@Composable
fun Meter(bars: Int, color: Color, modifier: Modifier = Modifier, mirrored: Boolean = false) = Canvas(modifier.size(34.dp, 4.dp)) {
    val gap = 2.dp.toPx(); val w = (size.width - gap * 3) / 4
    for (i in 0 until 4) {
        val k = if (mirrored) 3 - i else i
        drawRoundRect(if (i < bars) color else Ink.line, androidx.compose.ui.geometry.Offset(k * (w + gap), 0f), androidx.compose.ui.geometry.Size(w, size.height), androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()))
    }
}

/** What to look for, in the order you narrow it down. */
fun Garage.signs(): List<Pair<String, String>> = listOf("Level" to level, "Zone" to zone, "Row" to row, "Pillar" to pillar, "Slot" to slot).filter { it.second.isNotBlank() }

/**
 * Where the car is, as one sign: the first part solid white, the rest joined on, like the painted board in a
 * garage. [big] is for standing next to the car.
 */
@Composable
fun Sign(parts: List<Pair<String, String>>, modifier: Modifier = Modifier, big: Boolean = false) {
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val k = scale.coerceAtMost(1.2f) / scale
    val tall = if (big) 84.dp else 66.dp
    val spoken = parts.joinToString(", ") { "${it.first} ${it.second}" }
    Row(modifier.clearAndSetSemantics { contentDescription = spoken }.fillMaxWidth().height(tall).clip(RoundedCornerShape(if (big) 24.dp else 19.dp)).background(Ink.fill)) {
        parts.forEachIndexed { i, (name, value) ->
            val first = i == 0
            // Room by what there is to write, so "B2" and "C-08" both breathe.
            Column(
                Modifier.weight(value.length.coerceIn(2, 7) + 1.2f).fillMaxHeight().then(if (first) Modifier.background(Ink.white) else Modifier).padding(horizontal = 6.dp),
                Arrangement.Center, Alignment.CenterHorizontally,
            ) {
                val n = parts.sumOf { it.second.length.coerceIn(2, 7) }
                val size = ((if (big) 30 else 22) - (n - 10).coerceIn(0, 8)) + if (first) 3 else 0
                fun TextStyle.fit() = copy(fontSize = fontSize * k)
                BasicText(name, style = sans(if (big) 12 else 11, 500, if (first) Color(0x99000000) else Ink.faint).fit(), softWrap = false, maxLines = 1)
                BasicText(value, style = sans(size, if (first) 700 else 600, if (first) Color.Black else Ink.white, tight = true).fit(), softWrap = false, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!first && i < parts.lastIndex) Box(Modifier.padding(vertical = 16.dp).width(1.dp).fillMaxHeight().background(Ink.line))
        }
    }
}

/**
 * Four readouts in the corners a round dial leaves free. Upright, on the same margins as everything else, and
 * mirrored: the figure on the outside, its name towards the dial.
 */
@Composable
fun BoxScope.Corners(readings: () -> List<com.leanderdlima.wayback.Voice.Reading?>, inset: Dp = 6.dp, motion: com.leanderdlima.wayback.dial.Motion? = null) {
    val k = androidx.compose.ui.platform.LocalDensity.current.fontScale.let { it.coerceAtMost(1.15f) / it } // the corner is only so big
    readings().forEachIndexed { i, r ->
        if (r != null) {
            val top = i < 2; val left = i % 2 == 0
            Column(Modifier.align(if (top) { if (left) Alignment.TopStart else Alignment.TopEnd } else { if (left) Alignment.BottomStart else Alignment.BottomEnd }).padding(horizontal = inset), horizontalAlignment = if (left) Alignment.Start else Alignment.End) {
                fun TextStyle.fit() = copy(fontSize = fontSize * k)
                val name: @Composable () -> Unit = { BasicText(r.name, style = sans(12, 500, Ink.faint).fit(), softWrap = false) }
                if (!top) name()
                Row {
                    BasicText(r.value, Modifier.alignByBaseline(), sans(18, 600, if (!r.trouble) Ink.white else if (r.sensor) Ink.fault else Ink.unsure).fit(), softWrap = false)
                    if (r.unit.isNotEmpty()) BasicText(r.unit, Modifier.alignByBaseline().padding(start = 3.dp), sans(13, 500, Ink.faint).fit(), softWrap = false)
                    if (i == 2 && motion != null) Bubble(motion, Modifier.align(Alignment.CenterVertically).padding(start = 7.dp))
                }
                if (top) name()
                r.bars?.let { Meter(it, if (r.trouble) if (r.sensor) Ink.fault else Ink.unsure else Ink.white, Modifier.padding(top = 5.dp), mirrored = !left) }
            }
        }
    }
}
