package com.leanderdlima.wayback.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.core.PlusCode
import com.leanderdlima.wayback.data.Garage

/**
 * What is painted on the wall, painted the same way: the level as a stencil on a pillar, the rest beside it.
 * It never depends on GPS.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Pillar(garage: Garage, modifier: Modifier = Modifier, big: Boolean = false, place: String? = null, hide: String? = null, onEdit: (() -> Unit)? = null) {
    val tap = if (onEdit == null) Modifier
    else Modifier.clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Edit garage details", role = Role.Button, onClick = onEdit)
    Column(modifier.fillMaxWidth().then(tap)) {
        if (garage.isEmpty) {
            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Body(if (place != null) place else "No level written down.", Modifier.weight(1f), color = pal.muted)
                if (onEdit != null) Label("ADD", color = pal.ink)
            }
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val stencil = listOf("LEVEL" to garage.level, "ZONE" to garage.zone, "SLOT" to garage.slot, "PILLAR" to garage.pillar)
                .firstOrNull { it.second.isNotBlank() && it.first != hide && it.second.length <= 5 }
            if (stencil != null) {
                Box(Modifier.background(pal.plate).semantics(mergeDescendants = true) { contentDescription = "${stencil.first} ${stencil.second}" }.padding(horizontal = 10.dp, vertical = if (big) 8.dp else 4.dp)) {
                    BasicText(stencil.second, style = cellType(if (stencil.second.length > 3) 1 else if (big) 3 else 2, pal.onPlate), softWrap = false)
                }
                Spacer(Modifier.width(16.dp))
            }
            FlowRow(Modifier.weight(1f), Arrangement.spacedBy(18.dp), Arrangement.spacedBy(6.dp)) {
                garage.entries().filter { it != stencil }.forEach { (name, value) ->
                    Column(Modifier.semantics(mergeDescendants = true) {}) {
                        BasicText(name, style = mono(11, pal.muted), maxLines = 1)
                        BasicText(value, style = mono(if (big) 20 else 16, pal.ink, 600), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (place != null) Label(place, Modifier.padding(top = 8.dp))
        if (garage.notes.isNotBlank()) BasicText(garage.notes, Modifier.padding(top = 6.dp), sans(14, 400, pal.ink), maxLines = if (big) 4 else 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A Plus Code that is honest about itself. The characters GPS can vouch for are set in clean modern type.
 * The ones finer than the GPS error fall apart into pixels.
 */
@Composable
fun CodeStrip(code: String, accuracy: Float?, modifier: Modifier = Modifier, size: Int = 24) {
    val firm = PlusCode.trusted(accuracy)
    val ink = pal.ink
    val faint = pal.muted
    var n = 0
    val text = buildAnnotatedString {
        for (c in code) {
            if (c != '+') n++
            if (n <= firm) withStyle(SpanStyle(color = ink, fontFamily = Mono, fontWeight = FontWeight(600))) { append(c) }
            else withStyle(SpanStyle(color = faint, fontFamily = Pixel)) { append(c) }
        }
    }
    BasicText(
        text, modifier.semantics { contentDescription = "Plus Code $code" + if (firm < n) ". Reliable to the first $firm characters." else "" },
        mono(size, ink, 600), maxLines = 1, softWrap = false, overflow = TextOverflow.Visible,
    )
}

/** Diagonal stripes, the kind on the height bar at the ramp. Only ever means trouble. */
@Composable
fun Hazard(modifier: Modifier = Modifier) {
    val a = pal.signal
    val b = pal.ground
    androidx.compose.foundation.Canvas(modifier) {
        drawRect(b)
        val u = 2.5.dp.toPx()
        var y = 0
        while (y * u < this.size.height) {
            var x = 0
            while (x * u < this.size.width) {
                if ((x + y) % 6 < 3) drawRect(a, androidx.compose.ui.geometry.Offset(x * u, y * u), androidx.compose.ui.geometry.Size(u, u))
                x++
            }
            y++
        }
    }
}
