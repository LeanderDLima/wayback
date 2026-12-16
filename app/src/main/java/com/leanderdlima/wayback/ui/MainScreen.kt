package com.leanderdlima.wayback.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
import com.leanderdlima.wayback.data.North
import com.leanderdlima.wayback.data.Source
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.pixel.Instrument
import com.leanderdlima.wayback.pixel.Motion
import com.leanderdlima.wayback.pixel.Pivot
import com.leanderdlima.wayback.pixel.glass

/** What the one screen is doing right now. */
private enum class Mode { EMPTY, RECORDING, RETURN }

/** Room for the graduations and the numbers behind them, in cells. */
private const val BAND = 17

@Composable
fun MainScreen(vm: WaybackModel, motion: Motion, onPark: () -> Unit, onAllow: () -> Unit) {
    val spot = vm.active
    val mode = when { spot == null -> Mode.EMPTY; vm.capture?.spotId == spot.id -> Mode.RECORDING; else -> Mode.RETURN }
    val view = LocalView.current
    val g = vm.guidance

    DisposableEffect(view, vm.busy) { view.keepScreenOn = vm.busy; onDispose { view.keepScreenOn = false } }
    // One click when the arrow meets the mark, like a detent. A firmer one when a position locks or you arrive.
    LaunchedEffect(motion.aligned) { if (motion.aligned) Touch.detent(view) }
    LaunchedEffect(g?.arrived) { if (g?.arrived == true && mode == Mode.RETURN) Touch.confirm(view) }
    LaunchedEffect(vm.capture?.phase) { if (vm.capture?.phase == Capture.Phase.LOCKED) Touch.confirm(view) }
    // Walked away without pressing anything: that is an answer too.
    // Picking a level starts the wait again, so the buttons never vanish from under a thumb.
    LaunchedEffect(vm.capture, spot?.garage) { vm.capture?.let { if (!it.running && it.steps >= CapturePolicy.WALKED_OFF) { kotlinx.coroutines.delay(15_000); vm.settle() } } }

    val density = LocalDensity.current
    val cell = with(density) { cellPx(density.density).toDp() }
    val pivot = remember { Pivot() }
    var glass by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val sight = Modifier.onGloballyPositioned { c ->
        val top = glass?.boundsInRoot()?.topLeft ?: return@onGloballyPositioned
        val r = c.boundsInRoot().translate(-top.x, -top.y)
        if (r != pivot.rect) { pivot.rect = r; motion.poke(); motion.redraw() }
    }
    // Moves everything by a pixel or two each minute. Nobody sees it, and an OLED panel wears evenly.
    val minute = (vm.elapsedNow / 60_000).toInt()
    val drift = if (mode == Mode.RETURN) listOf(0 to 0, 1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0, -1 to -1, 0 to -1)[minute % 8] else 0 to 0

    BoxWithConstraints(
        Modifier.fillMaxSize().offset(drift.first.dp, drift.second.dp).padding(3.dp)
            .onGloballyPositioned { glass = it }.glass(motion, pivot).padding(horizontal = cell * BAND).padding(bottom = cell * (BAND - 1))
    ) {
        val w = maxWidth
        val h = maxHeight
        val scale = density.fontScale.coerceAtLeast(1f)
        val head = headline(vm, motion, mode, spot)
        when {
            w > h -> Row(Modifier.fillMaxSize().padding(top = cell * (BAND - 1))) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Head(vm, spot, compact = true)
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.Center) {
                        Status(vm, mode, spot)
                        Alert(vm, mode, onAllow)
                        Reading(vm, motion, mode, head, 3, stacked = true)
                    }
                    Says(vm, motion, mode)
                }
                Sight(vm, motion, mode, Modifier.padding(horizontal = 14.dp).width(minOf(h, w * .33f)).fillMaxHeight().padding(top = cell * 9), sight)
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) { Wall(vm, mode, spot, head); Where(vm, mode, spot) }
                    Keys(vm, mode, spot, onPark, 52)
                }
            }
            h / scale < 600.dp -> Column(Modifier.fillMaxSize().padding(top = cell * Instrument.TOP_BAND)) {
                // Short phone or very large type: the instrument keeps a fixed size and the rest scrolls under it.
                Head(vm, spot)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                    Status(vm, mode, spot)
                    Alert(vm, mode, onAllow)
                    Reading(vm, motion, mode, head, 2)
                    // No room for both at once, so whichever can be trusted more comes first.
                    val wallFirst = mode == Mode.RETURN && vm.gps != GpsState.LIVE
                    if (wallFirst) Wall(vm, mode, spot, head)
                    Sight(vm, motion, mode, Modifier.fillMaxWidth().height((h * .34f).coerceAtLeast(150.dp)), sight)
                    if (!wallFirst) Wall(vm, mode, spot, head)
                    Where(vm, mode, spot)
                }
                Says(vm, motion, mode)
                Keys(vm, mode, spot, onPark, 56)
            }
            else -> Column(Modifier.fillMaxSize().padding(top = cell * Instrument.TOP_BAND)) {
                Head(vm, spot)
                Status(vm, mode, spot)
                Alert(vm, mode, onAllow)
                Reading(vm, motion, mode, head, 3)
                Sight(vm, motion, mode, Modifier.fillMaxWidth().weight(1f), sight)
                Spacer(Modifier.height(8.dp))
                Says(vm, motion, mode)
                Spacer(Modifier.height(12.dp))
                Wall(vm, mode, spot, head)
                Spacer(Modifier.height(12.dp))
                Where(vm, mode, spot)
                Keys(vm, mode, spot, onPark, if (mode == Mode.RETURN) 52 else 68)
            }
        }
    }
}

