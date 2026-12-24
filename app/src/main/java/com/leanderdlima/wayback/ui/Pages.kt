package com.leanderdlima.wayback.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as System
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.snap
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.BuildConfig
import com.leanderdlima.wayback.Place
import com.leanderdlima.wayback.Voice
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.Attitude
import com.leanderdlima.wayback.core.Climb
import com.leanderdlima.wayback.core.CompassState
import com.leanderdlima.wayback.core.Estimator
import com.leanderdlima.wayback.core.Geo
import com.leanderdlima.wayback.core.GpsState
import com.leanderdlima.wayback.core.PlusCode
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.core.Units
import com.leanderdlima.wayback.data.Accent
import com.leanderdlima.wayback.data.Detail
import com.leanderdlima.wayback.data.Finish
import com.leanderdlima.wayback.data.Shine
import com.leanderdlima.wayback.data.Clicks
import com.leanderdlima.wayback.data.Extra
import com.leanderdlima.wayback.data.Feel
import com.leanderdlima.wayback.data.Response
import com.leanderdlima.wayback.data.TorchButton
import com.leanderdlima.wayback.notify.CarLink
import com.leanderdlima.wayback.data.Clearance
import com.leanderdlima.wayback.data.Garage
import com.leanderdlima.wayback.data.GarageMemory
import com.leanderdlima.wayback.data.Limits
import com.leanderdlima.wayback.data.Movement
import com.leanderdlima.wayback.data.North
import com.leanderdlima.wayback.data.Site
import com.leanderdlima.wayback.data.Source
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.data.Vehicle
import com.leanderdlima.wayback.dial.Motion
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

fun stamp(ms: Long, long: Boolean = false): String = SimpleDateFormat(if (long) "d MMM yyyy, HH:mm:ss" else "d MMM, HH:mm", Locale.ENGLISH).format(Date(ms))

/** A page in the sheet: things that scroll, and one button that does not. */
@Composable
private fun Page(foot: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().imePadding()) {
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 24.dp), content = content)
    if (foot != null) Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp).navigationBarsPadding(), Arrangement.spacedBy(9.dp), content = foot)
}

// ---- log ----

@Composable
fun LogPage(vm: WaybackModel) {
    if (vm.spots.isEmpty()) return Page {
        Spacer(Modifier.height(40.dp))
        Say(Voice.HISTORY_EMPTY, size = 22, weight = 600)
        Say("Each place you park lands here, newest first. You can point the arrow back at any of them.", Modifier.padding(top = 8.dp), color = Ink.soft)
    }
    var find by rememberSaveable { mutableStateOf("") }
    val shown = remember(vm.spots, vm.sites, find) {
        val words = find.trim().split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) vm.spots else vm.spots.filter { s ->
            val all = listOf(s.serial, s.number, s.garage.entries().joinToString(" ") { it.second }, s.garage.notes, vm.sites.firstOrNull { it.id == s.site }?.name.orEmpty(), stamp(s.created, long = true)).joinToString(" ")
            words.all { all.contains(it, ignoreCase = true) }
        }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        if (vm.spots.size > 8) Entry("Find", find, "A level, a garage, a month", Modifier.padding(horizontal = 18.dp).padding(bottom = 12.dp), caps = false, max = Limits.NAME) { find = it }
        if (shown.isEmpty()) Say("Nothing like that in the log.", Modifier.padding(horizontal = 22.dp, vertical = 12.dp), color = Ink.soft)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { s -> LogRow(s, Modifier.animateItem()) { vm.open(Place.RECORD, s.id) } }
        }
        if (find.isBlank() && vm.spots.any { !it.active }) HoldPill("Clear the log", vm::clearHistory, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp).navigationBarsPadding(), danger = true)
    }
}

/** The half of the ticket you kept. The one still parked is lit, because its car is still out there. */
@Composable
private fun LogRow(s: Spot, modifier: Modifier, onOpen: () -> Unit) = Row(
    modifier.fillMaxWidth().press(depth = .98f, onClick = onOpen).background(if (s.active) Ink.accent.copy(alpha = .22f) else Ink.fill, StubShape).stubTear().padding(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val tile = s.garage.headline()
    if (tile != null) LevelTile(tile.second, 48.dp) else Box(Modifier.size(48.dp).background(Ink.fill, RoundedCornerShape(14.dp)), Alignment.Center) { Glyph(Icon.PIN, Ink.soft, 22.dp) }
    Column(Modifier.weight(1f).padding(start = 26.dp, end = 13.dp)) {
        Say(s.garage.rest().ifEmpty { if (tile != null) tile.first else "No garage details" }, weight = 600, size = 16, lines = 1)
        Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(s.serial, style = pixel(12, Ink.soft), maxLines = 1, softWrap = false)
            Say(stamp(s.created), Modifier.padding(start = 9.dp), size = 13, color = Ink.soft, lines = 1)
        }
        if (s.garage.notes.isNotBlank()) Say(s.garage.notes, size = 13, color = Ink.faint, lines = 1)
    }
    Say(if (s.active) "Parked" else s.foundAt?.let { Readout.age(it - s.created).calm() }.orEmpty(), size = 13, weight = if (s.active) 600 else 400, color = if (s.active) Ink.accentText else Ink.faint, lines = 1)
}

@Composable
fun RecordPage(vm: WaybackModel, id: Long) {
    val s = vm.spot(id)
    if (s == null) { LaunchedEffect(Unit) { if (vm.here.id == id) vm.back() }; return }
    Page(foot = {
        if (s.active) Pill("Way back", vm::toCar, Modifier.fillMaxWidth(), Tone.WHITE, 56.dp)
        else if (vm.active == null) Pill("Point me there", { vm.setDestination(id) }, Modifier.fillMaxWidth(), Tone.ACCENT, 56.dp)
        else HoldPill("Point me there instead", { vm.setDestination(id) }, Modifier.fillMaxWidth(), holding = "Hold to replace ${vm.active!!.serial}", height = 56.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Pill("Edit", { vm.open(Place.NOTES, id) }, Modifier.weight(1f), height = 46.dp)
            HoldPill("Delete", { vm.delete(id) }, Modifier.weight(1f), holding = "Hold to delete", height = 46.dp, danger = true)
        }
    }) {
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val tile = s.garage.headline()
            if (tile != null) { LevelTile(tile.second, 84.dp); Spacer(Modifier.width(16.dp)) }
            Column { BasicText(s.serial, style = pixel(if (s.serial.length > 11) 19 else 26)); if (s.name.isNotBlank()) Say(s.number, size = 13, color = Ink.faint); Say(s.garage.rest().ifEmpty { "No more details" }, color = Ink.soft) }
        }
        if (s.garage.notes.isNotBlank()) Say(s.garage.notes, Modifier.padding(top = 12.dp, start = 4.dp), color = Ink.soft)
        if (s.photo != null) Photo(vm.photos, s.photo, 1000, Modifier.padding(top = 16.dp).fillMaxWidth().height(190.dp).press(depth = .99f, label = "See the photo") { vm.open(Place.PHOTO, id) }.semantics { contentDescription = "Photo of the spot" }.clip(RoundedCornerShape(22.dp)))
        if (s.hasPosition) Group("Plus Code") {
            CodeText(s.code!!, s.error, Modifier.padding(start = 16.dp, top = 15.dp, bottom = 12.dp), 26)
            CodeKeys(s.lat!!, s.lon!!, s.error, s, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
        }
        PassGroup(vm, s, null)
        val context = LocalContext.current
        Group("Park card", "A picture of this record to post or send. It leaves out where the car is.") { LinkRow("Share the card", last = true) { shareCard(context, vm, s) } }
        Group("When") {
            Fact("Parked", stamp(s.created, long = true), last = s.foundAt == null)
            if (s.foundAt != null) { Fact("Found", stamp(s.foundAt, long = true)); vm.cost(s)?.let { Fact("Cost", it) }; Fact("Stayed", Readout.age(s.foundAt - s.created).calm(), last = true) }
        }
        Group("Where") {
            vm.sites.firstOrNull { it.id == s.site }?.let { Fact("Garage", it.name) }
            vm.vehicles.firstOrNull { it.id == s.vehicle }?.let { Fact("Car", it.name) }
            if (s.garage.entrance.isNotBlank()) Fact("Entrance", s.garage.entrance.named())
            if (s.hasPosition) {
                Fact("Coordinates", "${Readout.lat(s.lat!!)}\n${Readout.lon(s.lon!!)}")
                s.accuracy?.let { Fact("GPS accuracy", Readout.error(it, vm.settings.units).calm()) }
                if (s.refined) Fact("Moved by hand", "${Readout.distance(Geo.distance(s.sensorLat!!, s.sensorLon!!, s.lat, s.lon), 0f, vm.settings.units).toString().calm()} from GPS")
                if (s.mock) Fact("Warning", "A fake GPS app supplied this", alarm = true)
                Fact("Measured by", when (s.source) {
                    Source.LAST_KNOWN -> "Last known, ${Readout.age(s.fixAgeMs).calm()} old"
                    Source.CODE -> "A Plus Code you typed"
                    else -> "GPS, ${s.readings} reading${if (s.readings == 1) "" else "s"}"
                }, last = true)
            } else Fact("Coordinates", "None", last = true)
        }
    }
}

