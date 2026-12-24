package com.leanderdlima.wayback.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.Capture
import com.leanderdlima.wayback.Place
import com.leanderdlima.wayback.Voice
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.CapturePolicy
import com.leanderdlima.wayback.core.CompassState
import com.leanderdlima.wayback.core.Confidence
import com.leanderdlima.wayback.core.Geo
import com.leanderdlima.wayback.core.GpsState
import com.leanderdlima.wayback.core.Headline
import com.leanderdlima.wayback.core.Headlines
import com.leanderdlima.wayback.core.PlusCode
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.core.Reason
import com.leanderdlima.wayback.data.Clearance
import com.leanderdlima.wayback.data.Clicks
import com.leanderdlima.wayback.data.Extra
import com.leanderdlima.wayback.data.before
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.data.TorchButton
import com.leanderdlima.wayback.dial.Dial
import com.leanderdlima.wayback.dial.Glass
import com.leanderdlima.wayback.dial.Light
import com.leanderdlima.wayback.dial.LocalBackdrop
import com.leanderdlima.wayback.dial.Motion
import com.leanderdlima.wayback.dial.Place2D
import com.leanderdlima.wayback.dial.behindGlass
import com.leanderdlima.wayback.dial.rememberBackdrop
import com.leanderdlima.wayback.dial.ringRadius
import kotlinx.coroutines.flow.first

/** What the one screen is doing right now. */
enum class Mode { EMPTY, RECORDING, RETURN, PLACE }

