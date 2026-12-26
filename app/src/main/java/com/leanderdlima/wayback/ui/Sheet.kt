package com.leanderdlima.wayback.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.Place
import com.leanderdlima.wayback.WaybackModel
import kotlinx.coroutines.launch

private fun title(p: Place) = when (p) {
    Place.MAIN -> ""; Place.NOTES -> "Garage details"; Place.LOG -> "Parking log"; Place.RECORD -> "Record"
    Place.SETTINGS -> "Settings"; Place.CODE -> "Plus Code"; Place.MOVE -> "Move the point"; Place.GARAGE -> "Garage"; Place.PHOTO -> "Photo"; Place.INSTRUMENTS -> "Instruments"; Place.DIAL -> "Your dial"; Place.BACK -> "Getting back"; Place.PARKING -> "Parking"; Place.PHONE -> "This phone"; Place.READINGS -> "Readings"; Place.TOUCH -> "Touch"; Place.PLACES -> "Places"; Place.PLACE -> "Place"; Place.PASS -> "Car park's ticket"
}

/**
 * There is only one screen. Everything else is this pane of frosted glass sliding over it, and the dial goes
 * out of focus behind. Pull it down by its top to put it away.
 */
@Composable
fun BoxScope.Sheet(vm: WaybackModel, progress: Animatable<Float, AnimationVector1D>, content: @Composable (WaybackModel.Stop) -> Unit) {
    val open = vm.trail.size > 1
    val still = LocalStill.current
    var shown by remember { mutableStateOf(vm.here) }
    if (open && shown != vm.here) shown = vm.here
    var pulled by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(open) {
        if (open) pulled = 0f
        if (still) progress.snapTo(if (open) 1f else 0f) else progress.animateTo(if (open) 1f else 0f, spring(if (open) .84f else 1f, 340f))
        if (!open) pulled = 0f
    }
    if (!open && progress.value <= .001f) return

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = .28f * progress.value.coerceIn(0f, 1f)))
            .clickable(remember { MutableInteractionSource() }, null, enabled = open, onClickLabel = "Close") { vm.home() },
    )
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)), contentAlignment = Alignment.BottomCenter) {
        val h = constraints.maxHeight.toFloat()
        val shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)
        Column(
            Modifier.padding(top = 10.dp).offset { IntOffset(0, ((1 - progress.value) * h + pulled).toInt().coerceAtLeast(0)) }
                .widthIn(max = 620.dp).fillMaxSize().clip(shape).background(Color(0xC20E0B0B))
                .drawWithContent {
                    drawContent()
                    val w = 1.dp.toPx(); val r = 36.dp.toPx()
                    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .28f), Color.Transparent), endY = r * 2.2f), Offset(w / 2, w / 2), Size(size.width - w, size.height + r), CornerRadius(r), style = Stroke(w))
                }
                .clickable(remember { MutableInteractionSource() }, null, enabled = false) {},
        ) {
            Column(
                Modifier.fillMaxWidth().draggable(
                    rememberDraggableState { pulled = (pulled + it).coerceAtLeast(0f) }, Orientation.Vertical,
                    onDragStopped = { v ->
                        if (pulled > h * .18f || v > 1400f) vm.home()
                        else scope.launch { Animatable(pulled).animateTo(0f, spring(.8f, 420f)) { pulled = value } }
                    },
                ),
            ) {
                Box(Modifier.padding(top = 9.dp).align(Alignment.CenterHorizontally).size(38.dp, 5.dp).background(Color.White.copy(alpha = .3f), CircleShape))
                Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp)) { if (vm.trail.size > 2) Dot(Icon.BACK, "Back", vm::back) }
                    Say(title(shown.place), Modifier.weight(1f).semantics { heading() }, size = 18, weight = 600, align = TextAlign.Center, lines = 1)
                    Dot(Icon.CLOSE, "Close", vm::home)
                }
            }
            AnimatedContent(
                shown, Modifier.fillMaxSize(), transitionSpec = {
                    val way = if (vm.goingBack) -1 else 1
                    if (still) fadeIn(snap()) togetherWith fadeOut(snap())
                    else (slideInHorizontally(spring(.9f, 380f)) { it * way / 3 } + fadeIn(tween(200, 50))) togetherWith (slideOutHorizontally(spring(.9f, 380f)) { -it * way / 4 } + fadeOut(tween(120)))
                }, label = "page",
            ) { stop -> content(stop) }
        }
    }
}

@Composable
private fun Dot(icon: Icon, name: String, onClick: () -> Unit) = Box(
    Modifier.size(40.dp).press(depth = .88f, onClick = onClick).semantics { contentDescription = name }.background(Ink.fill, CircleShape), Alignment.Center,
) { Glyph(icon, Ink.soft, 20.dp) }