// ---- garage details ----

/** Everything written on the wall. Saved on every keystroke, so there is nothing to lose. */
@Composable
fun NotesPage(vm: WaybackModel, id: Long, onPhoto: (Long) -> Unit, onNotify: (() -> Unit) -> Unit) {
    val spot = vm.spot(id)
    if (spot == null) { LaunchedEffect(Unit) { vm.home() }; return }
    var g by remember(id) { mutableStateOf(spot.garage) }
    fun set(next: Garage) { g = next; vm.edit(id, next) }
    val site = vm.sites.firstOrNull { it.id == spot.site }
    Page(foot = { Pill("Done", vm::back, Modifier.fillMaxWidth(), Tone.WHITE, 56.dp) }) {
        val offers = remember(vm.spots.size, spot.lat, spot.lon) { GarageMemory.offers(vm.spots, spot.lat, spot.lon, id) }
        if (offers.isNotEmpty() && g.level.isBlank() && g.zone.isBlank()) Group("Same as last time?") {
            offers.forEachIndexed { i, o ->
                LinkRow(o.garage.entries().joinToString("  ·  ") { if (it.first == "ENTRANCE") it.second.named() else it.second }, if (o.near) "This place" else stamp(o.from.created), last = i == offers.lastIndex) {
                    set(g.copy(level = o.garage.level, zone = o.garage.zone, entrance = g.entrance.ifBlank { o.garage.entrance }))
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Pick("Level", g.level, site?.levelList().orEmpty().ifEmpty { LEVELS }, middle = true) { set(g.copy(level = it)) }
        Pick("Zone", g.zone, ZONES) { set(g.copy(zone = it)) }
        Row(Modifier.padding(bottom = 14.dp), Arrangement.spacedBy(8.dp)) {
            Entry("Row", g.row, "14", Modifier.weight(1f)) { set(g.copy(row = it)) }
            Entry("Pillar", g.pillar, "C-08", Modifier.weight(1f)) { set(g.copy(pillar = it)) }
            Entry("Slot", g.slot, "142", Modifier.weight(1f)) { set(g.copy(slot = it)) }
        }
        Pick("Entrance", g.entrance, site?.doorList().orEmpty().ifEmpty { DOORS }) { set(g.copy(entrance = it)) }
        Entry("Notes", g.notes, "Near the blue lift", notes = true) { set(g.copy(notes = it)) }
        Entry("Name of this ticket", spot.name, spot.number, Modifier.padding(top = 14.dp), caps = false) { vm.nameTicket(id, it) }

        Group("Photo") {
            if (spot.photo != null) Photo(vm.photos, spot.photo, 1000, Modifier.fillMaxWidth().height(170.dp).press(depth = .99f, label = "See the photo") { vm.open(Place.PHOTO, id) }.semantics { contentDescription = "Photo of the spot" })
            else LinkRow("Take a photo of the pillar", last = true) { onPhoto(id) }
        }
        PassGroup(vm, spot, onPhoto)
        Group("Garage", if (vm.sites.isEmpty()) "Save the places you use a lot. WAYBACK then knows their levels when you park there again." else null) {
            vm.sites.forEach { o -> LinkRow(o.name, if (o.id == site?.id) "Here" else "") { vm.useSite(id, if (o.id == site?.id) null else o.id) } }
            if (site == null) LinkRow("Save this garage", last = true) { vm.open(Place.GARAGE, -id) } else LinkRow("Edit ${site.name}", last = true) { vm.open(Place.GARAGE, site.id) }
        }
        if (site != null && site.notes.isNotBlank()) Hint(site.notes, Modifier.padding(top = 8.dp))

        if (vm.vehicles.isNotEmpty()) {
            Say("Which car", Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp), weight = 600, color = Ink.soft)
            Chips(vm.vehicles.map { it.name }, vm.vehicles.firstOrNull { it.id == spot.vehicle }?.name.orEmpty(), "Car") { n -> vm.useVehicle(id, vm.vehicles.firstOrNull { it.name == n }?.id) }
            Tight(vm, spot, Modifier.padding(top = 12.dp, start = 4.dp))
        }
        if (spot.active) {
            Say("Parking ends" + (spot.remindAt?.let { " at ${vm.clock(it)}" } ?: ""), Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp), weight = 600, color = Ink.soft)
            val times = listOf("Off" to 0L, "30 min" to 30L, "1 h" to 60L, "2 h" to 120L, "3 h" to 180L, "4 h" to 240L, "6 h" to 360L, "8 h" to 480L)
            Chips(times.map { it.first }, if (spot.remindAt == null) "Off" else times.firstOrNull { it.second == vm.endPick(spot)?.toLong() }?.first.orEmpty(), "Reminder") { pick ->
                val min = times.firstOrNull { it.first == pick }?.second ?: 0
                if (min == 0L) vm.remind(id, null) else onNotify { vm.remindIn(id, min.toInt()) }
            }
            Hint(if (spot.remindAt == null || com.leanderdlima.wayback.notify.Watch.allowed(LocalContext.current)) Voice.REMINDER else Voice.REMINDER_BLOCKED, Modifier.padding(top = 8.dp))
        }
        Money(vm, spot)
        Group("Position", if (spot.refined) "Moved by hand. The GPS reading is kept in the record." else null) {
            if (spot.hasPosition) {
                CodeText(spot.code!!, spot.error, Modifier.padding(start = 16.dp, top = 15.dp, bottom = 13.dp), 19)
                Split()
                LinkRow("Move the point", last = true) { vm.open(Place.MOVE, id) }
            } else Fact("Coordinates", "None", last = true)
        }
        if (spot.active) HoldPill("Take the position again", { vm.retake(id); vm.home() }, Modifier.fillMaxWidth().padding(top = 10.dp), holding = "Hold, standing at the car", height = 48.dp)
    }
}

/** The price of an hour, once. With a saved garage it belongs to the garage, so next time it is already there. */
@Composable
private fun Money(vm: WaybackModel, spot: Spot) {
    val site = vm.sites.firstOrNull { it.id == spot.site }
    var price by remember(spot.id, site?.id) { mutableStateOf(vm.rate(spot).first?.let { com.leanderdlima.wayback.data.Cost.text(it, "").trim() }.orEmpty()) }
    var money by remember { mutableStateOf(vm.settings.currency) }
    Group("What it costs", (vm.cost(spot)?.let { "${it.replaceFirstChar { c -> c.uppercase() }} so far. " } ?: "") + if (site != null) "Kept with ${site.name}, for next time too. Every hour you start counts." else "Every hour you start counts. Save the garage and it's remembered for next time.") {
        Row(Modifier.padding(12.dp), Arrangement.spacedBy(8.dp)) {
            Entry("Per hour", price, "10", Modifier.weight(1f), max = 8, number = true) { price = it; vm.setRate(spot, com.leanderdlima.wayback.data.Cost.parse(it)) }
            Entry("Currency", money, "AED", Modifier.weight(1f), max = 6) { money = it; vm.configure(vm.settings.copy(currency = it.trim())) }
        }
    }
}

@Composable
fun PhotoPage(vm: WaybackModel, id: Long, onPhoto: (Long) -> Unit) {
    val s = vm.spot(id)
    if (s?.photo == null) { LaunchedEffect(Unit) { if (vm.here.place == Place.PHOTO) vm.back() }; return }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).navigationBarsPadding()) {
        Photo(vm.photos, s.photo, 1600, Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(26.dp)).semantics { contentDescription = "Photo of the spot" }, crop = false)
        Row(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(9.dp)) {
            Pill("Take again", { onPhoto(id) }, Modifier.weight(1f), height = 50.dp)
            HoldPill("Delete", { vm.dropPhoto(id) }, Modifier.weight(1f), holding = "Hold to delete", height = 50.dp, danger = true)
        }
    }
}

