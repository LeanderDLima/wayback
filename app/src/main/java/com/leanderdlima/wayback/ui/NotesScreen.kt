package com.leanderdlima.wayback.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.Place
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.data.Clearance
import com.leanderdlima.wayback.data.Garage
import com.leanderdlima.wayback.data.GarageMemory
import com.leanderdlima.wayback.data.Limits
import com.leanderdlima.wayback.data.Site
import com.leanderdlima.wayback.data.Vehicle

/** Everything written on the wall. Saved on every keystroke, so there is nothing to lose. */
@Composable
fun NotesScreen(vm: WaybackModel, id: Long, onNotify: (() -> Unit) -> Unit) {
    val spot = vm.spot(id)
    if (spot == null) { LaunchedEffect(Unit) { vm.home() }; return }
    var g by remember(id) { mutableStateOf(spot.garage) }
    fun set(next: Garage) { g = next; vm.edit(id, next) }
    val site = vm.sites.firstOrNull { it.id == spot.site }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).imePadding()) {
        TopBar("G-01", "GARAGE DETAILS", vm::back) { Label(spot.serial) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            val offers = remember(vm.spots.size, spot.lat, spot.lon) { GarageMemory.offers(vm.spots, spot.lat, spot.lon, id) }
            if (offers.isNotEmpty() && g.level.isBlank() && g.zone.isBlank()) {
                SectionHead("G-02", "SAME AS LAST TIME?")
                offers.forEach { o ->
                    LineKey(o.garage.entries().joinToString(" · ") { it.second }, if (o.near) "THIS PLACE" else stamp(o.from.created)) {
                        set(g.copy(level = o.garage.level, zone = o.garage.zone, entrance = g.entrance.ifBlank { o.garage.entrance }))
                    }
                }
            }
            SectionHead("G-03", "ON THE WALL", trailing = "ALL OPTIONAL")
            Pick("LEVEL", g.level, site?.levelList().orEmpty().ifEmpty { LEVELS }, middle = true) { set(g.copy(level = it)) }
            Pick("ZONE", g.zone, ZONES) { set(g.copy(zone = it)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Entry("ROW", g.row, "14", Modifier.weight(1f)) { set(g.copy(row = it)) }
                Entry("PILLAR", g.pillar, "C-08", Modifier.weight(1f)) { set(g.copy(pillar = it)) }
                Entry("SLOT", g.slot, "142", Modifier.weight(1f)) { set(g.copy(slot = it)) }
            }
            Spacer(Modifier.height(16.dp))
            Pick("ENTRANCE", g.entrance, site?.doorList().orEmpty().ifEmpty { DOORS }) { set(g.copy(entrance = it)) }
            Entry("NOTES", g.notes, "Near the blue lift", notes = true) { set(g.copy(notes = it)) }

            SectionHead("G-04", "WHICH GARAGE")
            if (vm.sites.isNotEmpty()) {
                Chips(vm.sites.map { it.name }, site?.name.orEmpty(), "Garage") { n -> vm.useSite(id, vm.sites.firstOrNull { it.name == n }?.id) }
                Spacer(Modifier.height(8.dp))
                if (site != null && site.notes.isNotBlank()) Body(site.notes, size = 14, color = pal.muted)
            } else Hint("Save the places you use a lot. WAYBACK then knows their levels when you park there again.")
            Spacer(Modifier.height(10.dp))
            if (site == null) Key("SAVE THIS GARAGE", { vm.open(Place.GARAGE, -id) }, Modifier.fillMaxWidth(), height = 44.dp)
            else Key("EDIT ${site.name.uppercase()}", { vm.open(Place.GARAGE, site.id) }, Modifier.fillMaxWidth(), height = 44.dp)

            if (vm.vehicles.isNotEmpty()) {
                SectionHead("G-05", "WHICH CAR")
                Chips(vm.vehicles.map { it.name }, vm.vehicles.firstOrNull { it.id == spot.vehicle }?.name.orEmpty(), "Vehicle") { n -> vm.useVehicle(id, vm.vehicles.firstOrNull { it.name == n }?.id) }
                Tight(vm, spot)
            }

            if (spot.active) {
                SectionHead("G-06", "PARKING RUNS OUT", trailing = spot.remindAt?.let { "AT ${stamp(it).takeLast(5)}" })
                val hours = listOf("OFF" to 0L, "30 MIN" to 30L, "1 H" to 60L, "2 H" to 120L, "3 H" to 180L, "4 H" to 240L, "6 H" to 360L, "8 H" to 480L)
                Chips(hours.map { it.first }, if (spot.remindAt == null) "OFF" else "", "Reminder") { pick ->
                    val min = hours.firstOrNull { it.first == pick }?.second ?: 0
                    if (min == 0L) vm.remind(id, null) else onNotify { vm.remind(id, System.currentTimeMillis() + min * 60_000) }
                }
                Hint("Counted from now. You get a notification, even if WAYBACK is closed. Android may deliver it a few minutes late.")
            }

            SectionHead("G-07", "POSITION", trailing = if (spot.refined) "MOVED BY HAND" else null)
            if (spot.hasPosition) {
                CodeStrip(spot.code!!, spot.error, size = 20)
                Label("${Readout.lat(spot.lat!!)}  ${Readout.lon(spot.lon!!)}", Modifier.padding(vertical = 4.dp), maxLines = 2)
            } else Body("No coordinates on this record.", color = pal.muted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (spot.hasPosition) Key("MOVE THE POINT", { vm.open(Place.MOVE, id) }, Modifier.weight(1f), height = 44.dp)
                if (spot.active) HoldKey("TAKE IT AGAIN", { vm.retake(id); vm.home() }, Modifier.weight(1f), holding = "HOLD, AT THE CAR", height = 44.dp)
            }
            Spacer(Modifier.height(20.dp))
        }
        Key("Done", vm::back, Modifier.fillMaxWidth().padding(vertical = 12.dp), loud = true, height = 58.dp, code = if (g.isEmpty) null else "STORED")
    }
}

