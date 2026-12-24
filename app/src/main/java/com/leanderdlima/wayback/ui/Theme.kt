package com.leanderdlima.wayback.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.leanderdlima.wayback.R

/** Black, white, and one colour of your choice. The colour is the car, always. */
object Ink {
    val white = Color.White
    val soft = Color(0xB3FFFFFF)
    val faint = Color(0x80FFFFFF)
    val line = Color(0x1FFFFFFF)
    val fill = Color(0x14FFFFFF)
    /** Three states with their own colour, the same everywhere and always next to words or a sign. */
    val unsure = Color(0xFFFFB340)   // the position can't be trusted
    val fault = Color(0xFF8FB8FF)    // a sensor is the problem
    val good = Color(0xFF4ADE80)     // you are there
    /** The sun, for those who want it warm. Deeper than the yellow a car can be. */
    val sun = Color(0xFFFFC145)
    /** The same sun on the horizon. Orange, and never as red as a car. */
    val ember = Color(0xFFFF9A3D)
    /** Moonlight: white, with a breath of blue. */
    val moon = Color(0xFFDCE5F7)
    /** Things you cannot undo, and things typed wrong. */
    val alarm = Color(0xFFFF6961)
    val danger = Color(0xFFFF2D2A)

    var accent by mutableStateOf(Color(0xFFFF2D2A)); private set
    /** The accent for small text on black. */
    var accentText by mutableStateOf(Color(0xFFFF6961)); private set
    /** What can be read on top of the accent. */
    var onAccent by mutableStateOf(Color.White); private set

    fun tint(argb: Long) {
        accent = Color(argb)
        accentText = if (accent.luminance() < .32f) lerp(accent, Color.White, .26f) else accent
        onAccent = if (accent.luminance() > .42f) Color.Black else Color.White
    }
}

/** True when the user asked for no movement, here or in Android's own settings. */
val LocalStill = staticCompositionLocalOf { false }

@OptIn(ExperimentalTextApi::class)
private val Sans = FontFamily(listOf(400, 500, 600, 700).map { Font(R.font.inter_tight, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })
private val Pixel = FontFamily(Font(R.font.departure_mono))
private val trim = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/** One typeface. Figures are all the same width, so a counting number does not shiver. */
fun sans(size: Int, weight: Int = 500, color: Color = Ink.white, tight: Boolean = size >= 28) = TextStyle(
    fontFamily = Sans, fontSize = size.sp, fontWeight = FontWeight(weight), color = color,
    lineHeight = if (tight) 1.08.em else 1.32.em, letterSpacing = if (tight) (-.035).em else (-.005).em,
    fontFeatureSettings = "tnum", platformStyle = PlatformTextStyle(includeFontPadding = false), lineHeightStyle = trim,
)

/** Kept for the second half of the name, and for what is printed on a ticket. */
fun pixel(size: Int, color: Color = Ink.white) = TextStyle(fontFamily = Pixel, fontSize = size.sp, color = color, platformStyle = PlatformTextStyle(includeFontPadding = false))

/** "±5 M" to "±5 m". For readings, never for coordinates. */
fun String.calm() = lowercase()
fun String.named() = lowercase().replaceFirstChar { it.uppercase() }.replace("Gps", "GPS")