/** What was typed has to outlive turning the phone. */
private val siteSaver = listSaver<Site, Any?>(
    { listOf(it.id, it.name, it.levels, it.doors, it.clearanceCm, it.notes, it.lat, it.lon, it.rate, it.freeMin) },
    { Site(it[0] as Long, it[1] as String, it[2] as String, it[3] as String, it[4] as Int?, it[5] as String, it[6] as Double?, it[7] as Double?, it[8] as Double?, it[9] as Int?) },
)
private val carSaver = listSaver<Vehicle?, Any?>(
    { v -> if (v == null) emptyList() else listOf(v.id, v.name, v.plate, v.heightCm, v.bluetooth, v.bluetoothName) },
    { Vehicle(it[0] as Long, it[1] as String, it[2] as String, it[3] as Int?, it[4] as String?, it[5] as String?) },
)

/** A positive [id] edits a garage, zero starts an empty one, and a negative one starts from that parking record. */
@Composable
fun GaragePage(vm: WaybackModel, id: Long) {
    val from = if (id < 0) vm.spot(-id) else null
    var s by rememberSaveable(id, stateSaver = siteSaver) {
        mutableStateOf(vm.sites.firstOrNull { it.id == id } ?: Site(name = "", levels = from?.garage?.level.orEmpty(), doors = from?.garage?.entrance.orEmpty(), lat = from?.lat, lon = from?.lon))
    }
    var price by rememberSaveable(id) { mutableStateOf(s.rate?.let { com.leanderdlima.wayback.data.Cost.text(it, "").trim() }.orEmpty()) }
    var free by rememberSaveable(id) { mutableStateOf(s.freeMin?.toString().orEmpty()) }
    var height by rememberSaveable(id) { mutableStateOf(s.clearanceCm?.let { Clearance.metres(it).removeSuffix(" M") }.orEmpty()) }
    Page(foot = {
        Pill("Save garage", {
            val key = vm.saveSite(s.copy(name = s.name.trim(), clearanceCm = Clearance.parse(height), rate = com.leanderdlima.wayback.data.Cost.parse(price), freeMin = free.trim().toIntOrNull()?.takeIf { it in 1..1440 }))
            if (from != null) vm.useSite(from.id, key)
            vm.back()
        }, Modifier.fillMaxWidth(), Tone.WHITE, 56.dp, enabled = s.name.isNotBlank())
    }) {
        Column(Modifier.padding(top = 10.dp), Arrangement.spacedBy(14.dp)) {
            Entry("Name", s.name, "Dubai Mall, cinema side", caps = false, max = Limits.NAME) { s = s.copy(name = it) }
            Entry("Levels, in lift order", s.levels, "P3, P2, P1, G", max = 120) { s = s.copy(levels = it) }
            Entry("Entrances", s.doors, "Cinema, Fashion Avenue", caps = false, max = 120) { s = s.copy(doors = it) }
            Entry("Height limit in metres", height, "2.10", max = 6, number = true) { height = it }
            if (height.isNotBlank() && Clearance.parse(height) == null) Say("That isn't a height.", size = 14, color = Ink.alarm)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Entry("${vm.settings.currency} per hour".trim(), price, "10", Modifier.weight(1f), caps = false, max = 8, number = true) { price = it }
                Entry("Free minutes", free, "0", Modifier.weight(1f), max = 4, number = true) { free = it }
            }
            Entry("Notes", s.notes, "Validate the ticket at the desk", notes = true) { s = s.copy(notes = it) }
            Hint(if (s.lat != null) "Recognised within 400 m of ${Readout.lat(s.lat!!)}, ${Readout.lon(s.lon!!)}." else "No position yet, so you pick it by hand.")
            vm.fix?.let { f -> if (s.lat == null) Pill("It's where I am now", { s = s.copy(lat = f.lat, lon = f.lon) }, Modifier.fillMaxWidth(), height = 46.dp) }
            val visits = if (s.id == 0L) emptyList() else vm.spots.filter { it.site == s.id }.take(8)
            if (visits.isNotEmpty()) Group("Where you parked here") { visits.forEachIndexed { i, v -> LinkRow(v.garage.wall().ifEmpty { v.serial }, stamp(v.created), last = i == visits.lastIndex) { vm.open(Place.RECORD, v.id) } } }
            if (s.id != 0L) HoldPill("Delete garage", { vm.deleteSite(s.id); vm.back() }, Modifier.fillMaxWidth(), height = 46.dp, danger = true)
        }
    }
}

// ---- Plus Codes ----

private fun message(lat: Double, lon: Double, accuracy: Float?, spot: Spot?, name: String?) = buildString {
    appendLine(if (spot != null) "The car is here." else if (name != null) "$name is here." else "I am here.")
    spot?.garage?.entries()?.takeIf { it.isNotEmpty() }?.let { e -> appendLine(e.joinToString(", ") { "${it.first.named()} ${it.second}" }) }
    spot?.garage?.notes?.takeIf { it.isNotBlank() }?.let { appendLine(it) }
    append("Plus Code ${PlusCode.encode(lat, lon)}")
    if (accuracy != null) append(" (within ${kotlin.math.ceil(accuracy).toInt()} m)")
    appendLine()
    append(String.format(Locale.US, "%.5f, %.5f", lat, lon))
}

/** Copy, share, and the hand-over to a map app for walking directions. All through Android, none over the network. */
@Composable
fun CodeKeys(lat: Double, lon: Double, accuracy: Float?, spot: Spot?, modifier: Modifier = Modifier, name: String? = null) {
    val c = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { kotlinx.coroutines.delay(1500); copied = false } }
    Row(modifier, Arrangement.spacedBy(8.dp)) {
        Pill(if (copied) "Copied" else "Copy", {
            c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Plus Code", PlusCode.encode(lat, lon)))
            copied = true
        }, Modifier.weight(1f), height = 44.dp)
        Pill("Share", { runCatching { c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message(lat, lon, accuracy, spot, name)), null)) } }, Modifier.weight(1f), height = 44.dp)
        Pill("Map", { openMap(c, lat, lon) }, Modifier.weight(1f), height = 44.dp)
    }
}