@Composable
fun MainScreen(vm: WaybackModel, motion: Motion, onPark: () -> Unit, onAllow: () -> Unit, onPhoto: (Long) -> Unit) {
    val spot = vm.active
    val mode = when { vm.aim != null && vm.capture == null -> Mode.PLACE; spot == null -> Mode.EMPTY; vm.capture?.spotId == spot.id -> Mode.RECORDING; else -> Mode.RETURN }
    val view = LocalView.current
    val g = vm.guidance

    DisposableEffect(view, vm.busy) { view.keepScreenOn = vm.busy; onDispose { view.keepScreenOn = false } }
    // One click when the arrow locks on, like a detent. A firmer one when a position locks or you arrive.
    LaunchedEffect(motion.aligned) { if (motion.aligned && !vm.settings.touchGuide) Touch.lock(view, motion.look.haze) }
    // Once per walk. GPS can wander in and out of the circle while you stand there.
    var greeted by remember(spot?.id, vm.aim?.id) { mutableStateOf(false) }
    LaunchedEffect(g?.arrived, (g?.distance ?: 0.0) > 60) { if (g?.arrived == true && (mode == Mode.RETURN || mode == Mode.PLACE)) {
        if (!greeted) {
            // Felt as the arrow comes down. Under a sheet the dial stands still, so there it does not wait for long.
            if (!motion.landed) { Touch.nearly(view); kotlinx.coroutines.withTimeoutOrNull(1_500) { androidx.compose.runtime.snapshotFlow { motion.landed }.first { it } } }
            greeted = true; Touch.arrive(view)
        }
    } else if ((g?.distance ?: 0.0) > 60) greeted = false }
    // Saving has three feels: a tick when the first position arrives, a firm double when it is final, and an
    // uneven one when it is final but poor, or there is none.
    LaunchedEffect(vm.capture?.phase) {
        when (vm.capture?.phase) {
            Capture.Phase.REFINING -> Touch.detent(view)
            Capture.Phase.LOCKED -> if ((vm.active?.accuracy ?: 99f) <= 20f) Touch.confirm(view) else Touch.unsure(view)
            Capture.Phase.NO_SKY -> Touch.unsure(view)
            else -> Unit
        }
    }
    // Once, when a direction you were following stops being worth following.
    val trusted = !vm.leaving && (g?.confidence == Confidence.SOLID || g?.confidence == Confidence.ROUGH)
    var followed by remember { mutableStateOf(false) }
    LaunchedEffect(trusted, mode) { if (followed && !trusted && g?.arrived != true && mode == Mode.RETURN && vm.here.place == Place.MAIN) Touch.unsure(view); followed = trusted && mode == Mode.RETURN }
    // Off the stairs and on the right floor. Only said if you were on the wrong one.
    LaunchedEffect(vm.levelled) { if (vm.levelled && mode == Mode.RETURN) Touch.confirm(view) }
    // A click as north, east, south or west goes past the mark, like a lens ring.
    LaunchedEffect(vm.settings.clicks, vm.settings.touchGuide, vm.here.place) {
        if (vm.settings.clicks == Clicks.OFF || vm.settings.touchGuide || vm.here.place != Place.MAIN) return@LaunchedEffect
        val step = if (vm.settings.clicks == Clicks.ALL) 30 else 90
        var before = Float.NaN
        var done = -1
        androidx.compose.runtime.snapshotFlow { motion.course }.collect { c ->
            if (c == null) { before = Float.NaN; return@collect }
            val mark = (c + step / 2) / step * step % 360
            val off = Geo.delta(mark.toFloat(), c.toFloat())
            // A mark you have just felt stays quiet until the hand has clearly left it.
            if (done >= 0 && kotlin.math.abs(Geo.delta(done.toFloat(), c.toFloat())) > step / 10f) done = -1
            if (done != mark && !before.isNaN() && kotlin.math.abs(Geo.delta(before, c.toFloat())) < step && Geo.delta(mark.toFloat(), before).let { was -> off == 0f || was != 0f && off > 0 != was > 0 }) {
                if (mark % 90 == 0) Touch.point(view, mark == 0, motion.look.haze) else Touch.tick(view, motion.look.haze)
                done = mark
            }
            before = c.toFloat()
        }
    }
    // Walked away without pressing anything: that is an answer too. Picking a level starts the wait again.
    LaunchedEffect(vm.capture, spot?.garage) { vm.capture?.let { if (!it.running && it.steps >= CapturePolicy.WALKED_OFF) { kotlinx.coroutines.delay(15_000); vm.settle() } } }

    // Like a Geiger counter for your car: slow and faint when it is off to the side, quick as you close in, and a
    // calm double beat while you are on it.
    LaunchedEffect(vm.settings.touchGuide, mode, vm.here.place) {
        if (!vm.settings.touchGuide || mode == Mode.RECORDING || vm.here.place != Place.MAIN) return@LaunchedEffect
        while (true) {
            val now = vm.guidance
            val sure = if (mode == Mode.EMPTY) vm.way != null && motion.course != null else now != null && !vm.leaving && !now.arrived && (now.confidence == Confidence.SOLID || now.confidence == Confidence.ROUGH)
            val off = kotlin.math.abs(Geo.delta(0f, motion.look.angle))
            when {
                !sure -> kotlinx.coroutines.delay(600)
                motion.aligned -> { Touch.onIt(view, motion.look.haze); kotlinx.coroutines.delay(Touch.pace(1060f, motion.look.haze)) }
                off < 100 -> { Touch.guide(view, 1 - off / 100, motion.look.haze); kotlinx.coroutines.delay(Touch.pace(130 + off * 7, motion.look.haze)) }
                else -> kotlinx.coroutines.delay(300)
            }
        }
    }

    val at = remember { Place2D() }
    val backdrop = rememberBackdrop(motion, at)
    var slot by remember { mutableStateOf(Rect.Zero) }
    var root by remember { mutableStateOf(Rect.Zero) }
    var dock by remember { mutableStateOf(Rect.Zero) }
    var menu by remember { mutableStateOf(Rect.Zero) }
    val hat = Modifier.onGloballyPositioned { c -> c.boundsInRoot().let { if (it != menu) menu = it } }
    var printing by remember { mutableStateOf(false) }
    val foot = Modifier.onGloballyPositioned { c -> c.boundsInRoot().let { if (it != dock) dock = it } }
    // Moves everything by a pixel or two each minute. Nobody sees it, and an OLED panel wears evenly.
    val minute by remember { androidx.compose.runtime.derivedStateOf { (vm.elapsedNow / 60_000).toInt() } } // once a minute, not once a second
    val drift = if (mode == Mode.RETURN) listOf(0 to 0, 1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0, -1 to -1, 0 to -1)[minute % 8] else 0 to 0

    CompositionLocalProvider(LocalBackdrop provides backdrop) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { root = it.boundsInRoot() }) {
            Box(Modifier.fillMaxSize().behindGlass(backdrop).background(Color.Black)) {
                if (!slot.isEmpty) {
                    val side = minOf(slot.width, slot.height)
                    val centre = slot.center - root.topLeft
                    at.centre = centre
                    at.radius = ringRadius(side)
                    LaunchedEffect(slot) { motion.poke() }
                    Light(motion, at, Modifier.fillMaxSize())
                    Dial(motion, vm.settings.detail, Modifier.layout { m, _ ->
                        val s = side.toInt()
                        val p = m.measure(Constraints.fixed(s, s))
                        layout(s, s) { p.place((centre.x - s / 2f).toInt(), (centre.y - s / 2f).toInt()) }
                    })
                }
            }
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).offset(drift.first.dp, drift.second.dp).padding(horizontal = 16.dp)) {
                val w = maxWidth
                val h = maxHeight
                val scale = LocalDensity.current.fontScale
                val small = h / scale < 660.dp
                val head = headline(vm, motion, mode, spot)
                val hole = Modifier.onGloballyPositioned { c -> c.boundsInRoot().let { if (it != slot) slot = it } }
                if (w > h) Row(Modifier.fillMaxSize().padding(vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Head(vm, mode, spot, hat)
                        Spacer(Modifier.weight(1f))
                        Number(vm, motion, mode, head, 72)
                        Spacer(Modifier.weight(1.2f))
                    }
                    Sight(vm, motion, mode, Modifier.width(minOf(h, w * .37f)).fillMaxHeight(), hole)
                    Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.Center) { Dock(vm, motion, mode, spot, onPark, onAllow, onPhoto, small = false, max = h, printing, foot) }
                } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Head(vm, mode, spot, hat)
                    Spacer(Modifier.height(if (small) 4.dp else 18.dp))
                    Sight(vm, motion, mode, Modifier.fillMaxWidth().weight(1f), hole)
                    Number(vm, motion, mode, head, if (small) 60 else 88)
                    Spacer(Modifier.height(if (small) 6.dp else 14.dp))
                    Dock(vm, motion, mode, spot, onPark, onAllow, onPhoto, small, max = h * .46f, printing, foot)
                    Spacer(Modifier.height(10.dp))
                }
            }
            Printed(vm, motion, { printing = it }) { dock.translate(-root.left, -root.top) }
            Torn(vm, motion, { menu.translate(-root.left, -root.top) }) { dock.translate(-root.left, -root.top) }
        }
    }
}

