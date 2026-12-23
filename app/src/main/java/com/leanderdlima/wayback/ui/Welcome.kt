package com.leanderdlima.wayback.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.Voice

/** The very first time only: why it wants location and notifications, before Android's own questions, which explain nothing. */
@Composable
fun Welcome(onAllow: () -> Unit, onLater: () -> Unit) {
    BackHandler(onBack = onLater)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = .66f)).clickable(remember { MutableInteractionSource() }, null, enabled = false) {}
            .windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
        Alignment.BottomCenter,
    ) {
        val shape = RoundedCornerShape(34.dp)
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(shape).background(Color(0xFF131315)).border(1.dp, Color.White.copy(alpha = .14f), shape)
                .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 22.dp),
            Arrangement.spacedBy(14.dp),
        ) {
            Say("It needs to know where you park", Modifier.padding(horizontal = 6.dp).semantics { heading() }, size = 24, weight = 700)
            Say(Voice.WELCOME + if (Build.VERSION.SDK_INT >= 33) Voice.WELCOME_NOTIFY else "", Modifier.padding(horizontal = 6.dp), size = 16, color = Ink.soft)
            Ticket()
            Pill("Allow location", onAllow, Modifier.fillMaxWidth().padding(top = 6.dp), Tone.ACCENT, 60.dp)
            Pill("Not now", onLater, Modifier.fillMaxWidth(), height = 50.dp)
            BasicText(Voice.TICKET_PS, Modifier.fillMaxWidth(), pixel(11, Ink.faint).merge(TextStyle(textAlign = TextAlign.Center)))
        }
    }
}

@Composable
fun Perforation() = Canvas(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp)) {
    drawLine(Ink.line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
}

/** A stub torn along its perforation. The red dot is the car, as everywhere else. */
@Composable
private fun Ticket() = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Ink.fill).padding(horizontal = 16.dp, vertical = 12.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        BasicText("WB-000", style = pixel(13, Ink.soft))
        Box(Modifier.size(7.dp).background(Ink.accent, CircleShape))
    }
    Perforation()
    Voice.ticket.forEach { (name, terms) ->
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 4.dp)) {
            BasicText(name.uppercase(), style = pixel(11, Ink.faint))
            Say(terms, size = 15, weight = 600)
        }
    }
}