private fun openMap(c: Context, lat: Double, lon: Double) {
    val at = String.format(Locale.US, "%.6f,%.6f", lat, lon)
    // WAYBACK opens these links too now, and would only hand it back to itself.
    runCatching { c.startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$at?q=$at")), null).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(android.content.ComponentName(c, com.leanderdlima.wayback.MainActivity::class.java)))) }
}

@Composable
fun CodePage(vm: WaybackModel, id: Long) {
    val spot = vm.spot(id)
    val lat = spot?.lat ?: if (spot == null) vm.fix?.lat else null
    val lon = spot?.lon ?: if (spot == null) vm.fix?.lon else null
    val acc = if (spot != null) spot.error else vm.fix?.accuracy
    var typed by rememberSaveable { mutableStateOf("") }
    Page {
        if (lat != null && lon != null) {
            val firm = PlusCode.trusted(acc)
            Group(
                if (spot != null) "Your car" else "Where you are",
                if (firm >= PlusCode.FULL_PRECISION) "Every character is within your GPS accuracy."
                else "GPS is good to ${acc?.let { Readout.error(it, vm.settings.units).calm() } ?: "an unknown distance"}. The blurred characters are finer than that, so treat them as a guess.",
            ) {
                CodeText(PlusCode.encode(lat, lon), acc, Modifier.padding(start = 16.dp, top = 16.dp), 31)
                Say("${Readout.lat(lat)}   ${Readout.lon(lon)}", Modifier.padding(start = 16.dp, top = 4.dp, bottom = 14.dp), size = 14, color = Ink.soft)
                CodeKeys(lat, lon, acc, spot, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
            }
            Scan(com.leanderdlima.wayback.data.Pin(name = if (spot != null) "Car " + spot.garage.wall() else "Meet here", lat = lat, lon = lon))
        } else Say("No position yet.", Modifier.padding(top = 20.dp, start = 4.dp), color = Ink.soft)
        Spacer(Modifier.height(22.dp))
        Entry("Go to a Plus Code", typed, "7HQQ5733+6C or 5733+6C", max = 60) { typed = it }
        Found(vm, typed)
    }
}

@Composable
private fun Found(vm: WaybackModel, typed: String) {
    if (typed.isBlank()) return Hint("Any Plus Code from a map app or a friend. Short ones need a position nearby to complete them.", Modifier.padding(top = 10.dp))
    val c = PlusCode.clean(typed)
    val near = vm.fix?.let { it.lat to it.lon } ?: vm.active?.takeIf { it.hasPosition }?.let { it.lat!! to it.lon!! }
    val full = when {
        PlusCode.isFull(c) -> c
        PlusCode.isShort(c) && near != null -> PlusCode.recover(c, near.first, near.second)
        else -> null
    } ?: return Say(if (PlusCode.isShort(c)) "A short code. There is no position to complete it with." else "Not a Plus Code yet.", Modifier.padding(top = 10.dp, start = 4.dp), size = 14, color = Ink.alarm)
    val a = PlusCode.decode(full)
    Group {
        Fact("Full code", full)
        Fact("Covers", PlusCode.cellMetres(a.length).let { if (it < 1000) "${if (it < 10) String.format(Locale.US, "%.1f", it) else it.roundToInt().toString()} m across" else "${(it / 1000).roundToInt()} km across" }, last = vm.fix == null)
        vm.fix?.let { f -> Fact("From here", "${Readout.distance(Geo.distance(f.lat, f.lon, a.lat, a.lon), 0f, vm.settings.units).toString().calm()} ${Geo.cardinal(Geo.bearing(f.lat, f.lon, a.lat, a.lon))}", last = true) }
    }
    Spacer(Modifier.height(12.dp))
    when {
        a.length < 8 -> Hint("This code covers a whole region. It needs more characters before an arrow makes sense.")
        vm.active != null -> { HoldPill("Point me there", { vm.goToCode(full) }, Modifier.fillMaxWidth(), holding = "Hold to replace ${vm.active!!.serial}", height = 54.dp); Hint("Your parked car moves to the log, where you can bring it back.", Modifier.padding(top = 8.dp)) }
        else -> Pill("Point me there", { vm.goToCode(full) }, Modifier.fillMaxWidth(), Tone.ACCENT, 54.dp)
    }
}

/** Moving the point by hand on a metre grid. A real map would need the internet, which WAYBACK cannot reach. */
@Composable
fun MovePage(vm: WaybackModel, id: Long) {
    val spot = vm.spot(id)
    if (spot == null || !spot.hasPosition) { LaunchedEffect(Unit) { vm.back() }; return }
    val baseLat = spot.sensorLat ?: spot.lat!!
    val baseLon = spot.sensorLon ?: spot.lon!!
    val kx = Estimator.METRES * cos(Math.toRadians(baseLat))
    var east by rememberSaveable { mutableDoubleStateOf((spot.lon!! - baseLon) * kx) }
    var north by rememberSaveable { mutableDoubleStateOf((spot.lat!! - baseLat) * Estimator.METRES) }
    var zoom by rememberSaveable { mutableIntStateOf(1) }
    val across = listOf(20f, 50f, 120f)[zoom]
    val lat = baseLat + north / Estimator.METRES
    val lon = baseLon + east / kx
    fun nudge(n: Int, e: Int) { north += n; east += e }
    Page(foot = { Pill("Put it here", { vm.movePoint(id, lat, lon); vm.back() }, Modifier.fillMaxWidth(), Tone.WHITE, 56.dp) }) {
        Canvas(
            Modifier.padding(top = 10.dp).fillMaxWidth().height(310.dp).clip(RoundedCornerShape(26.dp)).background(Ink.fill)
                .semantics { contentDescription = "Grid, ${across.toInt()} metres across. The car is ${north.roundToInt()} metres north and ${east.roundToInt()} metres east of the GPS reading. Use the buttons below to move it." }
                .pointerInput(across) { detectDragGestures { change, drag -> change.consume(); east += drag.x / size.width * across; north -= drag.y / size.width * across } },
        ) {
            val m = size.width / across
            val step = if (across > 60) 10 else 5
            val c = center
            var k = 0
            while (k * step * m < size.width) {
                for (s in listOf(-1, 1)) {
                    val d = k * step * m * s
                    if (c.x + d in 0f..size.width) drawLine(Ink.line, Offset(c.x + d, 0f), Offset(c.x + d, size.height), 1f)
                    if (c.y + d in 0f..size.height) drawLine(Ink.line, Offset(0f, c.y + d), Offset(size.width, c.y + d), 1f)
                }
                k++
            }
            drawCircle(Color.White, (spot.accuracy ?: 0f) * m, c, alpha = .06f)
            drawCircle(Ink.faint, (spot.accuracy ?: 0f) * m, c, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))))
            drawCircle(Ink.faint, 3.dp.toPx(), c)
            vm.fix?.let { f ->
                val p = Offset(c.x + ((f.lon - baseLon) * kx * m).toFloat(), c.y - ((f.lat - baseLat) * Estimator.METRES * m).toFloat())
                if (p.x in 0f..size.width && p.y in 0f..size.height) { drawCircle(Color.White, 12.dp.toPx(), p, alpha = .18f); drawCircle(Color.White, 5.dp.toPx(), p) }
            }
            val b = Offset(c.x + (east * m).toFloat(), c.y - (north * m).toFloat())
            drawCircle(Brush.radialGradient(listOf(Ink.accent.copy(alpha = .6f), Color.Transparent), b, 40.dp.toPx()), 40.dp.toPx(), b)
            drawRoundRect(Ink.accent, b - Offset(13.dp.toPx(), 13.dp.toPx()), Size(26.dp.toPx(), 26.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()))
            drawRoundRect(Ink.onAccent, b - Offset(6.dp.toPx(), 3.dp.toPx()), Size(12.dp.toPx(), 6.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp, horizontal = 4.dp), Arrangement.SpaceBetween) {
            Say("North is up", size = 13, color = Ink.faint)
            Say("${Readout.distance(Geo.distance(baseLat, baseLon, lat, lon), 0f, vm.settings.units).toString().calm()} from GPS", size = 13, color = Ink.faint)
        }
        Segments(listOf("20 m", "50 m", "120 m"), zoom, { zoom = it })
        Row(Modifier.padding(top = 9.dp), Arrangement.spacedBy(8.dp)) {
            for ((n, dn, de) in listOf(Triple("N 1 m", 1, 0), Triple("S 1 m", -1, 0), Triple("E 1 m", 0, 1), Triple("W 1 m", 0, -1))) Pill(n, { nudge(dn, de) }, Modifier.weight(1f), height = 46.dp)
        }
        Say(PlusCode.encode(lat, lon), Modifier.padding(top = 16.dp, start = 4.dp), size = 22, weight = 600)
        Hint("Drag on the grid. The dashed circle is how far off GPS could have been, and that first reading is kept. There's no map because maps need the internet.", Modifier.padding(top = 4.dp))
        var code by remember { mutableStateOf("") }
        Spacer(Modifier.height(14.dp))
        Entry("Or paste a Plus Code from a map app", code, "Full or short", max = 60) { t ->
            code = t
            val k = PlusCode.clean(t)
            val full = if (PlusCode.isFull(k)) k else if (PlusCode.isShort(k)) PlusCode.recover(k, baseLat, baseLon) else null
            full?.let(PlusCode::decode)?.takeIf { it.length >= 10 }?.let { north = (it.lat - baseLat) * Estimator.METRES; east = (it.lon - baseLon) * kx }
        }
        if (spot.refined) Pill("Back to what GPS said", { vm.undoMove(id); vm.back() }, Modifier.fillMaxWidth().padding(top = 12.dp), height = 46.dp)
    }
}