@Composable
private fun headline(vm: WaybackModel, motion: Motion, mode: Mode, spot: Spot?): Headline = when (mode) {
    Mode.PLACE -> Headlines.pick(vm.guidance, null, emptyList(), vm.settings.units, motion.metres.toDouble()).copy(label = vm.aim?.name.orEmpty())
    Mode.RETURN -> if (vm.leaving) parkedAt(vm.clock(spot!!.created)) else Headlines.pick(vm.guidance, null, spot!!.garage.entries(), vm.settings.units, motion.metres.toDouble())
    Mode.EMPTY -> motion.course?.let { Headline(vm.way?.let { w -> "Holding ${Voice.facing(Math.round(vm.onDial(w)) % 360)}" } ?: "Facing", "$it°") } ?: Headlines.pick(null, vm.fix?.accuracy, emptyList(), vm.settings.units, null)
    Mode.RECORDING -> Headlines.pick(null, spot?.error?.takeIf { spot.hasPosition }, emptyList(), vm.settings.units, null).copy(label = if (spot?.hasPosition == true) "Saved to within" else "No position yet")
}

/** "2:32 PM" as a big number and its small unit, however this phone writes the time. */
private fun parkedAt(clock: String): Headline {
    val from = clock.indexOfFirst { it.isDigit() }; val to = clock.indexOfLast { it.isDigit() }
    return if (from < 0) Headline("Parked at", clock) else Headline("Parked at", clock.substring(from, to + 1), (clock.take(from) + clock.drop(to + 1)).trim())
}

/**
 * One line at the top: the name, or whatever is more important right now, and one button. Nothing here sits over
 * the dial, so the car's light always has room.
 */
@Composable
private fun Head(vm: WaybackModel, mode: Mode, spot: Spot?, menu: Modifier) {
    val still = LocalStill.current
    val news = news(vm, mode, spot)
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(open) { if (open) { kotlinx.coroutines.delay(6_000); open = false } }
    val torch = vm.torch.fitted && (vm.torch.on || when (vm.settings.torch) { TorchButton.ALWAYS -> spot != null; TorchButton.DARK -> spot != null && vm.dusk.dark; TorchButton.NEVER -> false })
    Row(Modifier.fillMaxWidth().height(54.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Box(Modifier.weight(1f), Alignment.CenterStart) { AnimatedContent(news.takeIf { !open }?.let { it.copy(text = "") to true } ?: (null to false), contentKey = { it.second }, contentAlignment = Alignment.CenterStart, transitionSpec = { if (still) fadeIn(snap()) togetherWith fadeOut(snap()) else (fadeIn(tween(220, 60)) + scaleIn(spring(.75f, 420f), .9f, androidx.compose.ui.graphics.TransformOrigin(0f, .5f))) togetherWith fadeOut(tween(110)) }, label = "head") { (_, told) ->
            if (told) Island(news) else Wordmark(parked = spot != null, Modifier.padding(start = 4.dp))
        } }
        if (torch && !open) Round(Icon.TORCH, if (vm.torch.on) "Torch, on" else "Torch", { vm.torch.toggle() }, lit = vm.torch.on)
        androidx.compose.animation.AnimatedVisibility(open, enter = if (still) fadeIn(snap()) else fadeIn(tween(160)) + androidx.compose.animation.expandHorizontally(spring(.8f, 420f), Alignment.End), exit = if (still) fadeOut(snap()) else fadeOut(tween(120)) + androidx.compose.animation.shrinkHorizontally(spring(1f, 520f), Alignment.End)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (vm.torch.fitted) Round(Icon.TORCH, if (vm.torch.on) "Torch, on" else "Torch", { vm.torch.toggle() }, lit = vm.torch.on)
                Round(Icon.FLAG, "Places", { open = false; vm.open(Place.PLACES) })
                Round(Icon.LOG, "Parking log", { open = false; vm.open(Place.LOG) })
                Round(Icon.SETTINGS, "Settings", { open = false; vm.open(Place.SETTINGS) })
            }
        }
        Round(if (open) Icon.CLOSE else Icon.MORE, if (open) "Close menu" else "Menu", { open = !open }, menu)
    }
}

private data class News(val text: String, val icon: Icon?, val color: Color, val loud: Boolean = false)

