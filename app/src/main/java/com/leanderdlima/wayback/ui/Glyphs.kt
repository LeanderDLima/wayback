package com.leanderdlima.wayback.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Bitmaps, drawn by hand. '#' is a lit pixel. */
class Glyph(art: String) {
    private val rows = art.trimIndent().lines()
    val height = rows.size
    val width = rows.maxOf { it.length }
    fun lit(x: Int, y: Int) = rows.getOrNull(y)?.getOrNull(x) == '#'

    /** Lit, with at least one unlit neighbour. */
    fun edge(x: Int, y: Int) = lit(x, y) && !(lit(x - 1, y) && lit(x + 1, y) && lit(x, y - 1) && lit(x, y + 1))

    /** One path, so neighbouring pixels leave no hairlines. [gap] is the space between pixels, 0 to 1. */
    fun path(cell: Float, gap: Float = 0f, origin: Offset = Offset.Zero, keep: (Int, Int) -> Boolean = ::lit) = Path().apply {
        val inset = cell * gap / 2
        for (y in 0 until height) for (x in 0 until width) if (keep(x, y)) {
            val l = origin.x + x * cell
            val t = origin.y + y * cell
            addRect(Rect(l + inset, t + inset, l + cell - inset, t + cell - inset))
        }
    }
}

@Composable
fun GlyphIcon(glyph: Glyph, color: Color, modifier: Modifier = Modifier, cell: Dp = 2.dp) {
    Canvas(modifier.size(cell * glyph.width, cell * glyph.height)) {
        drawPath(glyph.path(cell.toPx()), color)
    }
}

object Glyphs {
    val left = Glyph(
        """
        ...#...
        ..#....
        .#.....
        #######
        .#.....
        ..#....
        ...#...
        """
    )
    val stack = Glyph(
        """
        #########
        .........
        #########
        .........
        #####....
        .........
        #########
        """
    )
    val dials = Glyph(
        """
        ..#......
        #########
        ..#......
        .........
        ......#..
        #########
        ......#..
        """
    )
    val warn = Glyph(
        """
        ....#....
        ...###...
        ...#.#...
        ..##.##..
        ..##.##..
        .#######.
        .###.###.
        #########
        """
    )
}