@Composable
private fun headline(vm: WaybackModel, motion: Motion, mode: Mode, spot: Spot?): Headline = when (mode) {
    Mode.RETURN -> Headlines.pick(vm.guidance, null, spot!!.garage.entries(), vm.settings.units, motion.metres.toDouble())
    Mode.EMPTY -> Headlines.pick(null, vm.fix?.accuracy, emptyList(), vm.settings.units, null)
    Mode.RECORDING -> Headlines.pick(null, spot?.error?.takeIf { spot.hasPosition }, emptyList(), vm.settings.units, null).copy(label = if (spot?.hasPosition == true) "SAVED TO WITHIN" else "NO POSITION YET")
}

@Composable
private fun Head(vm: WaybackModel, spot: Spot?, compact: Boolean = false) = Row(Modifier.fillMaxWidth().height(if (compact) 34.dp else 40.dp), verticalAlignment = Alignment.CenterVertically) {
    Wordmark(parked = spot != null)
    Spacer(Modifier.weight(1f))
    HeadIcon(Glyphs.stack, "Parking log") { vm.open(Place.LOG) }
    HeadIcon(Glyphs.dials, "Settings") { vm.open(Place.SETTINGS) }
}

@Composable
private fun HeadIcon(glyph: Glyph, name: String, onClick: () -> Unit) {
    val view = LocalView.current
    Box(
        Modifier.width(40.dp).fillMaxHeight()
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { Touch.down(view); onClick() }
            .semantics { contentDescription = name },
        contentAlignment = Alignment.CenterEnd,
    ) { GlyphIcon(glyph, pal.ink) }
}

/** One quiet line: which record, how long. Or, with nothing parked, whether the hardware is awake. */
@Composable
private fun Status(vm: WaybackModel, mode: Mode, spot: Spot?) = Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    when (mode) {
        Mode.EMPTY -> {
            Pair("GPS", Voice.gps(vm.gps), vm.gps != GpsState.LIVE && vm.gps != GpsState.SEARCHING)
            Spacer(Modifier.weight(1f))
            Pair("COMPASS", Voice.compass(vm.heading.state), vm.heading.state == CompassState.UNCALIBRATED || vm.heading.state == CompassState.INTERFERENCE)
        }
        else -> {
            Tag(spot!!.serial, fill = pal.signal, on = pal.onSignal)
            Spacer(Modifier.width(8.dp))
            Label(if (spot.source == Source.CODE) "FROM A CODE" else "PARKED", Modifier.weight(1f))
            if (mode == Mode.RECORDING) {
                val view = LocalView.current
                Box(Modifier.clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { Touch.down(view); vm.discardCapture() }.padding(vertical = 6.dp)) { Label("UNDO", color = pal.ink) }
            } else BasicText(Readout.clock(vm.wallNow - spot.created), Modifier.semantics { contentDescription = "Parked for ${Readout.age(vm.wallNow - spot.created)}" }, mono(12, pal.ink, 600))
        }
    }
}