/** What the app has to tell you about itself, or null when all is well. All being well is not news. */
@Composable
private fun news(vm: WaybackModel, mode: Mode, spot: Spot?): News? {
    val g = vm.guidance
    val alert = if (mode == Mode.RETURN) Voice.trouble(vm) else null
    val left = spot?.remindAt?.minus(vm.wallNow)
    fun dot(t: String, c: Color) = News(t, null, c)
    return when {
        mode == Mode.EMPTY || mode == Mode.PLACE -> when {
            mode == Mode.PLACE && g?.arrived == true -> News("You're there", Icon.CHECK, Ink.good)
            vm.heading.state == CompassState.UNCALIBRATED -> News("Compass needs calibration", Icon.COMPASS, Ink.fault, true)
            vm.heading.state == CompassState.INTERFERENCE -> News("Magnetic interference", Icon.COMPASS, Ink.fault, true)
            vm.gps == GpsState.SEARCHING -> dot("Finding you", Ink.soft)
            vm.gps == GpsState.LIVE -> null
            else -> News("GPS ${Voice.gps(vm.gps).lowercase()}", Icon.WARN, Ink.unsure, true)
        }
        mode == Mode.RECORDING -> when { vm.capture?.running == true -> dot("Recording", Ink.accent); spot!!.hasPosition -> News("Saved", Icon.CHECK, Ink.white); else -> dot("Notes only", Ink.accent) }
        g?.arrived == true -> News("Arrived", Icon.CHECK, Ink.good)
        // Before the GPS alerts: in a garage there is nearly always one, and it is said under the number too.
        left != null && left < 15 * 60_000 && (alert == null || left > -30 * 60_000) -> News(if (left > 0) "Parking ends in ${Readout.age(left + 59_000).calm()}" else "Parking ran out", Icon.WARN, Ink.unsure, true)
        alert != null -> if (!alert.grave) dot(alert.title, Ink.accent) else if (Voice.isSensor(g?.reason)) News(alert.title, Icon.COMPASS, Ink.fault, true) else News(alert.title, Icon.WARN, Ink.unsure, true)
        vm.leaving -> News("Parked", Icon.CHECK, Ink.white)
        else -> null
    }
}

/** One capsule of glass. It stretches to fit what it says. */
@Composable
private fun Island(now: News?) {
    val still = LocalStill.current
    val n = remember { arrayOfNulls<News>(1) }.also { if (now != null) it[0] = now }[0] ?: return // keeps its words while it fades
    Glass(Modifier.animateContentSize(if (still) snap() else spring(.72f, 380f)), corner = 23.dp) {
        Row(Modifier.heightIn(min = 46.dp).padding(horizontal = 15.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (n.icon != null) Glyph(n.icon, n.color, 18.dp) else Box(Modifier.size(7.dp).background(n.color, CircleShape))
            Spacer(Modifier.width(8.dp))
            Say(n.text, Modifier.semantics { if (n.loud) liveRegion = LiveRegionMode.Polite }, size = 15, weight = 600, lines = 2)
        }
    }
}

/** Empty room the dial is drawn into. Carries its spoken description. */
@Composable
private fun Sight(vm: WaybackModel, motion: Motion, mode: Mode, modifier: Modifier, hole: Modifier) {
    val g = vm.guidance
    val spoken = when {
        mode == Mode.EMPTY -> if (motion.course == null) "No car parked" else "Compass. Facing ${Voice.winds[motion.wind].lowercase()}" + if (vm.way == null) "" else if (motion.aligned) ". On course" else ". Course: ${SECTORS[motion.sector].lowercase()}"
        mode == Mode.RECORDING -> "Car recorded here"
        mode == Mode.PLACE -> if (g?.bearing == null) "No direction yet" else if (g.arrived) "You are there" else "${vm.aim?.name}: ${SECTORS[motion.sector]}"
        vm.leaving -> "Car recorded here"
        g == null || g.bearing == null -> "No direction. Use the garage details."
        g.arrived -> "You are at the saved position"
        g.confidence == Confidence.NONE -> "No compass. The car is ${Geo.cardinal(g.bearing)} of you."
        g.confidence == Confidence.GHOST -> "Direction unreliable"
        else -> "Car: ${SECTORS[motion.sector]}"
    }
    val show = { vm.open(Place.INSTRUMENTS) }
    Box(modifier.then(hole)) {
    BoxWithConstraints(
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { show() } }.clearAndSetSemantics {
            contentDescription = spoken; liveRegion = LiveRegionMode.Polite
            onClick("Open the instruments") { show(); true }
        },
    ) { if (g?.arrived != true && vm.settings.detail != com.leanderdlima.wayback.data.Detail.MINIMAL && minOf(maxWidth, maxHeight) > 250.dp) Corners({ Voice.corners(vm, motion, mode != Mode.EMPTY) }, motion = motion) }
        val s = vm.active
        // First the ring closes. Then the picture of the pillar, as big as there is room for.
        var show by remember(s?.id) { mutableStateOf(false) }
        val there = mode == Mode.RETURN && g?.arrived == true && s?.photo != null
        LaunchedEffect(there) { if (there) kotlinx.coroutines.delay(if (motion.still) 0 else 2_200); show = there }
        val still = LocalStill.current
        androidx.compose.animation.AnimatedVisibility(show && s?.photo != null, Modifier.align(Alignment.Center), enter = if (still) fadeIn(snap()) else fadeIn(tween(360)) + scaleIn(spring(.78f, 240f), .72f), exit = fadeOut(tween(180))) {
            Box(Modifier.fillMaxSize().padding(vertical = 6.dp).clip(RoundedCornerShape(30.dp))) {
                s?.photo?.let { Photo(vm.photos, it, 1200, Modifier.fillMaxSize().press(depth = .98f, label = "See the photo") { vm.open(Place.PHOTO, s.id) }.semantics { contentDescription = "Photo of the spot" }) }
                Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(44.dp).press(depth = .88f) { show = false }.semantics { contentDescription = "Back to the dial" }.background(Color(0xB3000000), CircleShape), Alignment.Center) { Glyph(Icon.CLOSE, size = 20.dp) }
            }
        }
    }
}

