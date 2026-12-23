package com.leanderdlima.wayback.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.data.Limits
import com.leanderdlima.wayback.dial.lit

val LEVELS = listOf("B4", "B3", "B2", "B1", "G", "L1", "L2", "L3", "L4", "L5", "L6", "ROOF")
val ZONES = ('A'..'J').map { it.toString() }
val DOORS = listOf("NORTH", "EAST", "SOUTH", "WEST", "MAIN", "LIFTS")

@Composable
fun Chips(options: List<String>, value: String, name: String, middle: Boolean = false, edge: Dp = 0.dp, onPick: (String) -> Unit) {
    val scroll = rememberScrollState()
    val view = LocalView.current
    // Start where most cars are: around the ground floor, not at B4.
    LaunchedEffect(scroll.maxValue) { if (middle && value.isBlank() && scroll.maxValue in 1 until Int.MAX_VALUE) scroll.scrollTo(scroll.maxValue / 5) }
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll).padding(PaddingValues(horizontal = edge)), Arrangement.spacedBy(7.dp)) {
        val all = if (value.isNotBlank() && value !in options) listOf(value) + options else options
        all.forEach { o ->
            val on = o == value
            val fill by animateColorAsState(if (on) Color.White else Ink.fill, spring(1f, 700f), label = "chip")
            Box(
                Modifier.press(depth = .9f) { Touch.detent(view); onPick(if (on) "" else o) }.semantics { selected = on; contentDescription = "$name $o" }
                    .heightIn(min = 48.dp).widthIn(min = 52.dp).clip(CircleShape).background(fill).lit().padding(horizontal = 15.dp),
                contentAlignment = Alignment.Center,
            ) { BasicText(if (o.length > 3 && o == o.uppercase()) o.named() else o, style = sans(16, 600, if (on) Color.Black else Ink.white), maxLines = 1) }
        }
    }
}

/** Common values one tap away, and a box for anything the architect invented. */
@Composable
fun Pick(name: String, value: String, options: List<String>, middle: Boolean = false, onChange: (String) -> Unit) = Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.Bottom) {
    Entry(name, value, "Type", Modifier.width(92.dp), onChange = onChange)
    Spacer(Modifier.width(8.dp))
    Box(Modifier.weight(1f).clip(RoundedCornerShape(24.dp))) { Chips(options, value.takeIf { it in options }.orEmpty(), name, middle, onPick = onChange) }
}

@Composable
fun Entry(
    name: String, value: String, hint: String, modifier: Modifier = Modifier,
    notes: Boolean = false, caps: Boolean = !notes, max: Int = if (notes) Limits.NOTES else Limits.FIELD, number: Boolean = false, onChange: (String) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val focus = LocalFocusManager.current
    val fill by animateColorAsState(if (focused) Color(0x2EFFFFFF) else Ink.fill, label = "field")
    val style = sans(16, if (caps) 600 else 500)
    Column(modifier) {
        Say(name, Modifier.padding(start = 4.dp, bottom = 5.dp), size = 13, color = Ink.faint, lines = 1)
        BasicTextField(
            value, { v -> onChange((if (notes) v else v.replace("\n", "")).let { if (caps) it.uppercase() else it }.take(max)) },
            Modifier.fillMaxWidth().semantics { contentDescription = name },
            singleLine = !notes, textStyle = style, interactionSource = source, cursorBrush = SolidColor(Ink.accent),
            keyboardOptions = KeyboardOptions(
                capitalization = if (caps) KeyboardCapitalization.Characters else KeyboardCapitalization.Sentences,
                autoCorrectEnabled = notes, keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text,
                imeAction = if (notes) ImeAction.Default else if (number) ImeAction.Done else ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            decorationBox = { field ->
                Box(
                    Modifier.fillMaxWidth().heightIn(min = if (notes) 84.dp else 48.dp).clip(RoundedCornerShape(if (notes) 20.dp else 24.dp)).background(fill)
                        .padding(horizontal = 15.dp, vertical = if (notes) 12.dp else 0.dp),
                    contentAlignment = if (notes) Alignment.TopStart else Alignment.CenterStart,
                ) {
                    if (value.isEmpty() && !focused) Say(hint, color = Ink.faint, lines = if (notes) 3 else 1)
                    field()
                }
            },
        )
    }
}
