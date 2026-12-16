package com.leanderdlima.wayback.rig

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.Estimator
import com.leanderdlima.wayback.core.Geo
import com.leanderdlima.wayback.core.PlusCode
import com.leanderdlima.wayback.data.Garage
import com.leanderdlima.wayback.data.Site
import com.leanderdlima.wayback.data.Source
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.data.Vehicle
import com.leanderdlima.wayback.dial.Motion
import com.leanderdlima.wayback.ui.Ink
import com.leanderdlima.wayback.ui.Pill
import com.leanderdlima.wayback.ui.Say
import com.leanderdlima.wayback.ui.Segments
import com.leanderdlima.wayback.ui.sans
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Blue, because nothing in WAYBACK itself is blue. You always know which app is talking. */
private val BLUE = Color(0xFF4C8DFF)

@Composable
private fun Label(text: String, modifier: Modifier = Modifier, color: Color = Ink.faint) = Say(text, modifier, size = 13, weight = 500, color = color)

@Composable
private fun Body(text: String, size: Int = 13, color: Color = Ink.soft) = Say(text, size = size, color = color)

@Composable
fun TestBench(vm: WaybackModel, motion: Motion) = Box(Modifier.fillMaxSize()) {
    var open by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(vm) {
        Rig.positions.car = { vm.active?.takeIf { it.hasPosition }?.let { it.lat!! to it.lon!! } }
        Rig.compass.declination = { vm.declination ?: 0f }
    }
    LaunchedEffect(vm.gps) { SimWorld.note("GPS ${vm.gps}") }
    LaunchedEffect(vm.heading.state) { SimWorld.note("COMPASS ${vm.heading.state}") }
    LaunchedEffect(vm.guidance?.confidence, vm.guidance?.reason) { vm.guidance?.let { SimWorld.note("ARROW ${it.confidence} / ${it.reason}") } }
    LaunchedEffect(vm.capture?.phase) { vm.capture?.let { SimWorld.note("CAPTURE ${it.phase}") } }

    if (!open) Tab(Modifier.align(Alignment.CenterEnd)) { open = true }
    else Sheet(vm, motion, tab, { tab = it }, { open = false })
}

@Composable
private fun Tab(modifier: Modifier, onOpen: () -> Unit) {
    var y by rememberSaveable { mutableFloatStateOf(0f) }
    Box(
        modifier.offset { IntOffset(0, y.roundToInt()) }
            .pointerInput(Unit) { detectDragGestures { c, d -> c.consume(); y += d.y } }
            .clip(RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)).background(BLUE).clickable(remember { MutableInteractionSource() }, null, onClick = onOpen)
            .semantics { contentDescription = "Open test bench" }.padding(horizontal = 7.dp, vertical = 14.dp),
    ) { BasicText(if (SimWorld.on) "S\nI\nM" else "D\nE\nV", style = sans(12, 700, Color.Black)) }
}

@Composable
private fun BoxScope.Sheet(vm: WaybackModel, motion: Motion, tab: Int, onTab: (Int) -> Unit, onClose: () -> Unit) {
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 330.dp).clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(Color(0xF20B0D12))
            .pointerInput(Unit) { detectDragGestures { c, _ -> c.consume() } }.padding(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("Test bench", Modifier.weight(1f), color = BLUE)
            Label(if (SimWorld.on) "Simulated" else "Real hardware", color = BLUE)
            Spacer(Modifier.width(12.dp))
            Pill("Hide", onClose, height = 34.dp)
        }
        Spacer(Modifier.height(6.dp))
        Segments(listOf("Walk", "Break", "Place", "Data", "Live", "Speed"), tab, onTab, small = true)
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
            when (tab) { 0 -> Walk(vm); 1 -> Break(vm); 2 -> Places(vm); 3 -> Data(vm); 4 -> Live(vm, motion); else -> Speed(vm, motion) }
        }
    }
}