@Composable
private fun Pair(name: String, value: String, alarm: Boolean) = Row(Modifier.semantics(mergeDescendants = true) {}) {
    Label("$name ")
    Label(value, color = if (alarm) pal.signal else pal.ink)
}

@Composable
private fun Alert(vm: WaybackModel, mode: Mode, onAllow: () -> Unit) {
    val g = vm.guidance
    val now = if (mode != Mode.RETURN || g == null) null else Voice.alert(g, vm.settings.units, vm.fix?.ageMs(vm.elapsedNow), vm.strides)
    var last by remember { mutableStateOf(now) }
    if (now != null) last = now
    AnimatedVisibility(now != null, enter = expandVertically(tween(160)), exit = shrinkVertically(tween(160))) {
        val a = last ?: return@AnimatedVisibility
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).height(IntrinsicSize.Min)) {
            if (a.grave) { Hazard(Modifier.width(10.dp).fillMaxHeight()); Spacer(Modifier.width(10.dp)) }
            // Only the title is announced: the detail changes with every step and fix.
            Column(Modifier.weight(1f)) {
                BasicText(a.title, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, mono(12, if (a.grave) pal.signal else pal.ink, 600))
                Body(a.detail, size = 13, color = pal.ink)
            }
            if (g?.reason == Reason.NO_PERMISSION || g?.reason == Reason.APPROXIMATE) {
                Spacer(Modifier.width(10.dp))
                Key("ALLOW", onAllow, Modifier.width(74.dp), height = 36.dp)
            }
        }
    }
}

/** The one big reading, and beside it what to do about it. */
@Composable
private fun Reading(vm: WaybackModel, motion: Motion, mode: Mode, head: Headline, cells: Int, stacked: Boolean = false) {
    val g = vm.guidance
    // Four characters fill the row, so the instruction moves underneath.
    val below = stacked || head.value.length > 3
    @Composable fun number(modifier: Modifier) {
        Column(modifier.semantics(mergeDescendants = true) {}) {
            Label(head.label, Modifier.padding(bottom = 4.dp))
            Row {
                BasicText(head.value, Modifier.alignByBaseline(), cellType(if (head.value.length > 5) 2 else cells, pal.ink), softWrap = false)
                if (head.unit.isNotEmpty()) BasicText(head.unit, Modifier.alignByBaseline().padding(start = 8.dp), cellType(1, pal.muted), softWrap = false)
            }
        }
    }
    @Composable fun order(end: Boolean) {
        if (mode != Mode.RETURN || g == null) return
        val offset = if (vm.settings.north == North.MAGNETIC) vm.declination ?: 0f else 0f
        val car = g.bearing?.let { "CAR ${Geo.degrees(it - offset)}° ${Geo.cardinal(it - offset)}" }
        val say: @Composable () -> Unit = {
            when {
                g.arrived -> Body("Look around.", size = 19, weight = 600)
                g.confidence == Confidence.SOLID || g.confidence == Confidence.ROUGH -> {
                    val words = if (motion.still) SECTORS[motion.sector] else motion.turn.lowercase().replaceFirstChar { it.uppercase() }
                    BasicText(words, Modifier.semantics { contentDescription = "Turn: $words" }, sans(19, 600, if (motion.aligned) pal.signal else pal.ink), maxLines = 1)
                }
            }
        }
        if (end) Column(Modifier.padding(bottom = 2.dp), horizontalAlignment = Alignment.End) { say(); car?.let { Label(it) } }
        else Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween, Alignment.Bottom) { say(); car?.let { Label(it) } }
    }
    if (below) Column { number(Modifier); order(end = false) }
    else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) { number(Modifier.weight(1f)); order(end = true) }
}