private val SECTORS = listOf("Straight ahead", "Half right", "Right", "Behind, right", "Behind you", "Behind, left", "Left", "Half left")

/** The one number, and under it what to do about it. */
@Composable
private fun Number(vm: WaybackModel, motion: Motion, mode: Mode, head: Headline, size: Int) {
    val g = vm.guidance
    val shown = (size / LocalDensity.current.fontScale.coerceAtLeast(1f)).toInt() // already huge, so large type leaves it alone
    val leaving = mode == Mode.RETURN && vm.leaving
    val going = (mode == Mode.RETURN || mode == Mode.PLACE) && !leaving
    val sure = going && g != null && !g.arrived && (g.confidence == Confidence.SOLID || g.confidence == Confidence.ROUGH)
    val order = when {
        leaving -> Voice.LEAVING
        mode == Mode.RETURN && g?.arrived == true -> "You're probably at your car"
        mode == Mode.PLACE && g?.arrived == true -> "You're probably there"
        sure -> if (motion.still) SECTORS[motion.sector] else motion.turn
        // The line is always there, so the dial never jumps when a signal comes and goes.
        mode == Mode.EMPTY && motion.course != null -> if (vm.way == null) Voice.winds[motion.wind] else if (motion.aligned) "On course" else if (motion.still) SECTORS[motion.sector] else motion.turn
        mode == Mode.PLACE -> "Not sure of the way"
        mode == Mode.RETURN -> if (head.label in listOf("LEVEL", "ZONE", "PILLAR", "SLOT", "ROW")) "Go by the ${head.label.lowercase()}" else "Not sure of the way"
        else -> null
    }
    val alert = if (mode == Mode.RETURN) Voice.trouble(vm) else null
    val c = vm.capture
    val line = when (mode) {
        Mode.EMPTY -> vm.notice ?: if (motion.course != null) Voice.compassLine(vm) else Voice.idle(vm.gps, vm.fix?.accuracy, vm.settings.units)
        Mode.PLACE -> vm.notice ?: Voice.placeLine(vm, g, motion.aligned)
        Mode.RECORDING -> Voice.capture(c!!.phase, vm.gps, c.steps >= CapturePolicy.WALKED_OFF, vm.active?.hasPosition == true, (vm.active?.accuracy ?: 0f) > 20f)
        Mode.RETURN -> {
            // A different floor is worth more than any remark, and most of all when GPS has gone.
            val floor = Voice.height(vm.aboveCar, vm.settings.units) ?: if (vm.levelled) Voice.LEVEL else if (vm.aboveCar == null) Voice.moved(vm.sinceOpening, vm.settings.units) else null
            vm.notice ?: if (floor == null) alert?.detail ?: if (leaving) Voice.LEAVING_MORE else g?.let { Voice.guide(it, motion.aligned, vm.settings.units) }.orEmpty() else if (alert?.grave == true) "${alert.detail} $floor" else floor
        }
    }
    // The light on the ring hangs a little below the dial, and needs room when it stands behind you.
    Column(Modifier.fillMaxWidth().padding(top = if (size > 80) 10.dp else 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val signs = vm.active?.takeIf { mode == Mode.RETURN }?.garage?.signs().orEmpty()
        val there = mode == Mode.RETURN && g?.arrived == true
        if (there && signs.isNotEmpty()) {
            Say("Look for", size = 14, weight = 500, color = Ink.faint)
            Sign(signs, Modifier.padding(top = 8.dp, bottom = 12.dp), big = true)
        } else {
            // A held course keeps its capitals: named() is for words painted on a wall.
            val compass = mode == Mode.EMPTY && motion.course != null
            Say(if (compass || mode == Mode.PLACE) head.label else head.label.named(), size = 14, weight = 500, color = Ink.faint)
            Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "${head.label.named()} ${head.value} ${head.unit.calm()}" }) {
                // A heading changes with every breath. Rolling digits would never come to rest.
                if (compass) BasicText(head.value, Modifier.clearAndSetSemantics {}, sans(shown, 600), softWrap = false) else Rolling(head.value, sans(shown, 600))
                if (head.unit.isNotEmpty()) BasicText(head.unit.calm(), Modifier.align(Alignment.Bottom).padding(start = (shown * .07f).dp, bottom = (shown * .115f).dp).clearAndSetSemantics {}, sans((shown * .36f).toInt(), 600, Ink.faint, tight = true), softWrap = false)
            }
        }
        if (order != null) Say(order, Modifier.padding(top = 2.dp), size = 21, weight = 600, color = if (g?.arrived == true) Ink.good else if (motion.aligned && mode == Mode.RETURN) Ink.accentText else Ink.white, lines = 1)
        Box(Modifier.heightIn(min = if (order == null) 40.dp else 22.dp), contentAlignment = Alignment.Center) {
            AnimatedContent(line, transitionSpec = { fadeIn(tween(260, 90)) togetherWith fadeOut(tween(140)) using SizeTransform(clip = false) }, label = "line") {
                Say(it, Modifier.fillMaxWidth().padding(horizontal = 18.dp), size = 14, color = Ink.soft, align = TextAlign.Center, lines = 3)
            }
        }
        if (vm.settings.detail == com.leanderdlima.wayback.data.Detail.FULL && vm.settings.extras.isNotEmpty() && !there) Extras(vm, pictures = size > 80, Modifier.padding(top = 10.dp))
    }
}

