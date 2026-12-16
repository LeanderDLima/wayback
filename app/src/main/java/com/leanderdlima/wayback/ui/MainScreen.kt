package com.leanderdlima.wayback.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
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
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.dial.Dial
import com.leanderdlima.wayback.dial.Glass
import com.leanderdlima.wayback.dial.Light
import com.leanderdlima.wayback.dial.LocalBackdrop
import com.leanderdlima.wayback.dial.Motion
import com.leanderdlima.wayback.dial.Place2D
import com.leanderdlima.wayback.dial.behindGlass
import com.leanderdlima.wayback.dial.rememberBackdrop
import com.leanderdlima.wayback.dial.ringRadius

/** What the one screen is doing right now. */
enum class Mode { EMPTY, RECORDING, RETURN }

@Composable
fun MainScreen(vm: WaybackModel, motion: Motion, onPark: () -> Unit, onAllow: () -> Unit, onPhoto: (Long) -> Unit) {
    val spot = vm.active
    val mode = when { spot == null -> Mode.EMPTY; vm.capture?.spotId == spot.id -> Mode.RECORDING; else -> Mode.RETURN }
    val view = LocalView.current
    val g = vm.guidance

    DisposableEffect(view, vm.busy) { view.keepScreenOn = vm.busy; onDispose { view.keepScreenOn = false } }
    // One click when the arrow locks on, like a detent. A firmer one when a position locks or you arrive.
    LaunchedEffect(motion.aligned) { if (motion.aligned) Touch.detent(view) }
    LaunchedEffect(g?.arrived) { if (g?.arrived == true && mode == Mode.RETURN) Touch.confirm(view) }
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
    val trusted = g?.confidence == Confidence.SOLID || g?.confidence == Confidence.ROUGH
    var followed by remember { mutableStateOf(false) }
    LaunchedEffect(trusted, mode) { if (followed && !trusted && g?.arrived != true && mode == Mode.RETURN && vm.here.place == Place.MAIN) Touch.unsure(view); followed = trusted && mode == Mode.RETURN }
    // A click as north, east, south or west goes past the mark, like a lens ring.
    LaunchedEffect(vm.settings.clicks, vm.settings.touchGuide, vm.here.place) {
        if (!vm.settings.clicks || vm.settings.touchGuide || vm.here.place != Place.MAIN) return@LaunchedEffect
        var before = Float.NaN
        var done = -1
        androidx.compose.runtime.snapshotFlow { motion.course }.collect { c ->
            if (c == null) { before = Float.NaN; return@collect }
            val point = ((c + 45) / 90) % 4
            val off = Geo.delta(point * 90f, c.toFloat())
            if (kotlin.math.abs(off) > 9 || point != done) { if (done == point || kotlin.math.abs(off) > 9) done = -1 }
            if (done != point && kotlin.math.abs(off) < 30 && !before.isNaN() && kotlin.math.abs(before) < 45 && (off == 0f || off > 0 != before > 0)) { Touch.detent(view); done = point }
            before = off
        }
    }
    // Walked away without pressing anything: that is an answer too. Picking a level starts the wait again.
    LaunchedEffect(vm.capture, spot?.garage) { vm.capture?.let { if (!it.running && it.steps >= CapturePolicy.WALKED_OFF) { kotlinx.coroutines.delay(15_000); vm.settle() } } }

    // Like a Geiger counter for your car: slow and faint when it is off to the side, quick as you close in, and a
    // calm double beat while you are on it.
    LaunchedEffect(vm.settings.touchGuide, mode, vm.here.place) {
        if (!vm.settings.touchGuide || mode != Mode.RETURN || vm.here.place != Place.MAIN) return@LaunchedEffect
        while (true) {
            val now = vm.guidance
            val sure = now != null && !now.arrived && (now.confidence == Confidence.SOLID || now.confidence == Confidence.ROUGH)
            val off = kotlin.math.abs(Geo.delta(0f, motion.look.angle))
            when {
                !sure -> kotlinx.coroutines.delay(600)
                motion.aligned -> { Touch.detent(view); kotlinx.coroutines.delay(110); Touch.detent(view); kotlinx.coroutines.delay(950) }
                off < 100 -> { Touch.detent(view); kotlinx.coroutines.delay((130 + off * 7).toLong()) }
                else -> kotlinx.coroutines.delay(300)
            }
        }
    }

    val at = remember { Place2D() }
    val backdrop = rememberBackdrop(motion)
    var slot by remember { mutableStateOf(Rect.Zero) }
    var root by remember { mutableStateOf(Rect.Zero) }
    // Moves everything by a pixel or two each minute. Nobody sees it, and an OLED panel wears evenly.
    val minute = (vm.elapsedNow / 60_000).toInt()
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
                        Head(vm, spot)
                        Spacer(Modifier.weight(1f))
                        Island(vm, mode, spot)
                        Spacer(Modifier.height(10.dp))
                        Number(vm, motion, mode, head, 72)
                        Spacer(Modifier.weight(1.2f))
                    }
                    Sight(vm, motion, mode, Modifier.width(minOf(h, w * .37f)).fillMaxHeight(), hole)
                    Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.Center) { Dock(vm, mode, spot, onPark, onAllow, onPhoto, small = false, max = h) }
                } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Head(vm, spot)
                    Spacer(Modifier.height(if (small) 2.dp else 8.dp))
                    Island(vm, mode, spot)
                    Sight(vm, motion, mode, Modifier.fillMaxWidth().weight(1f), hole)
                    Number(vm, motion, mode, head, if (small) 60 else 88)
                    Spacer(Modifier.height(if (small) 6.dp else 14.dp))
                    Dock(vm, mode, spot, onPark, onAllow, onPhoto, small, max = h * .46f)
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun headline(vm: WaybackModel, motion: Motion, mode: Mode, spot: Spot?): Headline = when (mode) {
    Mode.RETURN -> Headlines.pick(vm.guidance, null, spot!!.garage.entries(), vm.settings.units, motion.metres.toDouble())
    Mode.EMPTY -> Headlines.pick(null, vm.fix?.accuracy, emptyList(), vm.settings.units, null)
    Mode.RECORDING -> Headlines.pick(null, spot?.error?.takeIf { spot.hasPosition }, emptyList(), vm.settings.units, null).copy(label = if (spot?.hasPosition == true) "Saved to within" else "No position yet")
}

