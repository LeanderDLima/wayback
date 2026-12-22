package com.leanderdlima.wayback.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Line icons on a 24 grid, drawn for this app. */
enum class Icon(val path: String) {
    LOG("M12 7.5V12l3 2 M4.2 10.5A8 8 0 1 1 5.4 16.6 M4 6.2v4.4h4.4"),
    SETTINGS("M4 8h9 M18.5 8H20 M4 16h2 M11.5 16H20 M18.4 8a2.4 2.4 0 1 1-4.8 0a2.4 2.4 0 1 1 4.8 0 M11.4 16a2.4 2.4 0 1 1-4.8 0a2.4 2.4 0 1 1 4.8 0"),
    MORE("M5 8.6h14 M5 15.4h14"),
    CLOSE("M7 7l10 10 M17 7L7 17"),
    BACK("M14.5 6l-6 6 6 6"),
    NEXT("M9.5 6l6 6-6 6"),
    PIN("M12 20.5s6.5-5.6 6.5-10.6a6.5 6.5 0 0 0-13 0c0 5 6.5 10.6 6.5 10.6z M14.2 9.9a2.2 2.2 0 1 1-4.4 0a2.2 2.2 0 1 1 4.4 0"),
    FLAG("M7 20.5V4.4 M7 5.2h10.6l-2.6 3.9 2.6 3.9H7"),
    SHARE("M12 15V4.2 M8.2 7.6L12 3.9l3.8 3.7 M7 11H6.2A1.7 1.7 0 0 0 4.5 12.7v5.6A1.7 1.7 0 0 0 6.2 20h11.6a1.7 1.7 0 0 0 1.7-1.7v-5.6A1.7 1.7 0 0 0 17.8 11H17"),
    CAMERA("M8.6 6.6L9.9 4.8h4.2l1.3 1.8H18A2 2 0 0 1 20 8.6v8.6a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V8.6a2 2 0 0 1 2-2z M15.3 12.8a3.3 3.3 0 1 1-6.6 0a3.3 3.3 0 1 1 6.6 0"),
    TORCH("M8 4h8v3.2l-2 3V19a1 1 0 0 1-1 1h-2a1 1 0 0 1-1-1v-8.8l-2-3z M8 7.2h8 M12 12.6v1.8"),
    COMPASS("M20 12a8 8 0 1 1-16 0a8 8 0 1 1 16 0 M15 9l-1.8 4.2L9 15l1.8-4.2z"),
    CHECK("M5 12.8l4.6 4.6L19.2 7"),
    WARN("M12 8.4v4.4 M12 16.2v.1 M10.5 4.6L3.4 17.2A1.8 1.8 0 0 0 5 19.9h14a1.8 1.8 0 0 0 1.6-2.7L13.5 4.6a1.75 1.75 0 0 0-3 0z"),
    UNDO("M8.5 5L4.5 9l4 4 M4.8 9H14a5.5 5.5 0 0 1 0 11h-3"),
    EDIT("M5 19l.9-3.9L15.6 5.4a1.9 1.9 0 0 1 2.7 0l.3.3a1.9 1.9 0 0 1 0 2.7L8.9 18.1z"),
}

@Composable
fun Glyph(icon: Icon, color: Color = Ink.white, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    val path = remember(icon) { PathParser().parsePathString(icon.path).toPath() }
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, Offset.Zero) { drawPath(path, color, style = Stroke(1.75f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}