// ---- settings ----

@Composable
private fun Pick(name: String, options: List<String>, at: Int, onPick: (Int) -> Unit) = Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
    Say(name, Modifier.padding(start = 4.dp, bottom = 8.dp), size = 15, weight = 500)
    Segments(options, at.coerceAtLeast(0), onPick)
}

/** Four doors, then your data. Everything that needs choosing is behind the door it belongs to. */
@Composable
fun SettingsPage(vm: WaybackModel) {
    val s = vm.settings
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(vm::export) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::import) }
    Page {
        Group {
            LinkRow("Your dial", s.accent.name.named()) { vm.open(Place.DIAL) }
            LinkRow("Readings", if (s.detail == Detail.FULL) "${s.extras.size} under the distance" else "Off") { vm.open(Place.READINGS) }
            LinkRow("Touch", s.feel.name.named()) { vm.open(Place.TOUCH) }
            LinkRow("Places", "${vm.pins.size} saved") { vm.open(Place.PLACES) }
            LinkRow("Getting back", "Lock screen, arriving, torch") { vm.open(Place.BACK) }
            LinkRow("Parking", listOf("${vm.vehicles.size} ${if (vm.vehicles.size == 1) "car" else "cars"}", "${vm.sites.size} ${if (vm.sites.size == 1) "garage" else "garages"}").joinToString(", ")) { vm.open(Place.PARKING) }
            LinkRow("This phone", "Sensors, permissions", last = true) { vm.open(Place.PHONE) }
        }
        Group("Your data", vm.fileResult ?: "${vm.spots.size} ${if (vm.spots.size == 1) "record" else "records"}, on this phone only. An export holds everything, your photos and settings too. Anyone who has the file can see where you parked.") {
            if (vm.spots.isNotEmpty() || vm.pins.isNotEmpty() || vm.sites.isNotEmpty() || vm.vehicles.isNotEmpty()) LinkRow("Export") { runCatching { export.launch("wayback-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())}.zip") } }
            LinkRow("Import", last = true) { runCatching { import.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/json", "application/octet-stream", "text/plain")) } }
        }
        HoldPill("Erase everything", vm::eraseEverything, Modifier.fillMaxWidth().padding(top = 10.dp), holding = "Hold to erase", danger = true)
        var taps by remember { mutableIntStateOf(0) }
        Group("About", Voice.plate[(taps / 3) % Voice.plate.size]) {
            Row(Modifier.fillMaxWidth().press(depth = .985f) { taps++ }.padding(16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Wordmark(parked = vm.active != null); Say(BuildConfig.VERSION_NAME, color = Ink.soft) }
            Split()
            Fact("Internet permission", "None")
            Fact("Accounts, ads, tracking", "None")
            Fact("Google services", "None")
            Fact("Licence", "GPL-3.0, open source")
            Fact("Made with", "Jetpack Compose, ZXing, Plus Codes")
            Fact("Fonts", "Inter Tight, Departure Mono")
            val web = LocalContext.current
            LinkRow("Source code", "Opens your browser", last = true) { runCatching { web.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/LeanderDLima/wayback"))) } }
        }
        Spacer(Modifier.height(30.dp))
    }
}

@Composable
fun BackPage(vm: WaybackModel, onNotify: (() -> Unit) -> Unit) {
    val s = vm.settings
    Page {
        Group {
            Pick("Units", listOf("Metres", "Feet"), s.units.ordinal) { vm.configure(s.copy(units = Units.entries[it])) }
            Split()
            Pick("How the dial answers", listOf("Quick", "Balanced", "Steady"), s.response.ordinal) { vm.configure(s.copy(response = Response.entries[it])) }
            Split()
            Pick("North", listOf("True", "Magnetic"), s.north.ordinal) { vm.configure(s.copy(north = North.entries[it])) }
        }
        Group("Arriving", "GPS error is always allowed for, so you can be told you've arrived from a little further out than this.") {
            val near = listOf(8, 12, 20)
            Pick("Count as arrived within", if (s.units == Units.METRIC) near.map { "$it m" } else listOf("25 ft", "40 ft", "65 ft"), near.indexOf(s.arriveM)) { vm.configure(s.copy(arriveM = near[it])) }
        }
        Group("Lock screen", "When you put the phone away on the way back, a notification goes on showing the distance and your level. It stops when you arrive, or after ${s.guideMin} minutes.") {
            Box(Modifier.padding(12.dp)) { Segments(listOf("Off", "Keep guiding"), if (s.guideAway) 1 else 0, { on -> if (on == 1) onNotify { vm.configure(vm.settings.copy(guideAway = true)) } else vm.configure(s.copy(guideAway = false)) }) }
        }
        Group("Screen and torch") {
            val awake = listOf(0, 1, 5, 15)
            Pick("Keep the screen on after you last moved", listOf("Off", "1 min", "5 min", "15 min"), awake.indexOf(s.awakeMin)) { vm.configure(s.copy(awakeMin = awake[it])) }
            if (vm.torch.fitted) { Split(); Pick("Torch button", listOf("When dark", "Always", "Never"), s.torch.ordinal) { vm.configure(s.copy(torch = TorchButton.entries[it])) } }
        }
        Advanced {
            val long = listOf(20, 40, 60)
            Pick("Stop lock screen guiding after", long.map { "$it min" }, long.indexOf(s.guideMin)) { vm.configure(s.copy(guideMin = long[it])) }
        }
        Spacer(Modifier.height(30.dp))
    }
}

/** The finer knobs, folded away at the foot of their menu. Opening it brings them into view, since they start below the edge. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Advanced(note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val view = remember { BringIntoViewRequester() }
    val turn by animateFloatAsState(if (open) 90f else 0f, if (LocalStill.current) snap() else spring(.8f, 420f), label = "fold")
    Column(Modifier.bringIntoViewRequester(view)) {
        Group(note = note.takeIf { open }) {
            Row(Modifier.fillMaxWidth().press(depth = .985f) { open = !open; pressed = true }.semantics { stateDescription = if (open) "Open" else "Closed" }.heightIn(min = 52.dp).padding(horizontal = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Say("Advanced", Modifier.weight(1f), weight = 500, lines = 1)
                Glyph(Icon.NEXT, Ink.faint, 18.dp, Modifier.graphicsLayer { rotationZ = turn })
            }
            if (open) { Split(); content() }
        }
    }
    LaunchedEffect(open) { if (open && pressed) { withFrameNanos { }; view.bringIntoView() } }
}

@Composable
fun ParkingPage(vm: WaybackModel, onNotify: (() -> Unit) -> Unit) {
    Page {
        Vehicles(vm, onNotify)
        Group("Garages") {
            vm.sites.forEach { g -> LinkRow(g.name, g.clearanceCm?.let { Clearance.metres(it).calm() }.orEmpty()) { vm.open(Place.GARAGE, g.id) } }
            LinkRow("Add a garage", last = true) { vm.open(Place.GARAGE) }
        }
        Spacer(Modifier.height(30.dp))
    }
}

@Composable
fun PhonePage(vm: WaybackModel, onAllow: () -> Unit) {
    val context = LocalContext.current
    Page {
        Group("Instruments", "Every reading behind the arrow, live. Also opens when you tap the dial.") { LinkRow("Show the readings", last = true) { vm.open(Place.INSTRUMENTS) } }
        Group("Compass", "Keep away from cars, pillars and magnetic cases while you do it.") {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Eight(Modifier.size(56.dp, 92.dp))
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Say(Voice.compass(vm.heading.state), size = 17, weight = 600, color = if (vm.heading.state == CompassState.UNCALIBRATED || vm.heading.state == CompassState.INTERFERENCE) Ink.fault else Ink.white)
                    Say("To calibrate, draw a slow figure eight, tilting your wrist as you go. Four or five passes is enough.", Modifier.padding(top = 3.dp), size = 14, color = Ink.soft)
                }
            }
        }
        val gate = vm.gps.takeIf { it == GpsState.NO_PERMISSION || it == GpsState.APPROXIMATE || it == GpsState.OFF }
        Group("Location", "Saves your spot and points back to it. Only while WAYBACK is open, or while its guiding notification is showing.") {
            Fact("Access", when (gate) { null -> "Precise, while open"; GpsState.OFF -> "Phone location is off"; else -> Voice.gps(gate) }, alarm = gate != null, last = gate == null)
            if (gate != null) LinkRow(if (gate == GpsState.OFF) "Open location settings" else "Allow precise location", last = true) {
                if (gate == GpsState.OFF) runCatching { context.startActivity(Intent(System.ACTION_LOCATION_SOURCE_SETTINGS)) } else onAllow()
            }
        }
        Group("Permissions", "Everything but location is optional, and the app works without it.") {
            Fact("Notifications", if (com.leanderdlima.wayback.notify.Watch.allowed(context)) "Allowed" else "Not allowed")
            Fact("Nearby devices, to link a car", if (CarLink.allowed(context)) "Allowed" else "Not allowed")
            Fact("Vibration", "For touch feedback")
            Fact("Internet", "Not possible")
            Fact("Wi-Fi", "Not possible")
            LinkRow("Open Android's settings", last = true) { runCatching { context.startActivity(Intent(System.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))) } }
        }
        Group("What this phone can do") {
            val p = vm.compass.parts
            Fact("Compass", if (p.magnetometer) "Yes" else "No, direction comes from walking", alarm = !p.magnetometer, tone = Ink.fault)
            Fact("Steady arrow", if (p.gyroscope) "Yes" else "No gyroscope, so it turns more slowly")
            Fact("Floors by air pressure", if (vm.barometer.fitted) "Yes" else "No barometer")
            Fact("Torch", if (vm.torch.fitted) "Yes" else "No")
            Fact("Offers the torch in the dark", if (vm.dusk.fitted) "Yes" else "No light sensor", last = true)
        }
        Spacer(Modifier.height(30.dp))
    }
}

/** Which sensors get a place on the main screen. Live, so you can see what each one says before you pick it. */
@Composable
fun ReadingsPage(vm: WaybackModel) {
    val s = vm.settings
    val view = androidx.compose.ui.platform.LocalView.current
    val on = s.detail == Detail.FULL
    vm.elapsedNow // live, once a second
    Page {
        Group(note = if (on) "Pick up to ${Extra.MOST}. A fifth takes the place of the first." else "Pick one to switch them on.") {
            Extra.entries.forEachIndexed { i, x ->
                val gone = Voice.missing(vm, x)
                val picked = on && x in s.extras && gone == null
                Row(
                    Modifier.fillMaxWidth().press(enabled = gone == null, depth = .985f) {
                        Touch.detent(view)
                        val next = if (!on) listOf(x) else if (picked) s.extras - x else (s.extras.filter { Voice.missing(vm, it) == null } + x).takeLast(Extra.MOST)
                        vm.configure(s.copy(extras = next, detail = if (next.isEmpty()) Detail.STANDARD else Detail.FULL))
                    }.semantics { selected = picked }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (gone == null) Gauge(vm, x, Modifier.padding(end = 14.dp))
                    Column(Modifier.weight(1f)) {
                        Say(x.label, weight = 600, color = if (gone == null) Ink.white else Ink.faint)
                        Say(gone ?: x.about, size = 13, color = Ink.faint)
                    }
                    if (gone == null) Say(Voice.extra(vm, x).second, Modifier.padding(horizontal = 12.dp), size = 14, weight = 600, color = Ink.soft, lines = 1)
                    Box(Modifier.size(24.dp).background(if (picked) Ink.white else Ink.fill, androidx.compose.foundation.shape.CircleShape), Alignment.Center) { if (picked) Glyph(Icon.CHECK, Color.Black, 15.dp) }
                }
                if (i < Extra.entries.lastIndex) Split()
            }
        }
        Group("Plus Code on the main screen", "It shows where you are to within a few metres. Hide it if you share screenshots.") {
            Box(Modifier.padding(12.dp)) { Segments(listOf("Hide", "Show"), if (s.showCode) 1 else 0, { vm.configure(s.copy(showCode = it == 1)) }) }
        }
        Group("Everything else") { LinkRow("All the readings, live", last = true) { vm.open(Place.INSTRUMENTS) } }
        Spacer(Modifier.height(30.dp))
    }
}

/** Everything you feel. Each choice plays itself as you pick it. */
@Composable
fun TouchPage(vm: WaybackModel) {
    val s = vm.settings
    val view = androidx.compose.ui.platform.LocalView.current
    val hand = androidx.compose.runtime.rememberCoroutineScope()
    Page {
        Group("Strength", "Android's own touch feedback has to be on as well. Its strength slider counts too.") {
            Box(Modifier.padding(12.dp)) { Segments(listOf("Off", "Light", "Medium", "Strong"), s.feel.ordinal, { vm.configure(s.copy(feel = Feel.entries[it])); Touch.confirm(view) }) }
        }
        Group("Try it") {
            LinkRow("Facing your car") { Touch.lock(view) }
            LinkRow("Arriving") { hand.launch { Touch.nearly(view); kotlinx.coroutines.delay(720); Touch.arrive(view) } }
            LinkRow("Passing north") { Touch.point(view, true) }
            LinkRow("Something's not right", last = true) { Touch.unsure(view) }
        }
        Group("Dial clicks", "What you feel as the dial turns past the mark. North is the heavy one. Silent while Guide by touch is on.") {
            Box(Modifier.padding(12.dp)) { Segments(listOf("Off", "N E S W", "Every 30°"), s.clicks.ordinal, { vm.configure(s.copy(clicks = Clicks.entries[it])) }) }
        }
        Group("Guide by touch", "Pulses get quicker and harder as you turn towards the car, so you can walk with your eyes up.") {
            Box(Modifier.padding(12.dp)) { Segments(listOf("Off", "On"), if (s.touchGuide) 1 else 0, { vm.configure(s.copy(touchGuide = it == 1)) }) }
        }
        Spacer(Modifier.height(30.dp))
    }
}

/** Settings you judge by looking. The dial stays in view, alive, while the choices scroll under it. */
@Composable
fun DialPage(vm: WaybackModel) {
    val s = vm.settings
    val motion = com.leanderdlima.wayback.dial.rememberMotion(vm, show = true)
    val at = remember { com.leanderdlima.wayback.dial.Place2D() }
    val preview: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { tall ->
        BoxWithConstraints(Modifier.fillMaxWidth().height(tall).clip(RoundedCornerShape(30.dp)).background(Color.Black).clearAndSetSemantics { contentDescription = "Preview of your dial" }, Alignment.Center) {
            val px = with(androidx.compose.ui.platform.LocalDensity.current) { maxWidth.toPx() to maxHeight.toPx() }
            val side = minOf(px.first, px.second) * .92f
            at.centre = Offset(px.first / 2, px.second / 2); at.radius = com.leanderdlima.wayback.dial.ringRadius(side)
            com.leanderdlima.wayback.dial.Light(motion, at, Modifier.fillMaxSize())
            com.leanderdlima.wayback.dial.Dial(motion, s.detail, Modifier.size(minOf(maxWidth, maxHeight) * .92f))
            if (s.detail != Detail.MINIMAL) Box(Modifier.fillMaxSize().padding(vertical = 14.dp)) { Corners({ listOf(if (s.units == Units.METRIC) Voice.Reading("GPS", "±5", "m") else Voice.Reading("GPS", "±17", "ft"), Voice.Reading("Compass", "±4°"), motion.tilt?.let(Voice::lean), motion.course?.let(Voice::heading)) }, 16.dp, motion) }
        }
    }
    val choices: @Composable ColumnScope.() -> Unit = {
        Group("Colour") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp), Arrangement.SpaceBetween) {
                Accent.entries.forEach { a ->
                    val on = a == s.accent
                    val ring by animateFloatAsState(if (on) 1f else 0f, spring(.6f, 420f), label = "ring")
                    Canvas(Modifier.size(32.dp).press(depth = .8f) { vm.configure(s.copy(accent = a)) }.semantics { contentDescription = a.name.named() + if (on) ", selected" else "" }) {
                        val c = Color(a.argb)
                        drawCircle(c, size.minDimension / 2 * (1f - .34f * ring))
                        if (ring > .01f) drawCircle(c, size.minDimension / 2 - 1.dp.toPx(), alpha = ring.coerceIn(0f, 1f), style = Stroke(2.dp.toPx()))
                    }
                }
            }
        }
        Group("Arrow") { Box(Modifier.padding(12.dp)) { Segments(listOf("Ceramic", "Metal", "Colour"), s.finish.ordinal, { vm.configure(s.copy(finish = Finish.entries[it])) }) } }
        Group("Glow") { Box(Modifier.padding(12.dp)) { Segments(listOf("Off", "Soft", "Full"), s.shine.ordinal, { vm.configure(s.copy(shine = Shine.entries[it])) }) } }
        Group("Sun", "Before you park, the light on the dial is where the sun is, so you can check the compass against the sky. It warms and fades as it sets, and then the moon takes over. Off leaves a plain compass.") {
            Box(Modifier.padding(12.dp)) { Segments(listOf("White", "Yellow", "Off"), s.sun.ordinal, { vm.configure(s.copy(sun = com.leanderdlima.wayback.data.SunLight.entries[it])); motion.showSun() }) }
        }
        Group("Motion", "Calm keeps the arrow flat and steady. Still shows eight fixed directions with nothing moving, and switches on by itself if Android's animations are off.") {
            val order = listOf(Movement.SMOOTH, Movement.CALM, Movement.STILL)
            Box(Modifier.padding(12.dp)) { Segments(listOf("Full", "Calm", "Still"), order.indexOf(s.movement), { vm.configure(s.copy(movement = order[it])) }) }
        }
        Group("Readings", "Minimal is only the dial. Full adds the ones you pick under the distance.") {
            Box(Modifier.padding(12.dp)) { Segments(listOf("Minimal", "Standard", "Full"), s.detail.ordinal, { vm.configure(s.copy(detail = Detail.entries[it])) }) }
            Split()
            LinkRow("Pick the readings", last = true) { vm.open(Place.READINGS) }
        }
        Advanced(if (s.movement == Movement.SMOOTH) null else "Bend and tip need Motion on Full.") {
            Pick("Arrow bend", listOf("Firm", "Usual", "Loose"), s.bend.ordinal) { vm.configure(s.copy(bend = com.leanderdlima.wayback.data.Bend.entries[it])) }
            Split()
            Pick("Tip with the phone", listOf("None", "Usual", "More"), s.tip.ordinal) { vm.configure(s.copy(tip = com.leanderdlima.wayback.data.Tip.entries[it])) }
            // Only metal has a glint to sharpen.
            if (s.finish == Finish.METAL) {
                Split()
                Pick("Metal glint", listOf("Soft", "Usual", "Sharp"), s.glint.ordinal) { vm.configure(s.copy(glint = com.leanderdlima.wayback.data.Glint.entries[it])) }
            }
        }
        val plain = com.leanderdlima.wayback.data.Settings()
        val usual = s.copy(accent = plain.accent, finish = plain.finish, shine = plain.shine, sun = plain.sun, movement = plain.movement, bend = plain.bend, tip = plain.tip, glint = plain.glint)
        if (s != usual) Pill("Back to the usual look", { vm.configure(usual) }, Modifier.fillMaxWidth().padding(top = 20.dp), height = 46.dp)
        Spacer(Modifier.height(20.dp))
    }
    BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding()) {
        if (maxWidth > maxHeight) Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), Arrangement.spacedBy(18.dp)) {
            Box(Modifier.weight(1f)) { preview(this@BoxWithConstraints.maxHeight - 12.dp) }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), content = choices)
        } else Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(8.dp))
            preview(minOf(330.dp, this@BoxWithConstraints.maxHeight * .46f))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), content = choices)
        }
    }
}

