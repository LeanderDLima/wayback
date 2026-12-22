package com.leanderdlima.wayback.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import com.leanderdlima.wayback.Place
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.Geo
import com.leanderdlima.wayback.core.GpsState
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.data.Limits
import com.leanderdlima.wayback.data.Pin
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.notify.Pictures
import java.io.File

private val NAMES = listOf("Hotel", "Tent", "Campsite", "Gate", "Stage", "Meet here", "Friends")

/** Everything worth walking back to that is not the car. */
@Composable
fun PlacesPage(vm: WaybackModel) {
    var name by rememberSaveable { mutableStateOf("") }
    val f = vm.fix?.takeIf { vm.gps == GpsState.LIVE || vm.gps == GpsState.WEAK }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp)) {
        Group("Save where you are", if (f == null) "Waiting for GPS. It needs a position to save." else "GPS is good to ${Readout.error(f.accuracy, vm.settings.units).calm()} here. Your parked car stays as it is.") {
            Column(Modifier.padding(12.dp), Arrangement.spacedBy(12.dp)) {
                Entry("Name", name, "Hotel", caps = false, max = Limits.NAME) { name = it }
                Chips(NAMES, name.takeIf { it in NAMES }.orEmpty(), "Name") { name = it }
                Pill("Save this place", { vm.savePin(name.trim().ifEmpty { "Place ${vm.pins.size + 1}" }); name = "" }, Modifier.fillMaxWidth(), Tone.WHITE, enabled = f != null)
            }
        }
        if (vm.pins.isNotEmpty()) Group("Saved places") {
            vm.pins.forEachIndexed { i, p ->
                val far = vm.fix?.let { "${Readout.distance(Geo.distance(it.lat, it.lon, p.lat, p.lon), 0f, vm.settings.units).toString().calm()} ${Geo.cardinal(Geo.bearing(it.lat, it.lon, p.lat, p.lon))}" }.orEmpty()
                LinkRow(p.name, if (vm.aim?.id == p.id) "Pointing there" else far, last = i == vm.pins.lastIndex) { vm.open(Place.PLACE, p.id) }
            }
        } else Hint("Your hotel, a tent, the gate you came in by. The arrow can point at any of them, and it turns white so you never mix them up with the car.", Modifier.padding(top = 16.dp))
        Group("Find each other") { LinkRow("Show where I am as a QR code", last = true) { vm.open(Place.CODE) } }
    }
}

@Composable
fun PlacePage(vm: WaybackModel, id: Long) {
    val p = if (id == 0L) vm.offered else vm.pins.firstOrNull { it.id == id }
    if (p == null) { LaunchedEffect(Unit) { if (vm.here.place == Place.PLACE) vm.back() }; return }
    var name by remember(id) { mutableStateOf(p.name) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp), Arrangement.spacedBy(12.dp)) {
        if (id == 0L) Say("Somebody shared a place with you", Modifier.padding(top = 12.dp, start = 4.dp), size = 20, weight = 600)
        Entry("Name", name, "Hotel", Modifier.padding(top = 6.dp), caps = false, max = Limits.NAME) { name = it; if (id != 0L && it.isNotBlank()) vm.rename(p, it.trim()) }
        Pill("Point me there", { if (id == 0L) vm.accept(name.trim().ifEmpty { "Shared place" }) else vm.aimAt(p) }, Modifier.fillMaxWidth(), Tone.WHITE, 58.dp)
        Group("Plus Code") {
            CodeText(p.code, p.accuracy, Modifier.padding(start = 16.dp, top = 15.dp, bottom = 12.dp), 26)
            CodeKeys(p.lat, p.lon, p.accuracy, null, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), p.name)
        }
        if (id != 0L) {
            Scan(p)
            HoldPill("Delete this place", { vm.deletePin(p) }, Modifier.fillMaxWidth(), holding = "Hold to delete", height = 46.dp, danger = true)
        }
    }
}