/** The readings you picked, side by side. Each keeps its place when it has nothing to say, so nothing jumps. */
@Composable
private fun Extras(vm: WaybackModel, pictures: Boolean, modifier: Modifier) {
    vm.elapsedNow // the barometer is a plain field, so look again each second
    val k = LocalDensity.current.fontScale.let { it.coerceAtMost(1.2f) / it }
    Row(modifier.fillMaxWidth().press(label = "Choose the readings", depth = .98f) { vm.open(Place.READINGS) }.padding(horizontal = 4.dp), Arrangement.SpaceEvenly) {
        // Two of them are about the car. Without one, others stand in.
        val picked = if (vm.active != null) vm.settings.extras else vm.settings.extras.map { when (it) { Extra.BEARING -> Extra.DUSK; Extra.WALK -> Extra.ALTITUDE; else -> it } }.distinct()
        picked.forEach { x ->
            val (name, value) = Voice.extra(vm, x)
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                fun androidx.compose.ui.text.TextStyle.fit() = copy(fontSize = fontSize * k)
                if (pictures) Gauge(vm, x, Modifier.padding(bottom = 6.dp))
                BasicText(value, style = sans(14, 600, if (value == "–") Ink.faint else Ink.white).fit(), softWrap = false, maxLines = 1)
                BasicText(name, style = sans(11, 500, Ink.faint).fit(), softWrap = false, maxLines = 1)
            }
        }
    }
}

/** The glass at the bottom. Its contents, and its height, follow what you are doing. */
@Composable
private fun Dock(vm: WaybackModel, motion: Motion, mode: Mode, spot: Spot?, onPark: () -> Unit, onAllow: () -> Unit, onPhoto: (Long) -> Unit, small: Boolean, max: Dp, printing: Boolean, modifier: Modifier) {
    val still = LocalStill.current
    Glass(modifier.fillMaxWidth(), corner = 34.dp) {
        AnimatedContent(
            mode, Modifier.fillMaxWidth(), transitionSpec = {
                if (still) fadeIn(snap()) togetherWith fadeOut(snap())
                else (fadeIn(tween(240, 70)) + scaleIn(spring(.8f, 380f), .94f)) togetherWith (fadeOut(tween(110)) + scaleOut(tween(150), .97f)) using SizeTransform(clip = false) { _, _ -> spring(.8f, 360f) }
            }, label = "dock",
        ) { m ->
            Column(Modifier.fillMaxWidth().heightIn(max = max).verticalScroll(rememberScrollState()).padding(vertical = 14.dp), Arrangement.spacedBy(12.dp)) {
                val s = spot ?: vm.spots.firstOrNull()
                when {
                    m == Mode.PLACE -> Going(vm)
                    m == Mode.EMPTY -> Empty(vm, motion, onPark, onAllow, small)
                    s == null -> Unit // on its way out
                    m == Mode.RECORDING -> Recording(vm, s, onAllow, onPhoto, printing)
                    else -> Return(vm, s, onPark, onAllow, small)
                }
            }
        }
    }
}

private val side = Modifier.padding(horizontal = 14.dp)