/** Everything the arrow is made from. The same numbers as around the dial, and the ones behind those. */
@Composable
fun InstrumentsPage(vm: WaybackModel, motion: Motion) {
    var beat by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(250); beat++ } }
    beat
    val units = vm.settings.units
    val g = vm.guidance
    val f = vm.fix
    val (title, detail) = if (vm.leaving) Voice.justParked else Voice.certainty(g, units)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).navigationBarsPadding()) {
        Say(title, Modifier.padding(start = 4.dp, top = 12.dp).semantics { heading() }, size = 24, weight = 600)
        Say(detail, Modifier.padding(start = 4.dp, top = 6.dp), color = Ink.soft)

        val spot = vm.active
        if (spot?.hasPosition == true) Group("Your car") {
            val old = g?.gps == GpsState.STALE
            if (g?.distance != null) Fact(if (old) "Distance, last known" else "Straight line", Readout.distance(g.distance, g.margin ?: 0f, units).toString().calm())
            g?.bearing?.let { Fact("Direction", Voice.facing(it.toInt())) }
            Fact("Saved to within", Readout.error(spot.error, units).calm())
            g?.margin?.let { Fact("With your own error", Readout.error(it, units).calm()) }
            Fact("Arrow good to", if (g?.bearing == null) "No arrow" else if (g.doubt >= 90) "Nothing useful" else "±${g.doubt.toInt().coerceAtLeast(1)}°", alarm = g != null && g.doubt > 60, last = true)
        }
        Group("Position", "Wander is how far GPS strays while your feet are still. It is measured, not claimed.") {
            Fact("GPS", Voice.gps(vm.gps), alarm = vm.gps != GpsState.LIVE && vm.gps != GpsState.SEARCHING)
            if (f != null) {
                Fact("Accuracy", Readout.error(f.accuracy, units).calm(), alarm = f.accuracy > 25f)
                Fact("Last fix", "${Readout.age(f.ageMs(android.os.SystemClock.elapsedRealtime())).calm()} ago")
                if (f.mock) Fact("Source", "A fake-GPS app", alarm = true)
            }
            vm.sats?.let { (used, heard) -> Fact("Satellites", "$used used, $heard heard") }
            vm.sky?.let {
                Fact("Signal strength", "${it.strength} dB-Hz, " + if (it.strength >= 35) "strong" else if (it.strength >= 25) "fair" else "weak", alarm = it.strength < 25)
                Fact("Bands", if (it.dual) "L1 and L5" else "L1")
            }
            if (vm.gps == GpsState.ESTIMATED) Fact("Steps since the last fix", "${vm.strides}")
            Fact("Wander", vm.wander.metres?.let { Readout.error(it.toFloat(), units).calm() } ?: "Stand still a moment", last = true)
        }
        if (vm.barometer.fitted) Group("Height", "From air pressure, which feels a single floor. Weather moves it too, so it stops comparing after about 40 minutes.") {
            fun say(c: Climb?, up: String, down: String) = if (vm.barometer.hpa.isNaN()) "Not known" else if (c == null) "Too long ago" else if (!c.telling) "About level" else "${Voice.span(c, units)} ${if (c.metres > 0) up else down}"
            if (vm.active != null) Fact("Your car", if (vm.heightKnown) say(vm.aboveCar, "below you", "above you") else "Not measured")
            Fact("Since you opened this", say(vm.sinceOpening, "up", "down"))
            Fact("Air pressure", if (vm.barometer.hpa.isNaN()) "Not known" else String.format(Locale.US, "%.2f hPa", vm.barometer.hpa), last = true)
        }
        if (vm.barometer.fitted) Voice.air(vm.airTrend).let { (what, why) ->
            Group("Air, last 24 hours", why) { AirTrace(vm.air, vm.wallNow, Modifier.fillMaxWidth().height(96.dp).padding(16.dp)); Split(); Fact("Trend", what, last = true) }
        }
        Group("Direction", "The gyroscope moves the arrow. Magnetic north keeps correcting it, unless steel is pulling the field out of shape.") {
            val c = vm.compass
            val p = c.parts
            val state = g?.compass ?: vm.heading.state
            val h = vm.trueHeading()
            Fact("Facing", if (h.isNaN()) "Not known" else Voice.facing(h.toInt()))
            Fact("Tilt", if (c.leanZ.isNaN()) "Not known" else Voice.tilt(Attitude.tilt(c.leanX, c.leanY, c.leanZ).toInt()).replaceFirstChar { it.uppercase() })
            Fact("Compass", Voice.compass(state), alarm = state == CompassState.INTERFERENCE || state == CompassState.UNCALIBRATED || state == CompassState.ABSENT, tone = Ink.fault)
            vm.heading.errorDeg?.let { Fact("Compass error", "±${it.toInt()}°") }
            Fact("Steadiness", c.wobble.let { if (it.isNaN()) "Hold still a moment" else String.format(Locale.US, "±%.1f°", it) })
            Fact("Magnetic field", vm.heading.fieldUt?.let { m -> "${m.toInt()} µT" + (vm.heading.expectedUt?.let { ", should be ${it.toInt()}" } ?: "") } ?: "Not known", alarm = vm.heading.state == CompassState.INTERFERENCE, tone = Ink.fault)
            vm.declination?.let { Fact("Magnetic declination", String.format(Locale.US, "%.1f° %s", abs(it), if (it >= 0) "east" else "west")) }
            Fact("Worked out from", when (p.method) { "GYRO + NORTH" -> "Gyroscope and north"; "NONE" -> "Nothing"; else -> p.method.named() }, alarm = p.method == "NONE", last = true, tone = Ink.fault)
        }
        Group("This phone") {
            val p = vm.compass.parts
            Fact("Magnetometer", fitted(p.magnetometer), alarm = !p.magnetometer, tone = Ink.fault)
            fun live(yes: Boolean, hz: Int) = if (!yes) "Not fitted" else if (hz > 0) "$hz readings a second" else "Fitted"
            Fact("Gyroscope", live(p.gyroscope, vm.compass.gyroHz))
            Fact("Accelerometer", live(p.accelerometer, vm.compass.accelHz))
            Fact("Barometer", fitted(vm.barometer.fitted))
            Fact("GPS receiver", fitted(vm.positions.hasGps), alarm = !vm.positions.hasGps, tone = Ink.fault)
            Fact("Drawing the dial", if (motion.drawNs == 0L) "Not measured" else String.format(Locale.US, "%.2f ms", motion.drawNs / 1e6), last = true)
        }
        Spacer(Modifier.height(30.dp))
    }
}

