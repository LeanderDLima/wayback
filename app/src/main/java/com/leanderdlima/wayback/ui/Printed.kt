package com.leanderdlima.wayback.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.data.Spot
import kotlinx.coroutines.delay

private const val LINES = 7

/**
 * You parked, so here is your ticket. It prints out of the top edge of the glass at the bottom, line by line, stays long
 * enough to read the number, and tucks itself away. Only to look at: it takes no touches, and the same is said elsewhere.
 */
@Composable
fun Printed(vm: WaybackModel, slot: () -> Rect) {
    val still = LocalStill.current
    val id = vm.capture?.spotId
    var seen by remember { mutableStateOf(id) } // turning the phone does not print it again
    var ticket by remember { mutableStateOf<Spot?>(null) }
    val out = remember { Animatable(0f) }
    LaunchedEffect(id) {
        if (id != null && id != seen) {
            seen = id
            // Taking the position again is not a new ticket.
            val spot = vm.spot(id)?.takeIf { System.currentTimeMillis() - it.created < 10_000 }
            if (spot != null) {
                out.snapTo(0f); ticket = spot
                if (still) { out.snapTo(1f); delay(2_000); out.snapTo(0f) }
                else {
                    delay(260) // the glass is still growing
                    for (i in 1..LINES) { out.animateTo(i / LINES.toFloat(), tween(55, easing = LinearEasing)); delay(35) }
                    delay(1_500)
                    out.animateTo(0f, tween(280, easing = FastOutLinearInEasing))
                }
            }
        } else if (id == null) {
            seen = null
            if (out.value > 0f && !still) out.animateTo(0f, tween(160, easing = FastOutLinearInEasing)) else out.snapTo(0f)
        }
        ticket = null
    }
    val s = ticket ?: return
    val garage = vm.sites.firstOrNull { it.id == (vm.spot(s.id) ?: s).site }?.name
    Box(Modifier.clearAndSetSemantics {}.layout { m, room ->
        val p = m.measure(room.copy(minWidth = 0, minHeight = 0))
        layout(room.maxWidth, room.maxHeight) {
            val at = slot()
            val y = at.top.toInt() - p.height
            // Lying on its side the phone may have no room above the glass. Then there is no ticket.
            if (!at.isEmpty && y >= 0) p.place((at.center.x - p.width / 2f).toInt(), y)
        }
    }.clipToBounds()) {
        val shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
        Column(
            Modifier.graphicsLayer { translationY = size.height * (1f - out.value) }.width(216.dp).background(Color(0xFF1C1C1F), shape).border(1.dp, Color.White.copy(alpha = .16f), shape)
                .padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 11.dp),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                BasicText(s.serial, style = pixel(22))
                Box(Modifier.size(8.dp).background(Ink.accent, CircleShape))
            }
            Perforation()
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Say(garage ?: "Parked", Modifier.weight(1f).padding(end = 10.dp), size = 14, weight = 600, lines = 1)
                BasicText(vm.clock(s.created), style = pixel(12, Ink.soft))
            }
        }
    }
}