@Composable private fun Two(a: @Composable (Modifier) -> Unit, b: @Composable (Modifier) -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { a(Modifier.weight(1f)); b(Modifier.weight(1f)) }

/** Moving without leaving the house. */
@Composable
private fun Walk(vm: WaybackModel) {
    Segments(listOf("Real GPS", "Simulated GPS"), if (SimWorld.on) 1 else 0, { Rig.positions.switch(it == 1); vm.refresh() })
    if (!SimWorld.on) { Body("Switch to simulated GPS, then walk around your room. Your compass and steps are real, and each step covers more ground than it should.", size = 13); return }
    Label("Each real step covers. ${SimWorld.steps} steps so far.")
    val sizes = listOf(0, 1, 5, 20)
    Segments(listOf("Off", "1 m", "5 m", "20 m"), sizes.indexOf(SimWorld.stepMetres), { SimWorld.stepMetres = sizes[it] })
    Label("Or walk by itself, where the phone points")
    val paces = listOf(0f, 1.4f, 5f, 15f)
    Segments(listOf("Stand", "Walk", "Run", "Drive"), paces.indexOf(SimWorld.pace), { SimWorld.pace = paces[it]; SimWorld.homing = false })
    Two({ m -> Pill(if (SimWorld.homing) "Stop" else "Walk me to the car", { SimWorld.homing = !SimWorld.homing }, m, height = 40.dp, enabled = vm.active?.hasPosition == true) },
        { m -> Pill("One step", { Rig.compass.fakeStep() }, m, height = 40.dp) })
    Label("Compass")
    Segments(listOf("Real", "By hand", "Spin"), SimWorld.turn.ordinal, { SimWorld.turn = SimWorld.Turn.entries[it] })
    if (SimWorld.turn == SimWorld.Turn.MANUAL) Dialer()
}

@Composable
private fun Dialer() = Box(
    Modifier.fillMaxWidth().height(44.dp).background(BLUE.copy(alpha = .25f), CircleShape)
        .pointerInput(Unit) { detectDragGestures { c, d -> c.consume(); SimWorld.manual = Geo.norm360(SimWorld.manual + d.x * .25f) } }
        .semantics { contentDescription = "Drag sideways to turn" },
    contentAlignment = Alignment.Center,
) { Label("DRAG TO TURN / ${Geo.degrees(SimWorld.manual)}°", color = BLUE) }

/** Everything that goes wrong in a real garage. */
@Composable
private fun Break(vm: WaybackModel) {
    Label("GPS signal" + if (SimWorld.on) "" else " / needs simulated GPS")
    Segments(listOf("±4 m", "±12 m", "±38 m", "Lost"), SimWorld.signal.ordinal, { if (!SimWorld.on) Rig.positions.switch(true); SimWorld.signal = SimWorld.Signal.entries[it]; Rig.positions.now() })
    Segments(listOf("Steady", "Wandering"), if (SimWorld.noise) 1 else 0, { SimWorld.noise = it == 1 })
    Pill("Send one bad reading, 150 m off", { Rig.positions.spike() }, Modifier.fillMaxWidth(), height = 40.dp, enabled = SimWorld.on)
    Label("Car Bluetooth. Asks the same question a real car would.")
    val context = androidx.compose.ui.platform.LocalContext.current
    val car = vm.vehicles.firstOrNull() ?: com.leanderdlima.wayback.data.Vehicle(name = "Test car")
    Two({ m -> Pill("Switch car off", { com.leanderdlima.wayback.notify.CarLink.left(context, car); SimWorld.note("CAR OFF") }, m, height = 40.dp) },
        { m -> Pill("Switch car on", { com.leanderdlima.wayback.notify.CarLink.back(context, car); SimWorld.note("CAR ON") }, m, height = 40.dp) })
    Label("Compass fault")
    Segments(listOf("None", "Hold", "Steel", "Uncal", "Absent", "Tilt"), SimWorld.fault.ordinal, { SimWorld.fault = SimWorld.Fault.entries[it]; vm.refresh() })
    Two({ m -> Pill("Fix everything", { SimWorld.reset(); vm.refresh() }, m, height = 40.dp) },
        { m -> Pill("Run the whole story", { vm.story() }, m, height = 40.dp) })
    Body("The story parks, walks off, loses GPS, meets steel, recovers and comes back, in about 50 seconds. Watch the arrow.", size = 13, color = Ink.faint)
}

private var storyRunning = false

private fun WaybackModel.story() {
    if (storyRunning) return
    storyRunning = true
    home()
    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
        try {
            SimWorld.reset(); SimWorld.noise = true
            Rig.positions.switch(true)
            SimWorld.turn = SimWorld.Turn.MANUAL; SimWorld.manual = 70f; SimWorld.pace = 0f
            SimWorld.note("STORY / PARK"); delay(1500); park(); delay(1500)
            active?.let { edit(it.id, Garage("B2", "C", "14", "C-08", "142", "WEST", "Near the blue lift")) }
            delay(5500); settle()
            SimWorld.note("STORY / WALK OFF"); SimWorld.pace = 15f; delay(8000); SimWorld.pace = 0f
            SimWorld.note("STORY / TURN ROUND"); repeat(90) { SimWorld.manual = Geo.norm360(SimWorld.manual + 2f); delay(16) }
            SimWorld.homing = true; SimWorld.pace = 8f; delay(3000)
            SimWorld.note("STORY / WEAK"); SimWorld.signal = SimWorld.Signal.WEAK; SimWorld.homing = false; SimWorld.pace = 0f; delay(6000)
            SimWorld.note("STORY / GPS LOST"); SimWorld.signal = SimWorld.Signal.LOST; delay(14_000)
            repeat(12) { Rig.compass.fakeStep(); delay(250) }; delay(3000)
            SimWorld.note("STORY / SKY AGAIN, AND STEEL"); SimWorld.signal = SimWorld.Signal.GOOD; SimWorld.fault = SimWorld.Fault.STEEL; delay(5000)
            SimWorld.fault = SimWorld.Fault.NONE; SimWorld.pace = 10f; SimWorld.homing = true
        } finally { storyRunning = false }
    }
}

