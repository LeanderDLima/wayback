package com.leanderdlima.wayback.ui

import android.content.Intent
import android.provider.Settings as System
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.BuildConfig
import com.leanderdlima.wayback.Place
import com.leanderdlima.wayback.Voice
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.CompassState
import com.leanderdlima.wayback.core.GpsState
import com.leanderdlima.wayback.core.Units
import com.leanderdlima.wayback.data.Clearance
import com.leanderdlima.wayback.data.Movement
import com.leanderdlima.wayback.data.North
import com.leanderdlima.wayback.data.Skin
import com.leanderdlima.wayback.pixel.Motion
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SettingsScreen(vm: WaybackModel, motion: Motion, onAllow: () -> Unit, onNotify: (() -> Unit) -> Unit) {
    val context = LocalContext.current
    val s = vm.settings
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::export) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::import) }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        TopBar("S-01", "SETTINGS", vm::back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            SectionHead("S-02", "DISPLAY")
            Selector(Skin.entries.map { it.name }, s.skin.ordinal, { vm.configure(s.copy(skin = Skin.entries[it])) })
            Hint("Day is for open-air car parks at noon. Night is all red, so your eyes stay used to the dark.")

            Spacer(Modifier.height(14.dp))
            Selector(listOf("COMPASS MOVES", "COMPASS STILL"), s.movement.ordinal, { vm.configure(s.copy(movement = Movement.entries[it])) })
            Hint("Still shows eight fixed directions and words, with nothing turning. It switches on by itself if Android's animations are off.")

            SectionHead("S-03", "DISTANCE")
            Selector(listOf("METRES / KM", "FEET / MILES"), s.units.ordinal, { vm.configure(s.copy(units = Units.entries[it])) })

            SectionHead("S-04", "NORTH", trailing = vm.declination?.let { String.format(Locale.US, "DECLINATION %.1f° %s", abs(it), if (it >= 0) "E" else "W") })
            Selector(listOf("TRUE", "MAGNETIC"), s.north.ordinal, { vm.configure(s.copy(north = North.entries[it])) })
            Hint("Changes the numbers and the dial's N. The arrow points at your car either way.")

            SectionHead("S-05", "WHILE PARKED")
            Selector(listOf("NO NOTIFICATION", "NOTIFICATION"), if (s.parkedNotice) 1 else 0, { on -> if (on == 1) onNotify { vm.configure(vm.settings.copy(parkedNotice = true)) } else vm.configure(s.copy(parkedNotice = false)) })
            Hint("Shows your level and how long you have been parked. Nothing runs in the background for it: Android draws the clock.")

            SectionHead("S-06", "GARAGES")
            vm.sites.forEach { g -> LineKey(g.name.uppercase(), g.clearanceCm?.let { "LIMIT ${Clearance.metres(it)}" }.orEmpty()) { vm.open(Place.GARAGE, g.id) } }
            Key("ADD A GARAGE", { vm.open(Place.GARAGE) }, Modifier.fillMaxWidth(), height = 44.dp)

            SectionHead("S-07", "CARS")
            VehicleList(vm)
            Hint("Give a car and a garage their heights, and WAYBACK warns you when it is tight.")

            SectionHead("S-08", "COMPASS CALIBRATION", trailing = Voice.compass(vm.heading.state))
            Row(verticalAlignment = Alignment.CenterVertically) {
                FigureEight(Modifier.size(76.dp, 96.dp))
                Spacer(Modifier.width(16.dp))
                Body(
                    "Hold the phone flat and draw a slow figure eight, tilting your wrist as you go. Four or five passes is enough. " +
                        "Keep away from cars, pillars and magnetic cases while you do it.",
                    Modifier.weight(1f), size = 14,
                )
            }

            SectionHead("S-09", "SENSORS")
            Row2("COMPASS", vm.compass.parts.method, alarm = vm.compass.parts.method == "NONE")
            Row2("MAGNETOMETER", present(vm.compass.parts.magnetometer), alarm = !vm.compass.parts.magnetometer)
            Row2("FIELD STRENGTH", vm.heading.fieldUt?.let { "${it.toInt()} µT" } ?: "---", alarm = vm.heading.state == CompassState.INTERFERENCE)
            Row2("GYROSCOPE", present(vm.compass.parts.gyroscope))
            Row2("ACCELEROMETER", present(vm.compass.parts.accelerometer))
            Row2("GPS RECEIVER", present(vm.positions.hasGps), alarm = !vm.positions.hasGps)
            Row2("HEADING ERROR", vm.heading.errorDeg?.let { "±${it.toInt()}°, SAYS THE PHONE" } ?: "NOT REPORTED")
            Row2("INSTRUMENT REDRAW", if (motion.rasterNs == 0L) "---" else String.format(Locale.US, "%.2f MS", motion.rasterNs / 1e6))

            SectionHead("S-10", "LOCATION ACCESS")
            val gate = vm.gps.takeIf { it == GpsState.NO_PERMISSION || it == GpsState.APPROXIMATE || it == GpsState.OFF }
            Row2("STATUS", when (gate) { null -> "PRECISE, WHILE OPEN"; GpsState.OFF -> "PHONE LOCATION IS OFF"; else -> Voice.gps(gate) }, alarm = gate != null)
            Hint("Used to save your spot and to point back at it, only while WAYBACK is on screen. It never runs in the background.")
            if (gate != null) {
                Spacer(Modifier.height(10.dp))
                Key(if (gate == GpsState.OFF) "OPEN LOCATION SETTINGS" else "ALLOW PRECISE LOCATION", {
                    if (gate == GpsState.OFF) runCatching { context.startActivity(Intent(System.ACTION_LOCATION_SOURCE_SETTINGS)) } else onAllow()
                }, Modifier.fillMaxWidth(), height = 44.dp)
            }

            SectionHead("S-11", "YOUR DATA", trailing = "${vm.spots.size} RECORDS")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Key("EXPORT", {
                    runCatching { export.launch("wayback-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())}.json") }
                }, Modifier.weight(1f), height = 44.dp, enabled = vm.spots.isNotEmpty())
                Key("IMPORT", { runCatching { import.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) } }, Modifier.weight(1f), height = 44.dp)
            }
            vm.fileResult?.let { Console(it, Modifier.padding(top = 10.dp), color = pal.ink) }
            Hint("Records live on this phone only. An export is a plain file you can read, so it also shows where you parked.")
            Spacer(Modifier.height(10.dp))
            HoldKey("HOLD TO ERASE ALL DATA", vm::eraseEverything, Modifier.fillMaxWidth())

            SectionHead("S-12", "ABOUT")
            var taps by remember { mutableIntStateOf(0) }
            Column(Modifier.clickable(remember { MutableInteractionSource() }, null) { taps++ }) {
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Wordmark(parked = vm.active != null)
                    Label(BuildConfig.VERSION_NAME, color = pal.ink)
                }
                Rule(dotted = true)
                Row2("INTERNET PERMISSION", "NONE")
                Row2("ACCOUNTS, ADS, TRACKING", "NONE")
                Row2("LICENCE", "GPL-3.0")
                Row2("FONTS", "INTER TIGHT, GEIST MONO, DEPARTURE MONO")
            }
            Console(if (taps < 5) "IT POINTS AT YOUR CAR. THAT IS ALL IT DOES." else Voice.plate[(taps / 5 - 1) % Voice.plate.size], Modifier.padding(vertical = 14.dp))
        }
    }
}

private fun present(yes: Boolean) = if (yes) "FITTED" else "NOT FITTED"

@Composable
private fun FigureEight(modifier: Modifier) {
    val ink = pal.ink
    val head = pal.signal
    Canvas(modifier) {
        val u = 3.dp.toPx()
        val n = 44
        for (i in 0 until n) {
            val t = 2 * PI * i / n
            val x = center.x + (size.width / 2 - u) * sin(2 * t).toFloat() * .5f
            val y = center.y + (size.height / 2 - u) * cos(t).toFloat()
            drawRect(if (i < 5) head else ink, Offset(x - u / 2, y - u / 2), Size(u, u))
        }
    }
}
