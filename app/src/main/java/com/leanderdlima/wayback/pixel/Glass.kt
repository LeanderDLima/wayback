package com.leanderdlima.wayback.pixel

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.leanderdlima.wayback.ui.cellPx
import com.leanderdlima.wayback.ui.pal

/** Where the arrow lives, in screen pixels relative to the glass. Set by the layout. */
class Pivot { var rect = Rect.Zero }

private class Plate(w: Int, h: Int) {
    val grid = PixelGrid(w, h)
    // Two bitmaps in turn: the GPU may still be reading the last one.
    private val maps = Array(2) { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }
    private var n = 0
    fun next(): Bitmap = maps[(n++) and 1].also { it.setPixels(grid.cells, 0, grid.w, 0, 0, grid.w, grid.h) }
}

/** Draws the instrument behind whatever it is put on. One small bitmap, scaled up without smoothing. */
@Composable
fun Modifier.glass(motion: Motion, pivot: Pivot): Modifier {
    val p = pal
    val cell = cellPx(LocalDensity.current.density)
    val holder = remember(cell) { arrayOfNulls<Plate>(1) }
    val f = motion.frame
    f.ink = p.ink.toArgb(); f.muted = p.muted.toArgb(); f.line = p.line.toArgb()
    f.signal = p.signal.toArgb(); f.ground = p.ground.toArgb(); f.surface = p.surface.toArgb()
    return drawBehind {
        motion.revision // the only thing that makes this run again
        val w = (size.width / cell).toInt()
        val h = (size.height / cell).toInt()
        if (w < 40 || h < 40 || pivot.rect.isEmpty) return@drawBehind
        val plate = holder[0]?.takeIf { it.grid.w == w && it.grid.h == h } ?: Plate(w, h).also { holder[0] = it }
        val ox = ((size.width - w * cell) / 2).toInt()
        val oy = ((size.height - h * cell) / 2).toInt()
        f.px = (pivot.rect.center.x - ox) / cell
        f.py = (pivot.rect.center.y - oy) / cell
        f.reach = minOf(pivot.rect.width, pivot.rect.height) / 2 / cell * .96f
        val t = System.nanoTime()
        Instrument.draw(plate.grid, f)
        val map = plate.next()
        motion.drawn(System.nanoTime() - t)
        drawImage(
            map.asImageBitmap(), srcOffset = IntOffset.Zero, srcSize = IntSize(w, h),
            dstOffset = IntOffset(ox, oy), dstSize = IntSize(w * cell, h * cell), filterQuality = FilterQuality.None,
        )
    }
}