@Composable
private fun Head(vm: WaybackModel, spot: Spot?) = Row(Modifier.fillMaxWidth().height(54.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    Wordmark(parked = spot != null, Modifier.padding(start = 4.dp))
    Spacer(Modifier.weight(1f))
    if (spot != null && vm.torch.fitted) Round(Icon.TORCH, if (vm.torch.on) "Torch, on" else "Torch", { vm.torch.toggle() }, lit = vm.torch.on)
    Round(Icon.LOG, "Parking log", { vm.open(Place.LOG) })
    Round(Icon.SETTINGS, "Settings", { vm.open(Place.SETTINGS) })
}

/** One capsule for everything the app has to tell you about itself. It stretches to fit what it says. */
@Composable
private fun Island(vm: WaybackModel, mode: Mode, spot: Spot?) {
    val still = LocalStill.current
    val alert = vm.guidance?.takeIf { mode == Mode.RETURN }?.let { Voice.alert(it, vm.settings.units, vm.fix?.ageMs(vm.elapsedNow), vm.strides) }
    val left = spot?.remindAt?.minus(vm.wallNow)
    val here = mode == Mode.RETURN && vm.guidance?.arrived == true
    val sensor = mode == Mode.RETURN && Voice.isSensor(vm.guidance?.reason) || mode == Mode.EMPTY && vm.heading.state == CompassState.UNCALIBRATED
    val text = when {
        mode == Mode.EMPTY && vm.heading.state == CompassState.UNCALIBRATED -> "Compass needs calibration"
        mode == Mode.EMPTY -> if (vm.gps == GpsState.SEARCHING) "Finding you" else "GPS ${Voice.gps(vm.gps).lowercase()}"
        mode == Mode.RECORDING -> if (vm.capture?.running == true) "Recording" else if (spot!!.hasPosition) "Saved" else "Notes only"
        alert != null -> alert.title
        here -> "Arrived"
        left != null && left < 15 * 60_000 -> if (left > 0) "Parking ends in ${Readout.age(left + 59_000).calm()}" else "Parking ran out"
        else -> "Parked ${Readout.clock(vm.wallNow - spot!!.created).removePrefix("T+").removePrefix("00:")}"
    }
    val trouble = alert?.grave == true || left != null && left < 15 * 60_000 || mode == Mode.EMPTY && (vm.gps !in listOf(GpsState.LIVE, GpsState.SEARCHING) || vm.heading.state == CompassState.UNCALIBRATED)
    val done = mode == Mode.RECORDING && vm.capture?.running == false
    Glass(Modifier.animateContentSize(if (still) snap() else spring(.72f, 380f)), corner = 19.dp) {
        Row(Modifier.heightIn(min = 38.dp).padding(horizontal = 15.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (trouble && sensor) Glyph(Icon.COMPASS, Ink.fault, 18.dp)
            else if (trouble) Glyph(Icon.WARN, Ink.unsure, 18.dp)
            else if (here) Glyph(Icon.CHECK, Ink.good, 18.dp)
            else if (done) Glyph(Icon.CHECK, Ink.white, 18.dp)
            else Box(Modifier.size(7.dp).background(if (mode == Mode.EMPTY) Ink.soft else Ink.accent, CircleShape))
            Spacer(Modifier.width(8.dp))
            // The ticking clock would be read out every second, so only trouble is announced.
            Say(text, Modifier.semantics { if (trouble) liveRegion = LiveRegionMode.Polite }, size = 14, weight = 600, lines = 2)
        }
    }
}

/** Empty room the dial is drawn into. Carries its spoken description. */
@Composable
private fun Sight(vm: WaybackModel, motion: Motion, mode: Mode, modifier: Modifier, hole: Modifier) {
    val g = vm.guidance
    val spoken = when {
        mode == Mode.EMPTY -> "No car parked"
        mode == Mode.RECORDING -> "Car recorded here"
        g == null || g.bearing == null -> "No direction. Use the garage details."
        g.arrived -> "You are at the saved position"
        g.confidence == Confidence.NONE -> "No compass. The car is ${Geo.cardinal(g.bearing)} of you."
        g.confidence == Confidence.GHOST -> "Direction unreliable"
        else -> "Car: ${SECTORS[motion.sector]}"
    }
    val show = { vm.open(Place.INSTRUMENTS) }
    BoxWithConstraints(
        modifier.then(hole).pointerInput(Unit) { detectTapGestures { show() } }.clearAndSetSemantics {
            contentDescription = spoken; liveRegion = LiveRegionMode.Polite
            onClick("Open the instruments") { show(); true }
        },
    ) { if (g?.arrived != true && vm.settings.detail != com.leanderdlima.wayback.data.Detail.MINIMAL && minOf(maxWidth, maxHeight) > 250.dp) Corners({ Voice.corners(vm, motion, mode == Mode.RETURN) }) }
}

private val SECTORS = listOf("Straight ahead", "Half right", "Right", "Behind, right", "Behind you", "Behind, left", "Left", "Half left")

/** The one number, and under it what to do about it. */
@Composable
private fun Number(vm: WaybackModel, motion: Motion, mode: Mode, head: Headline, size: Int) {
    val g = vm.guidance
    val shown = (size / LocalDensity.current.fontScale.coerceAtLeast(1f)).toInt() // already huge, so large type leaves it alone
    val sure = mode == Mode.RETURN && g != null && !g.arrived && (g.confidence == Confidence.SOLID || g.confidence == Confidence.ROUGH)
    val order = when {
        mode == Mode.RETURN && g?.arrived == true -> "You're probably at your car"
        sure -> if (motion.still) SECTORS[motion.sector] else motion.turn
        // The line is always there, so the dial never jumps when a signal comes and goes.
        mode == Mode.RETURN -> if (head.label in listOf("LEVEL", "ZONE", "PILLAR", "SLOT", "ROW")) "Go by the ${head.label.lowercase()}" else "Not sure of the way"
        else -> null
    }
    val alert = g?.takeIf { mode == Mode.RETURN }?.let { Voice.alert(it, vm.settings.units, vm.fix?.ageMs(vm.elapsedNow), vm.strides) }
    val c = vm.capture
    val line = when (mode) {
        Mode.EMPTY -> vm.notice ?: Voice.idle(vm.gps, vm.fix?.accuracy, vm.settings.units)
        Mode.RECORDING -> Voice.capture(c!!.phase, vm.gps, c.steps >= CapturePolicy.WALKED_OFF, vm.active?.hasPosition == true, (vm.active?.accuracy ?: 0f) > 20f)
        Mode.RETURN -> {
            // A different floor is worth more than any remark, and most of all when GPS has gone.
            val floor = Voice.height(vm.aboveCar, vm.settings.units) ?: if (vm.aboveCar == null) Voice.moved(vm.sinceOpening, vm.settings.units) else null
            vm.notice ?: if (floor == null) alert?.detail ?: g?.let { Voice.guide(it, motion.aligned, vm.settings.units) }.orEmpty() else if (alert?.grave == true) "${alert.detail} $floor" else floor
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val signs = vm.active?.garage?.signs().orEmpty()
        val there = mode == Mode.RETURN && g?.arrived == true
        if (there && signs.isNotEmpty()) {
            Say("Look for", size = 14, weight = 500, color = Ink.faint)
            Sign(signs, Modifier.padding(top = 8.dp, bottom = 12.dp), big = true)
        } else {
            Say(head.label.named(), size = 14, weight = 500, color = Ink.faint)
            Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "${head.label.named()} ${head.value} ${head.unit.calm()}" }) {
                Rolling(head.value, sans(shown, 600))
                if (head.unit.isNotEmpty()) BasicText(head.unit.calm(), Modifier.align(Alignment.Bottom).padding(start = (shown * .07f).dp, bottom = (shown * .115f).dp).clearAndSetSemantics {}, sans((shown * .36f).toInt(), 600, Ink.faint, tight = true), softWrap = false)
            }
        }
        if (order != null) Say(order, Modifier.padding(top = 2.dp), size = 21, weight = 600, color = if (g?.arrived == true) Ink.good else if (motion.aligned) Ink.accentText else Ink.white, lines = 1)
        Box(Modifier.heightIn(min = if (order == null) 40.dp else 22.dp), contentAlignment = Alignment.Center) {
            AnimatedContent(line, transitionSpec = { fadeIn(tween(260, 90)) togetherWith fadeOut(tween(140)) using SizeTransform(clip = false) }, label = "line") {
                Say(it, Modifier.fillMaxWidth().padding(horizontal = 18.dp), size = 14, color = Ink.soft, align = TextAlign.Center, lines = 3)
            }
        }
        if (vm.settings.detail == com.leanderdlima.wayback.data.Detail.FULL) Voice.raw(vm).takeIf { it.isNotEmpty() }?.let { Say(it, Modifier.padding(top = 4.dp), size = 12, color = Ink.faint, align = TextAlign.Center, lines = 2) }
    }
}

/** The glass at the bottom. Its contents, and its height, follow what you are doing. */
@Composable
private fun Dock(vm: WaybackModel, mode: Mode, spot: Spot?, onPark: () -> Unit, onAllow: () -> Unit, onPhoto: (Long) -> Unit, small: Boolean, max: Dp) {
    val still = LocalStill.current
    Glass(Modifier.fillMaxWidth(), corner = 34.dp) {
        AnimatedContent(
            mode, Modifier.fillMaxWidth(), transitionSpec = {
                if (still) fadeIn(snap()) togetherWith fadeOut(snap())
                else (fadeIn(tween(240, 70)) + scaleIn(spring(.8f, 380f), .94f)) togetherWith (fadeOut(tween(110)) + scaleOut(tween(150), .97f)) using SizeTransform(clip = false) { _, _ -> spring(.8f, 360f) }
            }, label = "dock",
        ) { m ->
            Column(Modifier.fillMaxWidth().heightIn(max = max).verticalScroll(rememberScrollState()).padding(vertical = 14.dp), Arrangement.spacedBy(12.dp)) {
                val s = spot ?: vm.spots.firstOrNull()
                when {
                    m == Mode.EMPTY -> Empty(vm, onPark, small)
                    s == null -> Unit // on its way out
                    m == Mode.RECORDING -> Recording(vm, s, onAllow, onPhoto)
                    else -> Return(vm, s, onPark, onAllow, small)
                }
            }
        }
    }
}

private val side = Modifier.padding(horizontal = 14.dp)

@Composable
private fun Empty(vm: WaybackModel, onPark: () -> Unit, small: Boolean) {
    val f = vm.fix
    if (!small) Row(side.fillMaxWidth().press(label = "Open Plus Code", depth = .98f) { vm.open(Place.CODE) }.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Say("You are here", size = 13, color = Ink.faint)
            if (f != null) CodeText(PlusCode.encode(f.lat, f.lon), f.accuracy, size = 20) else Say("Waiting for a position", size = 17, weight = 500, color = Ink.soft)
        }
        Glyph(Icon.NEXT, Ink.faint, 20.dp)
    }
    Pill("Park", onPark, side.fillMaxWidth(), Tone.ACCENT, 64.dp)
    // A closed record can be reopened for a while, so a stray tap on Found it costs nothing.
    val last = vm.spots.firstOrNull { it.foundAt != null && vm.wallNow - it.foundAt < 10 * 60_000 }
    if (last != null) Pill("Bring back ${last.serial}", { vm.setDestination(last.id) }, side.fillMaxWidth(), icon = Icon.UNDO, height = 46.dp)
}

