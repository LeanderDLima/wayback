package com.leanderdlima.wayback.rig

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.leanderdlima.wayback.pixel.Frame
import com.leanderdlima.wayback.pixel.Instrument
import com.leanderdlima.wayback.pixel.PixelGrid
import java.util.Locale

/** Draws the same 300 frames both ways: our small grid, and full-resolution antialiased shapes. */
object Race {
    fun run(): String {
        val g = PixelGrid(160, 330)
        val small = Bitmap.createBitmap(g.w, g.h, Bitmap.Config.ARGB_8888)
        val f = Frame().apply { px = 80f; py = 160f; reach = 55f; hasHeading = true; paint = .58f; relative = 0f; doubt = 12f; ink = -1; muted = Color.GRAY; signal = Color.RED; ground = Color.BLACK; line = Color.DKGRAY }
        fun pixel(i: Int) { f.heading = i * 1.2f; f.shownHeading = f.heading; f.relative = -f.heading; Instrument.draw(g, f); small.setPixels(g.cells, 0, g.w, 0, 0, g.w, g.h) }
        val big = Bitmap.createBitmap(1440, 2970, Bitmap.Config.ARGB_8888)
        val c = Canvas(big)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; strokeWidth = 5f; style = Paint.Style.STROKE }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.RED }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; textSize = 40f }
        val arrow = Path().apply { moveTo(0f, -500f); lineTo(400f, -100f); lineTo(100f, -100f); lineTo(100f, 460f); lineTo(-100f, 460f); lineTo(-100f, -100f); lineTo(-400f, -100f); close() }
        fun smooth(i: Int) {
            big.eraseColor(Color.BLACK)
            c.save(); c.translate(720f, 1485f); c.rotate(-i * 1.2f)
            for (d in 0 until 360 step 2) { c.save(); c.rotate(d.toFloat()); c.drawLine(0f, -690f, 0f, if (d % 10 == 0) -640f else -665f, line); if (d % 30 == 0) c.drawText("$d", -20f, -590f, text); c.restore() }
            c.drawCircle(0f, 0f, 690f, line); c.drawPath(arrow, fill); c.restore()
        }
        fun time(n: Int, draw: (Int) -> Unit): Double { repeat(30, draw); val t = System.nanoTime(); repeat(n, draw); return (System.nanoTime() - t) / 1e6 / n }
        val a = time(300, ::pixel)
        val b = time(120, ::smooth)
        big.recycle(); small.recycle()
        return String.format(Locale.US, "PIXEL   %.2f MS A FRAME\nSMOOTH  %.2f MS A FRAME, NO GPU\nPIXELS TOUCHED  %,d AGAINST %,d", a, b, g.w * g.h, 1440 * 2970)
    }
}
