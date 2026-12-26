package com.leanderdlima.wayback.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.common.BitMatrix
import com.leanderdlima.wayback.Place
import com.leanderdlima.wayback.Voice
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.data.PassCode
import com.leanderdlima.wayback.data.Spot
import kotlin.math.floor

/** The paper ticket some car parks hand you at the gate. A picture of it, and its code if it has one. */
@Composable
fun PassGroup(vm: WaybackModel, s: Spot, onTake: ((Long) -> Unit)?) {
    if (s.pass == null && onTake == null) return
    Group("Ticket from the car park", if (onTake == null) null else Voice.PASS) {
        when {
            vm.readingPass -> LinkRow("Reading it", last = true) {}
            s.pass != null -> LinkRow("Show it", if (s.passCode != null) "Code read" else "Picture", last = true) { vm.open(Place.PASS, s.id) }
            else -> LinkRow("Take a photo of it", last = true) { onTake?.invoke(-s.id) }
        }
    }
}

@Composable
fun PassPage(vm: WaybackModel, id: Long, onTake: (Long) -> Unit) {
    val s = vm.spot(id)
    if (s?.pass == null) { LaunchedEffect(Unit) { if (vm.here.place == Place.PASS) vm.back() }; return }
    val code = s.passCode
    val cells = remember(code, s.passKind) { if (code != null && s.passKind != null) PassCode.draw(code, s.passKind) else null }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).navigationBarsPadding()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            if (cells != null) Cells(cells, Modifier.widthIn(max = 340.dp).fillMaxWidth())
            if (code != null) Say(code, size = 15, color = Ink.soft, lines = 3, align = TextAlign.Center)
            Hint(if (vm.readingPass) "Reading it" else if (code == null) Voice.PASS_NONE else Voice.PASS_REDRAWN)
            Photo(vm.photos, s.pass, 1600, Modifier.fillMaxWidth().height(420.dp).clip(RoundedCornerShape(26.dp)).semantics { contentDescription = "Photo of the car park's ticket" }, crop = false)
        }
        Row(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(9.dp)) {
            Pill("Take again", { onTake(-id) }, Modifier.weight(1f), height = 50.dp)
            HoldPill("Delete", { vm.dropPass(id) }, Modifier.weight(1f), holding = "Hold to delete", height = 50.dp, danger = true)
        }
    }
}

/** Black on white, whole pixels to a cell and a quiet edge: that is what a scanner needs, whatever the rest looks like. */
@Composable
private fun Cells(m: BitMatrix, modifier: Modifier) {
    val bars = m.height == 1
    val quiet = if (bars) 10 else 4
    val across = m.width + 2 * quiet
    val shape = if (bars) 2.2f else across / (m.height + 2f * quiet)
    Box(modifier.aspectRatio(shape).clip(RoundedCornerShape(22.dp)).background(Color.White).semantics { contentDescription = "The code from the car park's ticket" }) {
        Canvas(Modifier.fillMaxSize()) {
            val fit = size.width / across
            val u = if (fit >= 1f) floor(fit) else fit
            val left = floor((size.width - m.width * u) / 2)
            if (bars) { val top = size.height * .14f; for (x in 0 until m.width) if (m[x, 0]) drawRect(Color.Black, Offset(left + x * u, top), Size(u, size.height - 2 * top)) }
            else { val top = floor((size.height - m.height * u) / 2); for (y in 0 until m.height) for (x in 0 until m.width) if (m[x, y]) drawRect(Color.Black, Offset(left + x * u, top + y * u), Size(u, u)) }
        }
    }
}
