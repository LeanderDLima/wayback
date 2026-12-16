package com.leanderdlima.wayback.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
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
import com.leanderdlima.wayback.data.Skin

@Immutable
data class Palette(
    val ground: Color,
    val surface: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    /** Off-white key caps and tags. */
    val plate: Color,
    val onPlate: Color,
    /** The side of a key, seen until it is pressed. */
    val plateEdge: Color,
    /** Red means something: the way to the car, or trouble. Nothing else is red. */
    val signal: Color,
    val onSignal: Color,
    val light: Boolean,
)

private val dark = Palette(
    ground = Color(0xFF000000), surface = Color(0xFF141413), ink = Color(0xFFF0EFE3), muted = Color(0xFF94938A),
    line = Color(0xFF3A3A36), plate = Color(0xFFF0EFE3), onPlate = Color(0xFF090909), plateEdge = Color(0xFF8C8B80),
    signal = Color(0xFFE74747), onSignal = Color(0xFF090909), light = false,
)

/** For standing in an open-air car park at noon. */
private val day = Palette(
    ground = Color(0xFFE9E8DC), surface = Color(0xFFDCDBCD), ink = Color(0xFF111110), muted = Color(0xFF5E5D55),
    line = Color(0xFFA9A89B), plate = Color(0xFF111110), onPlate = Color(0xFFF0EFE3), plateEdge = Color(0xFF6B6A61),
    signal = Color(0xFFC22222), onSignal = Color(0xFFF7F6EC), light = true,
)

/** One hue, so your eyes stay used to the dark. */
private val night = Palette(
    ground = Color(0xFF000000), surface = Color(0xFF120404), ink = Color(0xFFD23C3C), muted = Color(0xFFA03030),
    line = Color(0xFF4A1616), plate = Color(0xFFC63636), onPlate = Color(0xFF000000), plateEdge = Color(0xFF6B1D1D),
    signal = Color(0xFFFF6A5E), onSignal = Color(0xFF000000), light = false,
)

fun paletteFor(s: Skin) = when (s) { Skin.DARK -> dark; Skin.DAY -> day; Skin.NIGHT -> night }

val LocalPalette = staticCompositionLocalOf { dark }
val pal: Palette @Composable get() = LocalPalette.current

@Composable
fun WaybackTheme(skin: Skin, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalPalette provides paletteFor(skin), content = content)

val Pixel = FontFamily(Font(R.font.departure_mono))
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Sans = FontFamily(
    listOf(400, 500, 600).map {
        Font(R.font.inter_tight, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    }
)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Mono = FontFamily(
    listOf(450, 600).map {
        Font(R.font.geist_mono, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    }
)

private val tight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/**
 * Three voices. Pixel: identity and the big reading. Mono: anything measured. Sans: anything you read or press.
 * Pixel type is sized in cells of the instrument's own grid, so every pixel on screen is the same pixel.
 */
fun pixel(size: Int = 11, color: Color = Color.Unspecified) = TextStyle(
    fontFamily = Pixel, fontSize = size.sp, color = color, lineHeight = 1.2.em,
    platformStyle = PlatformTextStyle(includeFontPadding = false), lineHeightStyle = tight,
)

@Composable
fun cellType(cells: Int, color: Color): TextStyle {
    val d = LocalDensity.current
    val px = cellPx(d.density) * 11 * cells
    return pixel(11, color).copy(fontSize = with(d) { px.toFloat().toSp() }, lineHeight = .84.em)
}

/** One cell of the pixel grid, in whole screen pixels. About 2.5 dp. */
fun cellPx(density: Float): Int = Math.round(density * 2.5f).coerceAtLeast(1)

fun mono(size: Int = 12, color: Color = Color.Unspecified, weight: Int = 450) = TextStyle(
    fontFamily = Mono, fontSize = size.sp, color = color, fontWeight = FontWeight(weight), lineHeight = 1.35.em,
    platformStyle = PlatformTextStyle(includeFontPadding = false), lineHeightStyle = tight,
)

fun sans(size: Int = 15, weight: Int = 500, color: Color = Color.Unspecified) = TextStyle(
    fontFamily = Sans, fontSize = size.sp, fontWeight = FontWeight(weight), color = color, lineHeight = 1.3.em,
    platformStyle = PlatformTextStyle(includeFontPadding = false), lineHeightStyle = tight,
)