@Composable
private fun Recording(vm: WaybackModel, s: Spot, onAllow: () -> Unit, onPhoto: (Long) -> Unit) {
    val site = vm.sites.firstOrNull { it.id == s.site }
    val known = site?.levelList().orEmpty()
    Say(if (site != null) site.name else "Which level?", side.padding(horizontal = 6.dp), size = 15, weight = 600)
    Chips(known.ifEmpty { LEVELS }, s.garage.level, "Level", middle = known.isEmpty(), edge = 14.dp) { vm.edit(s.id, s.garage.copy(level = it)) }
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

/** The parking record: its number and time, where it is, what you noted, and how it ends. */
@Composable
private fun Return(vm: WaybackModel, s: Spot, onPark: () -> Unit, onAllow: () -> Unit, small: Boolean) {
    val g = vm.guidance
    val here = g?.arrived == true
    val site = vm.sites.firstOrNull { it.id == s.site }
    val signs = s.garage.signs()
    val roomy = LocalDensity.current.fontScale < 1.25f
    var ending by remember(s.id) { mutableStateOf(false) }
    LaunchedEffect(ending) { if (ending) { kotlinx.coroutines.delay(8_000); ending = false } }
    val edit = Modifier.press(label = "Edit garage details", depth = .985f) { vm.open(Place.NOTES, s.id) }

    Column(side.fillMaxWidth().then(edit)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Say(listOfNotNull(s.serial, site?.name, parkedAt(s.created, vm.wallNow)).joinToString("  ·  "), Modifier.weight(1f, fill = false), size = 13, weight = 500, color = Ink.soft, lines = 1)
            if (s.hasPosition && roomy) CodeText(s.code!!, s.error, Modifier.padding(start = 12.dp).press(label = "Open Plus Code", depth = .95f) { vm.open(Place.CODE, s.id) }, 13, Ink.faint)
        }
        // At the car the sign is the main thing on screen, up where the distance was.
        if (signs.isNotEmpty() && !here) Sign(signs, Modifier.padding(top = 10.dp))
        else if (signs.isEmpty()) Row(Modifier.padding(start = 6.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Say("Add the level", size = 17, weight = 600); Say("In case GPS can't help you later", size = 14, color = Ink.faint) }
            Glyph(Icon.NEXT, Ink.faint, 20.dp)
        }
        val notes = listOfNotNull(s.garage.entrance.takeIf { it.isNotBlank() }?.let { "${it.named()} entrance" }, s.garage.notes.takeIf { it.isNotBlank() }).joinToString(". ")
        if (s.photo != null && here) Photo(vm.photos, s.photo, 900, Modifier.padding(top = 10.dp).fillMaxWidth().height(if (small) 90.dp else 130.dp).press(depth = .98f, label = "See the photo") { vm.open(Place.PHOTO, s.id) }.semantics { contentDescription = "Photo of the spot" }.clip(RoundedCornerShape(19.dp)))
        // The question takes this line's place, so the card keeps its size and the dial does not jump.
        if (!ending && !(small && s.photo == null) && (notes.isNotEmpty() || s.photo != null && !here)) Row(Modifier.fillMaxWidth().padding(start = 6.dp, top = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Say(notes, Modifier.weight(1f), size = 14, color = Ink.soft, lines = 2)
            if (s.photo != null && !here) Photo(vm.photos, s.photo, 300, Modifier.padding(start = 10.dp).size(52.dp).press(depth = .9f, label = "See the photo") { vm.open(Place.PHOTO, s.id) }.semantics { contentDescription = "Photo of the spot" }.clip(RoundedCornerShape(15.dp)))
        }
    }
    if (g?.reason == Reason.NO_PERMISSION || g?.reason == Reason.APPROXIMATE) Pill("Allow precise location", onAllow, side.fillMaxWidth(), height = 46.dp)
    AnimatedContent(if (here) 2 else if (ending) 1 else 0, side.fillMaxWidth(), transitionSpec = { fadeIn(tween(180, 60)) togetherWith fadeOut(tween(90)) using SizeTransform(clip = false) }, label = "ending") { step ->
        when (step) {
            2 -> Pill("That's my car", vm::found, Modifier.fillMaxWidth(), Tone.ACCENT, 60.dp)
            // Far from the car, or not sure where you are, one stray tap should not lose it.
            1 -> Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                val far = g?.distance?.takeIf { g.gps == GpsState.LIVE || g.gps == GpsState.WEAK }?.let { Readout.distance(it, g.margin ?: 0f, vm.settings.units).toString().calm() }
                Say(if (far != null) "The car is still about ${far.removePrefix("~")} away. Close ${s.serial}?" else "Close ${s.serial}?", Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, size = 15, weight = 500, align = TextAlign.Center)
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Pill("Keep it", { ending = false }, Modifier.weight(1f), height = 56.dp)
                    Pill("Yes, I found it", vm::found, Modifier.weight(1.5f), Tone.WHITE, 56.dp)
                }
            }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Pill("Found it", { ending = true }, Modifier.weight(if (roomy) 1.7f else 1.05f), Tone.WHITE, 56.dp)
                HoldPill("Park again", onPark, Modifier.weight(1f), holding = "Hold", height = 56.dp)
            }
        }
    }
}

private fun parkedAt(at: Long, now: Long): String {
    val c = java.util.Calendar.getInstance().apply { timeInMillis = at }
    val n = java.util.Calendar.getInstance().apply { timeInMillis = now }
    val same = c[java.util.Calendar.YEAR] == n[java.util.Calendar.YEAR] && c[java.util.Calendar.DAY_OF_YEAR] == n[java.util.Calendar.DAY_OF_YEAR]
    return java.text.SimpleDateFormat(if (same) "HH:mm" else "d MMM, HH:mm", java.util.Locale.US).format(java.util.Date(at))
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