private fun fitted(yes: Boolean) = if (yes) "Fitted" else "Not fitted"

@Composable
private fun Vehicles(vm: WaybackModel, onNotify: (() -> Unit) -> Unit) {
    val context = LocalContext.current
    var pick by remember { mutableStateOf<List<CarLink.Device>?>(null) }
    val show = { onNotify { pick = CarLink.paired(context) } }
    val askBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) show() else pick = emptyList() }
    var draft by rememberSaveable(stateSaver = carSaver) { mutableStateOf<Vehicle?>(null) }
    var height by rememberSaveable { mutableStateOf("") }
    fun edit(v: Vehicle) { draft = v; pick = null; height = v.heightCm?.let { Clearance.metres(it).removeSuffix(" M") }.orEmpty() }
    Group("Cars", "Link a car's Bluetooth and WAYBACK asks \"Parked here?\" when you switch it off. It never saves by itself. With its height, and the garage's, it also warns you when it's tight.") {
        vm.vehicles.forEach { v -> LinkRow(v.name, listOfNotNull(v.plate.ifBlank { null }, v.bluetoothName?.let { "Linked" }, v.heightCm?.let { Clearance.metres(it).calm() }).joinToString(", ")) { edit(v) } }
        val d = draft
        if (d == null) LinkRow("Add a car", last = true) { edit(Vehicle(name = "")) }
        else Column(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) {
            Entry("Name", d.name, "The white one", caps = false, max = Limits.NAME) { draft = d.copy(name = it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Entry("Plate", d.plate, "Optional", Modifier.weight(1f)) { draft = d.copy(plate = it) }
                Entry("Height in metres", height, "1.65", Modifier.weight(1f), max = 6, number = true) { height = it }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.fill)) {
                val found = pick
                when {
                    d.bluetooth != null -> LinkRow("Linked to ${d.bluetoothName ?: "Bluetooth"}", "Unlink", last = true) { draft = d.copy(bluetooth = null, bluetoothName = null) }
                    found == null -> LinkRow("Ask when I switch it off", "Bluetooth", last = true) { if (CarLink.allowed(context)) show() else askBluetooth.launch(android.Manifest.permission.BLUETOOTH_CONNECT) }
                    found.isEmpty() -> Say(if (CarLink.allowed(context)) "No paired devices. Switch Bluetooth on and pair with the car first." else "WAYBACK needs the nearby devices permission to see your car.", Modifier.padding(16.dp), size = 14, color = Ink.soft)
                    else -> { Say("Which one is the car?", Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp), size = 13, color = Ink.faint); found.forEachIndexed { i, k -> LinkRow(k.name, if (k.car) "Car" else "", last = i == found.lastIndex) { draft = d.copy(bluetooth = k.address, bluetoothName = k.name.take(Limits.NAME)); pick = null } } }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Cancel", { draft = null }, Modifier.weight(1f), height = 46.dp)
                Pill("Save", { vm.saveVehicle(d.copy(name = d.name.trim(), heightCm = Clearance.parse(height))); draft = null }, Modifier.weight(1f), Tone.WHITE, 46.dp, enabled = d.name.isNotBlank())
            }
            if (d.id != 0L) HoldPill("Delete car", { vm.deleteVehicle(d.id); draft = null }, Modifier.fillMaxWidth(), height = 46.dp, danger = true)
        }
    }
}

@Composable
private fun Eight(modifier: Modifier) = Canvas(modifier) {
    val n = 64
    var last: Offset? = null
    for (i in 0..n) {
        val t = 2 * PI * i / n
        val p = Offset(center.x + (size.width / 2 - 4) * sin(2 * t).toFloat() * .8f, center.y + (size.height / 2 - 4) * cos(t).toFloat())
        last?.let { drawLine(if (i < 14) Ink.accent else Color.White.copy(alpha = .35f), it, p, 3.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round) }
        last = p
    }
}
