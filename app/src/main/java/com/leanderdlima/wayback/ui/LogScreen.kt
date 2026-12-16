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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.Place
import com.leanderdlima.wayback.Voice
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.Geo
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.data.Source
import com.leanderdlima.wayback.data.Spot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun stamp(ms: Long, seconds: Boolean = false): String =
    SimpleDateFormat(if (seconds) "dd MMM yyyy HH:mm:ss" else "dd MMM HH:mm", Locale.ENGLISH).format(Date(ms)).uppercase()

@Composable
fun LogScreen(vm: WaybackModel) = Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
    TopBar("L-01", "PARKING LOG", vm::back) { Label("${vm.spots.size} ON FILE") }
    if (vm.spots.isEmpty()) {
        Spacer(Modifier.height(24.dp))
        Body("Nothing here yet.", size = 22, weight = 600)
        Spacer(Modifier.height(8.dp))
        Body("Each place you park lands here, newest first. You can point the arrow back at any of them.", color = pal.muted)
        Spacer(Modifier.height(16.dp))
        Console(Voice.HISTORY_EMPTY)
        return@Column
    }
    LazyColumn(Modifier.weight(1f)) {
        items(vm.spots, key = { it.id }) { s -> LogLine(s) { vm.open(Place.RECORD, s.id) } }
    }
    if (vm.spots.any { !it.active }) HoldKey("HOLD TO CLEAR HISTORY", vm::clearHistory, Modifier.fillMaxWidth().padding(vertical = 12.dp))
}

@Composable
private fun LogLine(s: Spot, onOpen: () -> Unit) {
    val view = LocalView.current
    Column(Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { Touch.down(view); onOpen() }) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            if (s.active) Tag(s.serial, fill = pal.signal, on = pal.onSignal) else Tag(s.serial, fill = pal.surface, on = pal.ink)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row {
                    Label(stamp(s.created), Modifier.weight(1f), color = pal.ink)
                    Label(
                        when { s.active -> "ACTIVE"; s.foundAt != null -> "FOUND ${Readout.age(s.foundAt - s.created)}"; else -> "CLOSED" },
                        color = if (s.active) pal.signal else pal.muted,
                    )
                }
                BasicText(s.garage.short().ifEmpty { "No garage details" }, style = if (s.garage.short().isEmpty()) sans(16, 450, pal.muted) else mono(18, pal.ink, 600), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (s.hasPosition) CodeStrip(s.code!!, s.error, size = 13) else Label("NO COORDINATES")
                if (s.garage.notes.isNotBlank()) Body(s.garage.notes, size = 13, color = pal.muted)
            }
        }
        Rule(dotted = true)
    }
}

@Composable
fun RecordScreen(vm: WaybackModel, id: Long) {
    val s = vm.spots.firstOrNull { it.id == id }
    if (s == null) { LaunchedEffect(Unit) { if (vm.here.id == id) vm.back() }; return }
    val units = vm.settings.units
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        TopBar("L-02", "RECORD", vm::back) { if (s.active) Tag(s.serial, fill = pal.signal, on = pal.onSignal) else Tag(s.serial) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 18.dp)) {
            Pillar(s.garage, big = true, place = vm.sites.firstOrNull { it.id == s.site }?.name?.uppercase(), onEdit = { vm.open(Place.NOTES, id) })
            Spacer(Modifier.height(22.dp))
            if (s.hasPosition) {
                Label("PLUS CODE")
                CodeStrip(s.code!!, s.error, size = 30)
                Spacer(Modifier.height(10.dp))
                CodeKeys(s.lat!!, s.lon!!, s.error, s)
                Spacer(Modifier.height(14.dp))
            }
            Row2("PARKED", stamp(s.created, seconds = true))
            if (s.foundAt != null) Row2("FOUND", stamp(s.foundAt, seconds = true))
            if (s.foundAt != null) Row2("DURATION", Readout.age(s.foundAt - s.created))
            vm.vehicles.firstOrNull { it.id == s.vehicle }?.let { Row2("CAR", it.name.uppercase()) }
            if (s.hasPosition) {
                Row2("COORDINATES", "${Readout.lat(s.lat!!)} ${Readout.lon(s.lon!!)}")
                s.accuracy?.let { Row2("GPS ACCURACY", Readout.error(it, units)) }
                Row2("MEASURED BY", when (s.source) {
                    Source.LAST_KNOWN -> "LAST KNOWN, ${Readout.age(s.fixAgeMs)} OLD"
                    Source.CODE -> "TYPED PLUS CODE"
                    else -> "GPS, ${s.readings} READING${if (s.readings == 1) "" else "S"}"
                })
                if (s.refined) Row2("MOVED BY HAND", "${Readout.distance(Geo.distance(s.sensorLat!!, s.sensorLon!!, s.lat, s.lon), 0f, units)} FROM GPS")
                if (s.refined) Row2("GPS SAID", "${Readout.lat(s.sensorLat!!)} ${Readout.lon(s.sensorLon!!)}")
                if (s.mock) Row2("WARNING", "FAKE GPS APP", alarm = true)
            } else Row2("COORDINATES", "NONE")
            s.heading?.let { Row2("PHONE FACING", "${Geo.degrees(it)}° ${Geo.cardinal(it)}") }
        }
        if (s.active) Key("Way back", vm::home, Modifier.fillMaxWidth(), loud = true, height = 58.dp, code = "GO")
        else if (vm.active == null) Key("Point me there", { vm.setDestination(id) }, Modifier.fillMaxWidth(), loud = true, height = 58.dp, code = "GO")
        else HoldKey("POINT ME THERE INSTEAD", { vm.setDestination(id) }, Modifier.fillMaxWidth(), holding = "HOLD TO REPLACE ${vm.active!!.serial}", height = 58.dp)
        Row(Modifier.padding(top = 10.dp, bottom = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Key("EDIT DETAILS", { vm.open(Place.NOTES, id) }, Modifier.weight(1f), height = 44.dp)
            HoldKey("DELETE", { vm.delete(id) }, Modifier.weight(1f), holding = "HOLD TO DELETE")
        }
    }
}

@Composable
fun Row2(name: String, value: String, alarm: Boolean = false) = Column {
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), Arrangement.SpaceBetween) {
        Label(name)
        Spacer(Modifier.width(16.dp))
        BasicText(value, Modifier.weight(1f, fill = false), mono(12, if (alarm) pal.signal else pal.ink).merge(androidx.compose.ui.text.TextStyle(textAlign = androidx.compose.ui.text.style.TextAlign.End)))
    }
    Rule(dotted = true)
}
