package com.leanderdlima.wayback.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.Estimator
import com.leanderdlima.wayback.core.Geo
import com.leanderdlima.wayback.core.PlusCode
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.data.Spot
import kotlin.math.cos
import kotlin.math.roundToInt

private fun message(lat: Double, lon: Double, accuracy: Float?, spot: Spot?) = buildString {
    appendLine(if (spot != null) "The car is here." else "I am here.")
    spot?.garage?.entries()?.takeIf { it.isNotEmpty() }?.let { e -> appendLine(e.joinToString(", ") { "${it.first.lowercase().replaceFirstChar(Char::uppercase)} ${it.second}" }) }
    spot?.garage?.notes?.takeIf { it.isNotBlank() }?.let { appendLine(it) }
    append("Plus Code ${PlusCode.encode(lat, lon)}")
    if (accuracy != null) append(" (within ${kotlin.math.ceil(accuracy).toInt()} m)")
    appendLine()
    append("${"%.5f".format(java.util.Locale.US, lat)}, ${"%.5f".format(java.util.Locale.US, lon)}")
}

/** Copy, share, and the hand-over to a real map app for walking directions. All through Android, none over the network. */
@Composable
fun CodeKeys(lat: Double, lon: Double, accuracy: Float?, spot: Spot?) {
    val c = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { kotlinx.coroutines.delay(1500); copied = false } }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Key(if (copied) "COPIED" else "COPY", {
            c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Plus Code", PlusCode.encode(lat, lon)))
            copied = true
        }, Modifier.weight(1f), height = 44.dp)
        Key("SHARE", {
            runCatching { c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message(lat, lon, accuracy, spot)), null)) }
        }, Modifier.weight(1f), height = 44.dp)
        Key("MAP APP", { openMap(c, lat, lon) }, Modifier.weight(1f), height = 44.dp)
    }
}

private fun openMap(c: Context, lat: Double, lon: Double) {
    val at = String.format(java.util.Locale.US, "%.6f,%.6f", lat, lon)
    runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$at?q=$at"))) }
}