@Composable
private fun Empty(vm: WaybackModel, motion: Motion, onPark: () -> Unit, onAllow: () -> Unit, small: Boolean) {
    val f = vm.fix
    if (vm.gps == GpsState.NO_PERMISSION || vm.gps == GpsState.APPROXIMATE) Pill("Allow precise location", onAllow, side.fillMaxWidth(), height = 46.dp)
    else if (!small && vm.settings.showCode) Row(side.fillMaxWidth().press(label = "Open Plus Code", depth = .98f) { vm.open(Place.CODE) }.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Say("You are here", size = 13, color = Ink.faint)
            if (f != null) CodeText(PlusCode.encode(f.lat, f.lon), f.accuracy, size = 20) else Say("Waiting for a position", size = 17, weight = 500, color = Ink.soft)
        }
        Glyph(Icon.NEXT, Ink.faint, 20.dp)
    }
    Pill("Park", onPark, side.fillMaxWidth(), Tone.ACCENT, 64.dp)
    // A closed record can be reopened for a while, so a stray tap on Found it costs nothing.
    val last = vm.spots.firstOrNull { it.foundAt != null && vm.wallNow - it.foundAt < 10 * 60_000 }
    val pointing = motion.course != null
    Row(side, Arrangement.spacedBy(9.dp)) {
        if (last != null) Pill("Bring back", { vm.setDestination(last.id) }, Modifier.weight(1f), height = 46.dp)
        if (pointing) Pill(if (vm.way == null) "Hold course" else "Let go", { if (vm.way == null) vm.holdWay() else vm.dropWay() }, Modifier.weight(1f), if (vm.way == null) Tone.GLASS else Tone.WHITE, 46.dp)
        if (last == null) Pill("Places", { vm.open(Place.PLACES) }, Modifier.weight(1f), height = 46.dp)
    }
}

@Composable
private fun Recording(vm: WaybackModel, s: Spot, onAllow: () -> Unit, onPhoto: (Long) -> Unit, printing: Boolean) {
    // The ticket slides into the glass, and this is where it ends up. Its room is kept from the start, so nothing jumps.
    val settled by animateFloatAsState(if (printing) 0f else 1f, if (printing || LocalStill.current) snap() else tween(320), label = "ticket")
    Column(side.fillMaxWidth().graphicsLayer { alpha = settled }) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            BasicText(s.serial, style = pixel(14), maxLines = 1, softWrap = false)
            BasicText(vm.clock(s.created), style = pixel(12, Ink.soft), maxLines = 1, softWrap = false)
        }
        Perforation(Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp))
    }
    val site = vm.sites.firstOrNull { it.id == s.site }
    val known = site?.levelList().orEmpty()
    Say(if (site != null) site.name else "Which level?", side.padding(horizontal = 6.dp), size = 15, weight = 600)
    val visits = remember(vm.spots.size, s.site, s.hasPosition) { vm.spots.before(s) }
    // Parked here before: the levels you used come first.
    val usual = visits.map { it.garage.level }.filter { it.isNotBlank() }.distinct().take(3)
    Chips(known.ifEmpty { (usual + LEVELS).distinct() }, s.garage.level, "Level", middle = known.isEmpty() && usual.isEmpty(), edge = 14.dp) { vm.edit(s.id, s.garage.copy(level = it)) }
    val last = visits.firstOrNull { it.garage.wall().isNotEmpty() }
    if (last != null) Say("Last time here: ${last.garage.wall()}, ${stamp(last.created).substringBefore(',')}", side.padding(horizontal = 6.dp), size = 14, color = Ink.soft, lines = 1)
    Tight(vm, s, side.padding(horizontal = 6.dp))
    if (vm.gps == GpsState.NO_PERMISSION || vm.gps == GpsState.APPROXIMATE) Pill("Allow precise location", onAllow, side.fillMaxWidth(), height = 46.dp)
    else if (vm.capture?.phase == Capture.Phase.NO_SKY) Pill("Try GPS again", { vm.retake(s.id) }, side.fillMaxWidth(), height = 46.dp)
    Row(side, Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
        Box(Modifier.size(54.dp).press(depth = .88f) { vm.discardCapture() }.semantics { contentDescription = "Undo" }.background(Ink.fill, CircleShape), Alignment.Center) { Glyph(Icon.UNDO, size = 22.dp) }
        if (s.photo != null) Photo(vm.photos, s.photo, 300, Modifier.size(54.dp).press(depth = .88f, label = "See the photo") { vm.open(Place.PHOTO, s.id) }.semantics { contentDescription = "Photo of the spot" }.clip(CircleShape))
        else Box(Modifier.size(54.dp).press(depth = .88f) { onPhoto(s.id) }.semantics { contentDescription = "Take a photo of the spot" }.background(Ink.fill, CircleShape), Alignment.Center) { Glyph(Icon.CAMERA, size = 22.dp) }
        Pill("Details", { vm.open(Place.NOTES, s.id) }, Modifier.weight(1f), height = 54.dp)
        Pill("Done", vm::settle, Modifier.weight(1.25f), Tone.WHITE, 54.dp)
    }
}

/** On the way to a place. The car, if there is one, is one press away. */
@Composable
private fun Going(vm: WaybackModel) {
    val p = vm.aim ?: return
    Row(side.fillMaxWidth().press(label = "Open this place", depth = .98f) { vm.open(Place.PLACE, p.id) }.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Say("On the way to", size = 13, color = Ink.faint); Say(p.name, size = 20, weight = 600, lines = 1) }
        Glyph(Icon.NEXT, Ink.faint, 20.dp)
    }
    Pill(if (vm.active != null) "Back to my car" else "Stop", vm::dropAim, side.fillMaxWidth(), Tone.WHITE, 58.dp)
}