@Composable
fun Hint(text: String) = Body(text, Modifier.padding(top = 8.dp), color = pal.muted, size = 13)

/** A row you can press: something on the left, a remark on the right. */
@Composable
fun LineKey(text: String, remark: String, onClick: () -> Unit) {
    val view = LocalView.current
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).frame(pal.line)
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { Touch.down(view); onClick() }
            .padding(horizontal = 12.dp).heightIn(min = 48.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        Label(text, Modifier.weight(1f), color = pal.ink)
        Label(remark)
    }
}

/**
 * A garage you use often. A positive [id] edits one, zero starts empty, and a negative one starts from that parking record.
 */
@Composable
fun GarageScreen(vm: WaybackModel, id: Long) {
    val from = if (id < 0) vm.spot(-id) else null
    var s by remember(id) {
        mutableStateOf(vm.sites.firstOrNull { it.id == id } ?: Site(name = "", levels = from?.garage?.level.orEmpty(), doors = from?.garage?.entrance.orEmpty(), lat = from?.lat, lon = from?.lon))
    }
    var height by remember(id) { mutableStateOf(s.clearanceCm?.let { Clearance.metres(it).removeSuffix(" M") }.orEmpty()) }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).imePadding()) {
        TopBar("G-08", if (s.id == 0L) "NEW GARAGE" else "GARAGE", vm::back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 18.dp), Arrangement.spacedBy(16.dp)) {
            Entry("NAME", s.name, "Dubai Mall, Cinema side", caps = false, max = Limits.NAME) { s = s.copy(name = it) }
            Entry("LEVELS, IN LIFT ORDER", s.levels, "P3, P2, P1, G", max = 120) { s = s.copy(levels = it) }
            Entry("ENTRANCES", s.doors, "Cinema, Fashion Avenue", max = 120) { s = s.copy(doors = it) }
            Entry("HEIGHT LIMIT, METRES", height, "2.10", max = 6) { height = it }
            if (height.isNotBlank() && Clearance.parse(height) == null) Label("THAT IS NOT A HEIGHT", color = pal.signal)
            Entry("NOTES", s.notes, "Validate the ticket at the desk", notes = true) { s = s.copy(notes = it) }
            Label(if (s.lat != null) "RECOGNISED WITHIN 400 M OF ${Readout.lat(s.lat!!)} ${Readout.lon(s.lon!!)}" else "NO POSITION, SO YOU PICK IT BY HAND", maxLines = 3)
            vm.fix?.let { f -> if (s.lat == null) Key("IT IS WHERE I AM NOW", { s = s.copy(lat = f.lat, lon = f.lon) }, Modifier.fillMaxWidth(), height = 44.dp) }
            if (s.id != 0L) HoldKey("DELETE GARAGE", { vm.deleteSite(s.id); vm.back() }, Modifier.fillMaxWidth())
        }
        Key("Save garage", {
            val key = vm.saveSite(s.copy(name = s.name.trim(), clearanceCm = Clearance.parse(height)))
            if (from != null) vm.useSite(from.id, key)
            vm.back()
        }, Modifier.fillMaxWidth().padding(vertical = 12.dp), loud = s.name.isNotBlank(), enabled = s.name.isNotBlank(), height = 58.dp)
    }
}

@Composable
fun VehicleList(vm: WaybackModel) {
    var draft by remember { mutableStateOf<Vehicle?>(null) }
    var height by remember { mutableStateOf("") }
    fun edit(v: Vehicle) { draft = v; height = v.heightCm?.let { Clearance.metres(it).removeSuffix(" M") }.orEmpty() }
    vm.vehicles.forEach { v -> LineKey(v.name.uppercase(), listOfNotNull(v.plate.ifBlank { null }, v.heightCm?.let { Clearance.metres(it) }).joinToString(" · ")) { edit(v) } }
    val d = draft
    if (d == null) Key("ADD A CAR", { edit(Vehicle(name = "")) }, Modifier.fillMaxWidth(), height = 44.dp)
    else Column(Modifier.frame(pal.line).padding(12.dp), Arrangement.spacedBy(12.dp)) {
        Entry("NAME", d.name, "The white one", caps = false, max = Limits.NAME) { draft = d.copy(name = it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Entry("PLATE", d.plate, "Optional", Modifier.weight(1f)) { draft = d.copy(plate = it) }
            Entry("HEIGHT, METRES", height, "1.65", Modifier.weight(1f), max = 6) { height = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Key("CANCEL", { draft = null }, Modifier.weight(1f), height = 44.dp)
            Key("SAVE", { vm.saveVehicle(d.copy(name = d.name.trim(), heightCm = Clearance.parse(height))); draft = null }, Modifier.weight(1f), height = 44.dp, enabled = d.name.isNotBlank())
        }
        if (d.id != 0L) HoldKey("DELETE CAR", { vm.deleteVehicle(d.id); draft = null }, Modifier.fillMaxWidth())
    }
}