@Composable
fun CodeScreen(vm: WaybackModel, id: Long) {
    val spot = vm.spot(id)
    val lat = spot?.lat ?: if (spot == null) vm.fix?.lat else null
    val lon = spot?.lon ?: if (spot == null) vm.fix?.lon else null
    val acc = if (spot != null) spot.error else vm.fix?.accuracy
    var typed by rememberSaveable { mutableStateOf("") }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).imePadding()) {
        TopBar("C-01", "PLUS CODE", vm::back) { if (spot != null) Label(spot.serial) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            SectionHead("C-02", if (spot != null) "YOUR CAR" else "WHERE YOU ARE")
            if (lat != null && lon != null) {
                val code = PlusCode.encode(lat, lon)
                CodeStrip(code, acc, size = 34)
                Label("${Readout.lat(lat)}  ${Readout.lon(lon)}", Modifier.padding(top = 4.dp), maxLines = 2)
                val firm = PlusCode.trusted(acc)
                Hint(
                    if (firm >= PlusCode.FULL_PRECISION) "Every character is within your GPS accuracy."
                    else "GPS was good to ${acc?.let { Readout.error(it, vm.settings.units).lowercase() } ?: "an unknown distance"}. The characters in pixels are finer than that, so treat them as a guess."
                )
                Spacer(Modifier.height(12.dp))
                CodeKeys(lat, lon, acc, spot)
            } else Body("No position yet.", color = pal.muted)

            SectionHead("C-03", "GO TO A CODE")
            Entry("PLUS CODE", typed, "7HQQ5733+6C or 5733+6C", max = 60) { typed = it }
            Spacer(Modifier.height(12.dp))
            Found(vm, typed)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Found(vm: WaybackModel, typed: String) {
    if (typed.isBlank()) { Hint("Works with any Plus Code from a map app or a friend. Short ones like 5733+6C need a position nearby to complete them."); return }
    val c = PlusCode.clean(typed)
    val near = vm.fix?.let { it.lat to it.lon } ?: vm.active?.takeIf { it.hasPosition }?.let { it.lat!! to it.lon!! }
    val full = when {
        PlusCode.isFull(c) -> c
        PlusCode.isShort(c) && near != null -> PlusCode.recover(c, near.first, near.second)
        else -> null
    }
    if (full == null) {
        Label(if (PlusCode.isShort(c)) "SHORT CODE. NO POSITION TO COMPLETE IT WITH." else "NOT A PLUS CODE YET", color = pal.signal, maxLines = 2)
        return
    }
    val a = PlusCode.decode(full)
    Row2("FULL CODE", full)
    Row2("COORDINATES", "${Readout.lat(a.lat)} ${Readout.lon(a.lon)}")
    Row2("COVERS", PlusCode.cellMetres(a.length).let { if (it < 1000) "${if (it < 10) "%.1f".format(java.util.Locale.US, it) else it.roundToInt().toString()} M ACROSS" else "${(it / 1000).roundToInt()} KM ACROSS" })
    vm.fix?.let { f ->
        val b = Geo.bearing(f.lat, f.lon, a.lat, a.lon)
        Row2("FROM HERE", "${Readout.distance(Geo.distance(f.lat, f.lon, a.lat, a.lon), 0f, vm.settings.units)} ${Geo.cardinal(b)}")
    }
    Spacer(Modifier.height(14.dp))
    when {
        a.length < 8 -> Hint("This code covers a whole region. It needs more characters before an arrow makes sense.")
        vm.active != null -> { HoldKey("POINT ME THERE", { vm.goToCode(full) }, Modifier.fillMaxWidth(), holding = "HOLD TO REPLACE ${vm.active!!.serial}"); Hint("Your parked car moves to the log, where you can bring it back.") }
        else -> Key("POINT ME THERE", { vm.goToCode(full) }, Modifier.fillMaxWidth(), height = 48.dp)
    }
}

/**
 * Moving the point by hand, on a plain metre grid. A real map would need the internet, and WAYBACK has no
 * way to reach it. What GPS measured stays on the sheet, and in the record.
 */
@Composable
fun MoveScreen(vm: WaybackModel, id: Long) {
    val spot = vm.spot(id)
    if (spot == null || !spot.hasPosition) { LaunchedEffect(Unit) { vm.back() }; return }
    val baseLat = spot.sensorLat ?: spot.lat!!
    val baseLon = spot.sensorLon ?: spot.lon!!
    val kx = Estimator.METRES * cos(Math.toRadians(baseLat))
    var east by remember { mutableDoubleStateOf((spot.lon!! - baseLon) * kx) }
    var north by remember { mutableDoubleStateOf((spot.lat!! - baseLat) * Estimator.METRES) }
    var zoom by remember { mutableIntStateOf(1) }
    val across = listOf(20f, 50f, 120f)[zoom]
    val lat = baseLat + north / Estimator.METRES
    val lon = baseLon + east / kx
    val p = pal
    fun nudge(n: Int, e: Int) { north += n; east += e }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        TopBar("P-01", "MOVE THE POINT", vm::back) { Label(spot.serial) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(14.dp))
            Canvas(
                Modifier.fillMaxWidth().height(300.dp).frame(p.line)
                    .semantics { contentDescription = "Grid, $across metres across. Point is ${north.roundToInt()} metres north and ${east.roundToInt()} metres east of the GPS reading. Use the buttons below to move it." }
                    .pointerInput(across) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            east += drag.x / size.width * across
                            north -= drag.y / size.width * across
                        }
                    },
            ) {
                val m = size.width / across
                val step = if (across > 60) 10 else 5
                val c = center
                var k = 0
                while (k * step * m < size.width) {
                    for (s in listOf(-1, 1)) {
                        val d = k * step * m * s
                        if (c.x + d in 0f..size.width) drawLine(p.line, Offset(c.x + d, 0f), Offset(c.x + d, size.height), 1f)
                        if (c.y + d in 0f..size.height) drawLine(p.line, Offset(0f, c.y + d), Offset(size.width, c.y + d), 1f)
                    }
                    k++
                }
                // What GPS said: a dashed error circle and a hollow mark.
                val u = 3.dp.toPx()
                drawCircle(p.muted, (spot.accuracy ?: 0f) * m, c, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(u, u))))
                drawRect(p.muted, c - Offset(u, u), Size(2 * u, 2 * u), style = Stroke(1.5.dp.toPx()))
                // You, if known.
                vm.fix?.let { f ->
                    val x = c.x + ((f.lon - baseLon) * kx * m).toFloat()
                    val y = c.y - ((f.lat - baseLat) * Estimator.METRES * m).toFloat()
                    if (x in 0f..size.width && y in 0f..size.height) drawCircle(p.ink, u * 1.4f, Offset(x, y))
                }
                // The bay.
                val b = Offset(c.x + (east * m).toFloat(), c.y - (north * m).toFloat())
                val w = 9.dp.toPx(); val h = 13.dp.toPx()
                drawRect(p.signal, b - Offset(w, h), Size(2 * w, u))
                drawRect(p.signal, b - Offset(w, h), Size(u, 2 * h))
                drawRect(p.signal, b + Offset(w - u, -h), Size(u, 2 * h))
                drawRect(p.signal, b - Offset(u, u * 2), Size(2 * u, 4 * u))
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween) {
                Label("NORTH UP")
                Label("${Readout.distance(Geo.distance(baseLat, baseLon, lat, lon), 0f, vm.settings.units)} FROM GPS")
            }
            Spacer(Modifier.height(10.dp))
            Selector(listOf("20 M", "50 M", "120 M"), zoom, { zoom = it })
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Key("N 1 M", { nudge(1, 0) }, Modifier.weight(1f), height = 44.dp)
                Key("S 1 M", { nudge(-1, 0) }, Modifier.weight(1f), height = 44.dp)
                Key("E 1 M", { nudge(0, 1) }, Modifier.weight(1f), height = 44.dp)
                Key("W 1 M", { nudge(0, -1) }, Modifier.weight(1f), height = 44.dp)
            }
            Spacer(Modifier.height(14.dp))
            BasicText(PlusCode.encode(lat, lon), style = mono(22, p.ink, 600))
            Label("${Readout.lat(lat)}  ${Readout.lon(lon)}", maxLines = 2)
            Hint("Drag on the grid to move your car. The dashed circle is how far off GPS could have been, and that first reading is kept. No map here: map tiles need the internet.")
            var code by remember { mutableStateOf("") }
            Spacer(Modifier.height(14.dp))
            Entry("OR PASTE A PLUS CODE FROM A MAP APP", code, "Full or short", max = 60) { t ->
                code = t
                val k = PlusCode.clean(t)
                val full = if (PlusCode.isFull(k)) k else if (PlusCode.isShort(k)) PlusCode.recover(k, baseLat, baseLon) else null
                full?.let(PlusCode::decode)?.takeIf { it.length >= 10 }?.let {
                    north = (it.lat - baseLat) * Estimator.METRES
                    east = (it.lon - baseLon) * kx
                }
            }
            if (spot.refined) { Spacer(Modifier.height(12.dp)); Key("BACK TO WHAT GPS SAID", { vm.undoMove(id); vm.back() }, Modifier.fillMaxWidth(), height = 44.dp) }
            Spacer(Modifier.height(16.dp))
        }
        Box { Key("Put it here", { vm.movePoint(id, lat, lon); vm.back() }, Modifier.fillMaxWidth().padding(vertical = 12.dp), loud = true, height = 58.dp) }
    }
}