/** The parking record: its number and time, where it is, what you noted, and how it ends. */
@Composable
private fun Return(vm: WaybackModel, s: Spot, onPark: () -> Unit, onAllow: () -> Unit, small: Boolean) {
    val g = vm.guidance
    val here = g?.arrived == true
    val site = vm.sites.firstOrNull { it.id == s.site }
    val signs = s.garage.signs()
    val roomy = LocalDensity.current.fontScale < 1.25f
    val edit = Modifier.press(label = "Edit garage details", depth = .985f) { vm.open(Place.NOTES, s.id) }

    Column(side.fillMaxWidth().then(edit)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(s.serial, style = pixel(14), maxLines = 1, softWrap = false)
            Say(listOfNotNull(site?.name, Readout.age(vm.wallNow - s.created).calm(), vm.cost(s)?.replace("about ", "~")).joinToString("  ·  "), Modifier.padding(start = 10.dp).weight(1f), size = 13, weight = 500, color = Ink.soft, lines = 1)
            if (s.hasPosition && roomy && s.name.isBlank() && vm.settings.showCode) CodeText(s.code!!, s.error, Modifier.padding(start = 12.dp).press(label = "Open Plus Code", depth = .95f) { vm.open(Place.CODE, s.id) }, 13, Ink.faint)
        }
        // Where it tears once the car is found.
        Perforation(Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp))
        // At the car the sign is the main thing on screen, up where the distance was.
        if (signs.isNotEmpty() && !here) Sign(signs, Modifier.padding(top = 10.dp))
        else if (signs.isEmpty()) Row(Modifier.padding(start = 6.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Say("Add the level", size = 17, weight = 600); Say("In case GPS can't help you later", size = 14, color = Ink.faint) }
            Glyph(Icon.NEXT, Ink.faint, 20.dp)
        }
        val ends = s.remindAt?.let { "Parking ${if (it > vm.wallNow) "ends" else "ended"} at ${vm.clock(it)}" }
        val notes = listOfNotNull(ends, s.garage.entrance.takeIf { it.isNotBlank() }?.let { "${it.named()} entrance" }, s.garage.notes.takeIf { it.isNotBlank() }).joinToString(". ")
        if (s.photo != null && here && small) Photo(vm.photos, s.photo, 900, Modifier.padding(top = 10.dp).fillMaxWidth().height(if (small) 90.dp else 130.dp).press(depth = .98f, label = "See the photo") { vm.open(Place.PHOTO, s.id) }.semantics { contentDescription = "Photo of the spot" }.clip(RoundedCornerShape(19.dp)))
        if (!(small && s.photo == null) && (notes.isNotEmpty() || s.photo != null && !here)) Row(Modifier.fillMaxWidth().padding(start = 6.dp, top = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Say(notes, Modifier.weight(1f), size = 14, color = Ink.soft, lines = 2)
            if (s.photo != null && !here) Photo(vm.photos, s.photo, 300, Modifier.padding(start = 10.dp).size(52.dp).press(depth = .9f, label = "See the photo") { vm.open(Place.PHOTO, s.id) }.semantics { contentDescription = "Photo of the spot" }.clip(RoundedCornerShape(15.dp)))
        }
    }
    if (g?.reason == Reason.NO_PERMISSION || g?.reason == Reason.APPROXIMATE) Pill("Allow precise location", onAllow, side.fillMaxWidth(), height = 46.dp)
    if (s.pass != null) Pill("Car park's ticket", { vm.open(Place.PASS, s.id) }, side.fillMaxWidth(), height = 46.dp)
    // Holding fills the button with the car's colour. A stray tap does nothing, so nothing has to ask "are you sure".
    AnimatedContent(here, side.fillMaxWidth(), transitionSpec = { fadeIn(tween(180, 60)) togetherWith fadeOut(tween(90)) using SizeTransform(clip = false) }, label = "ending") { home ->
        if (home) HoldPill("That's my car", vm::found, Modifier.fillMaxWidth(), holding = "Hold", height = 62.dp, tone = Tone.ACCENT, ms = 600)
        else Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            HoldPill("Found it", vm::found, Modifier.weight(if (roomy) 1.7f else 1.05f), holding = "Hold to close it", height = 58.dp, tone = if (vm.leaving) Tone.GLASS else Tone.WHITE) // nothing to find yet
            HoldPill("Park again", onPark, Modifier.weight(1f), holding = "Hold", height = 58.dp)
        }
    }
}

/** Height check, shown only when both heights are known and it is close. */
@Composable
fun Tight(vm: WaybackModel, spot: Spot, modifier: Modifier = Modifier) {
    val v = vm.vehicles.firstOrNull { it.id == spot.vehicle }
    val s = vm.sites.firstOrNull { it.id == spot.site }
    val gap = Clearance.check(v, s) ?: return
    if (gap > 15) return
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Glyph(Icon.WARN, Ink.unsure, 20.dp)
        Spacer(Modifier.width(9.dp))
        Say("The limit here is ${Clearance.metres(s!!.clearanceCm!!).calm()}. ${v!!.name} is ${Clearance.metres(v.heightCm!!).calm()}. " + if (gap <= 0) "It does not fit." else "That leaves $gap cm.", size = 14)
    }
}