@Composable
private fun Places(vm: WaybackModel) {
    val here = vm.fix
    val base = { (here?.lat ?: SimWorld.lat) to (here?.lon ?: SimWorld.lon) }
    Label("Hide the car somewhere, then find it")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (m in listOf(40, 150, 600)) Pill("$m m", {
            val (la, lo) = base(); val a = Math.random() * 2 * Math.PI
            vm.edit { s ->
                s.insertActive(Spot(created = System.currentTimeMillis(), lat = la + m * cos(a) / Estimator.METRES, lon = lo + m * sin(a) / (Estimator.METRES * cos(Math.toRadians(la))),
                    accuracy = 5f, readings = 4, source = Source.GPS, garage = Garage(listOf("B2", "B1", "L3").random(), listOf("A", "C", "F").random(), (1..40).random().toString(), slot = (100..400).random().toString())))
            }
            vm.settle()
            SimWorld.note("CAR HIDDEN $m M AWAY")
        }, Modifier.weight(1f), height = 40.dp)
    }
    Label("Stand somewhere else")
    val spots = listOf(
        Triple("Dubai Mall", 25.19720, 55.27960), Triple("Mall of the Emirates", 25.11810, 55.20060), Triple("DXB Terminal 3", 25.24830, 55.35250),
        Triple("London", 51.50740, -0.12780), Triple("Sydney", -33.86880, 151.20930), Triple("Fiji, date line", -16.80000, 179.99990),
    )
    spots.chunked(2).forEach { pair -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        pair.forEach { (n, la, lo) -> Pill(n, { SimWorld.lat = la; SimWorld.lon = lo; Rig.positions.switch(true); vm.refresh() }, Modifier.weight(1f), height = 40.dp) }
    } }
}

