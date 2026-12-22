package com.leanderdlima.wayback.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** The very first time only: why it wants location, before Android's own question, which explains nothing. */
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
            Say("Allow your precise location and it can point you back to the car. It only looks while you're using it, and it has no internet permission, so where you are stays on this phone.", Modifier.padding(horizontal = 6.dp), size = 16, color = Ink.soft)
            Pill("Allow location", onAllow, Modifier.fillMaxWidth().padding(top = 6.dp), Tone.ACCENT, 60.dp)
            Pill("Not now", onLater, Modifier.fillMaxWidth(), height = 50.dp)
        }
    }
}