private val SECTORS = listOf("Ahead", "Half right", "Right", "Behind, right", "Behind", "Behind, left", "Left", "Half left")

/** Empty space the instrument draws the arrow or the bay into, with the two error readings at its feet. */
@Composable
private fun Sight(vm: WaybackModel, motion: Motion, mode: Mode, modifier: Modifier, sight: Modifier) {
    val g = vm.guidance
    val spoken = when {
        mode == Mode.EMPTY -> "Empty parking bay"
        mode == Mode.RECORDING -> "Car recorded here"
        g == null || g.bearing == null -> "No direction. Use the garage details."
        g.arrived -> "You are at the saved position"
        g.confidence == Confidence.NONE -> "No compass. The car is at ${Geo.degrees(g.bearing)} degrees, ${Geo.cardinal(g.bearing)}"
        g.confidence == Confidence.GHOST -> "Direction unreliable"
        else -> "Car: ${SECTORS[motion.sector]}"
    }
    Box(modifier) {
        Box(Modifier.fillMaxSize().padding(vertical = 8.dp).then(sight).clearAndSetSemantics { contentDescription = spoken; liveRegion = LiveRegionMode.Polite })
        if (mode == Mode.RETURN) {
            Column(Modifier.align(Alignment.BottomStart).semantics(mergeDescendants = true) {}) {
                Label("GPS")
                Label(vm.fix?.let { Readout.error(it.accuracy, vm.settings.units) } ?: "---", color = pal.ink)
                Label(Voice.gps(vm.gps), color = if (vm.gps == GpsState.LIVE || vm.gps == GpsState.SEARCHING) pal.muted else pal.signal)
            }
            Column(Modifier.align(Alignment.BottomEnd).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.End) {
                val c = g?.compass ?: vm.heading.state
                Label(if (vm.settings.north == North.TRUE) "TRUE N" else "MAG N")
                Label(vm.heading.errorDeg?.takeIf { c == CompassState.OK }?.let { "±${it.toInt()}°" } ?: " ", color = pal.ink)
                Label(Voice.compass(c), color = if (c == CompassState.OK || c == CompassState.WAITING) pal.muted else pal.signal)
            }
        }
    }
}

@Composable
private fun Says(vm: WaybackModel, motion: Motion, mode: Mode) {
    val c = vm.capture
    Console(
        when (mode) {
            Mode.EMPTY -> vm.notice ?: Voice.idle(vm.spots.size, vm.gps)
            Mode.RECORDING -> Voice.capture(c!!.phase, vm.gps, c.steps >= CapturePolicy.WALKED_OFF, vm.active?.hasPosition == true)
            Mode.RETURN -> vm.guidance?.let { Voice.console(it, motion.aligned) }.orEmpty()
        },
        color = if (mode == Mode.RECORDING) pal.ink else pal.muted,
    )
}

/** Garage details. While parking, the level is one tap away right here. */
@Composable
private fun Wall(vm: WaybackModel, mode: Mode, spot: Spot?, head: Headline) {
    if (spot == null) return
    val site = vm.sites.firstOrNull { it.id == spot.site }
    if (mode == Mode.RECORDING) {
        val view = LocalView.current
        Column {
            Chips(site?.levelList().orEmpty().ifEmpty { LEVELS }, spot.garage.level, "LEVEL", site?.levelList()?.isNotEmpty() != true) {
                Touch.detent(view); vm.edit(spot.id, spot.garage.copy(level = it))
            }
            if (site != null) Label("${site.name.uppercase()} / YOUR GARAGE", Modifier.padding(top = 8.dp))
            Tight(vm, spot)
        }
        return
    }
    val g = vm.guidance
    val close = g?.distance != null && g.distance < 30 || g?.gps != GpsState.LIVE
    Pillar(spot.garage, big = close, place = site?.name?.uppercase(), hide = head.label, onEdit = { vm.open(Place.NOTES, spot.id) })
    if (spot.remindAt != null) {
        val left = spot.remindAt - vm.wallNow
        Label(if (left > 0) "TIME LEFT ${Readout.age(left + 59_000)}" else "PARKING RAN OUT ${Readout.age(-left)} AGO", Modifier.padding(top = 8.dp), color = if (left < 15 * 60_000) pal.signal else pal.muted)
    }
}