/** A point another phone can pick up with its camera. Works in a basement, a desert and a festival with no signal. */
@Composable
fun Scan(p: Pin) = Group("Show this to a friend", "They point their phone's camera at it and open it in WAYBACK or any map app. Nothing is sent, so it needs no signal.") {
    Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { Qr(p.geo(), Modifier.widthIn(max = 250.dp).fillMaxWidth()) }
}

@Composable
private fun Qr(text: String, modifier: Modifier) {
    val grid = remember(text) { Encoder.encode(text, ErrorCorrectionLevel.M, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")).matrix }
    // Black on white with a quiet edge: cameras need that, whatever the rest of the app looks like.
    Canvas(modifier.aspectRatio(1f).clip(RoundedCornerShape(22.dp)).background(Color.White).semantics { contentDescription = "QR code with this place" }) {
        val n = grid.width; val u = size.width / (n + 8f)
        fun eye(x: Int, y: Int) = (x < 7 && (y < 7 || y >= n - 7)) || (x >= n - 7 && y < 7)
        for (y in 0 until n) for (x in 0 until n) if (grid[x, y].toInt() == 1 && !eye(x, y)) drawRect(Color.Black, Offset((x + 4) * u, (y + 4) * u), Size(u + .4f, u + .4f))
        for ((ex, ey) in listOf(0 to 0, n - 7 to 0, 0 to n - 7)) {
            fun box(i: Float, c: Color, r: Float) = drawRoundRect(c, Offset((ex + 4 + i) * u, (ey + 4 + i) * u), Size((7 - 2 * i) * u, (7 - 2 * i) * u), CornerRadius(r * u))
            box(0f, Color.Black, 1.6f); box(1f, Color.White, .9f); box(2f, Color.Black, .8f)
        }
    }
}

/** Makes the park card and hands it to Android's share sheet. */
fun shareCard(c: Context, vm: WaybackModel, s: Spot) = runCatching {
    val file = File(File(c.cacheDir, "cards").apply { mkdirs() }, "WAYBACK-${s.serial}.png")
    file.outputStream().use { Pictures.card(c, s, vm.sites.firstOrNull { it.id == s.site }?.name, vm.cost(s)).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(c, c.packageName + ".files", file)
    c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = android.content.ClipData.newRawUri(null, uri) }, null))
}

/** The phone is about to die. What is on the wall is all you need, so it is all there is, as large as it goes. */
@Composable
fun LowBattery(percent: Int, s: Spot, onOk: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onOk)
    Column(
        Modifier.fillMaxSize().background(Color.Black).clickable(remember { MutableInteractionSource() }, null, enabled = false) {}.windowInsetsPadding(WindowInsets.safeDrawing).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Say("$percent% battery left. Remember this:", Modifier.padding(top = 20.dp), size = 20, weight = 600, color = Ink.unsure, align = TextAlign.Center)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.Center, Alignment.CenterHorizontally) {
            s.garage.signs().forEachIndexed { i, (n, v) ->
                Say(n, Modifier.padding(top = if (i == 0) 0.dp else 14.dp), size = 16, color = Ink.faint)
                val room = (if (i == 0) 150 else 76) * 5 / maxOf(5, v.length)
                Say(v, size = if (i == 0) minOf(room, 150) else room, weight = 700, lines = 1)
            }
        }
        Pill("Got it", onOk, Modifier.fillMaxWidth(), Tone.WHITE, 60.dp)
    }
}

/** Everything on screen in one dim red. Red light leaves eyes that are used to the dark alone. */
fun Modifier.nightRed(on: Boolean): Modifier = if (!on) this else drawWithContent {
    // Brightness becomes red and nothing else, so white text is the brightest red and a blue warning is still seen.
    val m = ColorMatrix(floatArrayOf(.34f, .34f, .12f, 0f, 0f, .02f, .02f, .01f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
    drawIntoCanvas { c -> c.saveLayer(Rect(Offset.Zero, size), Paint().apply { colorFilter = ColorFilter.colorMatrix(m) }); drawContent(); c.restore() }
}