@Composable
private fun Data(vm: WaybackModel) {
    val now = System.currentTimeMillis()
    Two({ m -> Pill("Add 40 records", { vm.edit { s ->
        val active = s.all().firstOrNull { it.active }
        s.merge((1..40).map { i -> Spot(created = now - i * 79_200_000L - (0..9999).random(), lat = 25.1 + Math.random() * .15, lon = 55.18 + Math.random() * .15, accuracy = (3..40).random().toFloat(), readings = (1..9).random(), source = Source.GPS,
            foundAt = now - i * 79_200_000L + (20..400).random() * 60_000L, garage = Garage(listOf("B2", "B1", "G", "L3", "").random(), listOf("A", "C", "F", "").random(), (1..40).random().toString())) })
        s.activate(active?.id)
    } }, m, height = 40.dp) },
        { m -> Pill("Add garage + car", {
            vm.saveSite(Site(name = "Test Mall", levels = "P3, P2, P1, G, L1", doors = "Cinema, Food court", clearanceCm = 200, notes = "Validate the ticket inside.", lat = vm.fix?.lat ?: SimWorld.lat, lon = vm.fix?.lon ?: SimWorld.lon))
            vm.saveVehicle(Vehicle(name = "Tall one", plate = "D 12345", heightCm = 192))
        }, m, height = 40.dp) })
    val a = vm.active
    Label("Time travel for the parked car")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((n, h) in listOf("+1 H" to 1, "+9 H" to 9, "+4 D" to 96)) Pill(n, { a?.let { vm.edit { s -> s.update(it.copy(created = it.created - h * 3_600_000L)) } } }, Modifier.weight(1f), height = 40.dp, enabled = a != null)
    }
    Two({ m -> Pill("Reminder in 20 s", { a?.let { vm.remind(it.id, System.currentTimeMillis() + 20_000); SimWorld.note("Reminder set. needs notifications allowed") } }, m, height = 40.dp, enabled = a != null) },
        { m -> Pill("Kill the app", { android.os.Process.killProcess(android.os.Process.myPid()) }, m, height = 40.dp) })
    Body("Kill the app while a car is parked, then open it again. Everything should still be there.", size = 13, color = Ink.faint)
}

@Composable
private fun Live(vm: WaybackModel, motion: Motion) {
    val c = LocalContext.current
    @Suppress("UNUSED_VARIABLE") val tick = vm.elapsedNow
    val g = vm.guidance
    val f = vm.fix
    listOf(
        "position" to (f?.let { "%.6f %.6f  ±%.1f m".format(it.lat, it.lon, it.accuracy) } ?: "none"),
        "age, speed, course" to (f?.let { "${it.ageMs(vm.elapsedNow)} ms  ${it.speed ?: "-"}  ${it.course ?: "-"}" } ?: "-"),
        "plus code" to (f?.let { "${PlusCode.encode(it.lat, it.lon)}  trust ${PlusCode.trusted(it.accuracy)}" } ?: "-"),
        "gps, satellites" to "${vm.gps}  ${vm.sats ?: "-"}",
        "heading mag, true" to "%.1f  %.1f".format(vm.compass.magnetic, vm.trueHeading()),
        "declination, error" to "${vm.declination ?: "-"}  ${vm.heading.errorDeg ?: "-"}",
        "field, state" to "${vm.heading.fieldUt ?: "-"} µT  ${vm.heading.state}",
        "distance, margin" to "%.1f  ±%.1f".format(g?.distance ?: Double.NaN, g?.margin ?: Float.NaN),
        "bearing, doubt" to "%.1f  ±%.1f".format(g?.bearing ?: Float.NaN, g?.doubt ?: Float.NaN),
        "arrow" to "${g?.confidence ?: "-"}  ${g?.reason ?: "-"}  focus %.2f".format(1 - motion.look.haze),
        "capture" to (vm.capture?.let { "${it.phase}  steps ${it.steps}" } ?: "-"),
        "steps since gps" to "${vm.strides}",
    ).forEach { (n, v) -> Row { BasicText(n, Modifier.width(138.dp), sans(12, 400, Ink.faint)); BasicText(v, style = sans(12, 500)) } }
    Pill("Copy log", { c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("WAYBACK log", SimWorld.log.joinToString("\n"))) }, Modifier.fillMaxWidth(), height = 36.dp)
    SimWorld.log.take(40).forEach { BasicText(it, style = sans(12, 400, Ink.faint)) }
}

/** How hard the dial is working on this phone. */
@Composable
private fun Speed(vm: WaybackModel, motion: Motion) {
    var fps by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { var was = motion.frames; while (true) { delay(1000); fps = (motion.frames - was).toInt(); was = motion.frames } }
    Label("INSTRUMENT REDRAWS LAST SECOND / $fps", color = Ink.white)
    Label("TIME PER REDRAW / %.2f MS".format(motion.drawNs / 1e6), color = Ink.white)
    Body("Put the phone on a table. With real compass and GPS, redraws should fall to almost none.", size = 13, color = Ink.faint)
    Body("For battery, leave WAYBACK open for 30 minutes and read Android's battery page.", size = 13, color = Ink.faint)
}