/** Height check, shown only when both heights are known and it is close. */
@Composable
fun Tight(vm: WaybackModel, spot: Spot) {
    val v = vm.vehicles.firstOrNull { it.id == spot.vehicle }
    val s = vm.sites.firstOrNull { it.id == spot.site }
    val gap = Clearance.check(v, s) ?: return
    if (gap > 15) return
    Row(Modifier.padding(top = 10.dp).height(IntrinsicSize.Min)) {
        Hazard(Modifier.width(10.dp).fillMaxHeight())
        Spacer(Modifier.width(10.dp))
        Body("${s!!.name} is ${Clearance.metres(s.clearanceCm!!).lowercase()}. ${v!!.name} is ${Clearance.metres(v.heightCm!!).lowercase()}. " + if (gap <= 0) "It does not fit." else "That leaves $gap cm.", size = 13)
    }
}

/** The address of this spot on Earth, in eleven or twelve characters. */
@Composable
private fun Where(vm: WaybackModel, mode: Mode, spot: Spot?) {
    val lat = if (mode == Mode.EMPTY) vm.fix?.lat else spot?.lat
    val lon = if (mode == Mode.EMPTY) vm.fix?.lon else spot?.lon
    val acc = if (mode == Mode.EMPTY) vm.fix?.accuracy else spot?.error
    val view = LocalView.current
    Column(
        Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Open Plus Code", role = Role.Button) {
            Touch.down(view); vm.open(Place.CODE, spot?.id ?: 0)
        },
    ) {
        Label(if (mode == Mode.EMPTY) "YOU ARE HERE" else "CAR'S PLUS CODE")
        if (lat != null && lon != null) {
            CodeStrip(PlusCode.encode(lat, lon), acc, size = if (mode == Mode.EMPTY) 28 else 22)
            if (mode == Mode.EMPTY) Label("${Readout.lat(lat)}  ${Readout.lon(lon)}")
        } else BasicText("----+--", style = mono(22, pal.muted, 600))
    }
}

@Composable
private fun Keys(vm: WaybackModel, mode: Mode, spot: Spot?, onPark: () -> Unit, height: Int) = Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
    val side = Arrangement.spacedBy(10.dp)
    when (mode) {
        Mode.EMPTY -> {
            Key("Park", onPark, Modifier.fillMaxWidth(), loud = true, height = height.dp, code = "RECORD")
            // A closed record can be reopened for a while, so a stray tap on CAR FOUND costs nothing.
            val last = vm.spots.firstOrNull { it.foundAt != null && vm.wallNow - it.foundAt < 10 * 60_000 }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = side) {
                Key("GO TO A CODE", { vm.open(Place.CODE) }, Modifier.weight(1f), height = 40.dp)
                if (last != null) Key("REOPEN ${last.serial}", { vm.setDestination(last.id) }, Modifier.weight(1f), height = 40.dp)
            }
        }
        Mode.RECORDING -> Row(horizontalArrangement = side) {
            Key("MORE DETAILS", { vm.open(Place.NOTES, spot!!.id) }, Modifier.weight(1f), height = height.dp)
            Key("Done", vm::settle, Modifier.weight(1f), loud = true, height = height.dp)
        }
        Mode.RETURN -> if (vm.guidance?.arrived == true) Key("That's my car", vm::found, Modifier.fillMaxWidth(), loud = true, height = height.dp, code = "CLOSE ${spot!!.serial}")
        else Row(horizontalArrangement = side) {
            Key("CAR FOUND", vm::found, Modifier.weight(1f), height = height.dp)
            HoldKey("PARK AGAIN", onPark, Modifier.weight(1f), holding = "HOLD TO REPLACE", height = height.dp, quiet = true)
        }
    }
}
