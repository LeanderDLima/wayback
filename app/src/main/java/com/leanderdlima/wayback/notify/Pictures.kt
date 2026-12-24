package com.leanderdlima.wayback.notify

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.leanderdlima.wayback.R
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.data.Cost
import com.leanderdlima.wayback.data.Prefs
import com.leanderdlima.wayback.data.Spot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/** What WAYBACK draws outside its own window: the park card. */
object Pictures {
    private fun sans(c: Context, weight: Int, size: Float, colour: Int, align: Paint.Align = Paint.Align.LEFT) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = runCatching { c.resources.getFont(R.font.inter_tight) }.getOrDefault(Typeface.DEFAULT); fontVariationSettings = "'wght' $weight"
        textSize = size; color = colour; textAlign = align; letterSpacing = -.03f
    }
    private fun pixel(c: Context, size: Float, colour: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = runCatching { c.resources.getFont(R.font.departure_mono) }.getOrDefault(Typeface.MONOSPACE); textSize = size; color = colour }
    private fun fill(colour: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour }
    private fun bitmap(w: Int, h: Int = w, draw: Canvas.() -> Unit) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).draw() }
    private fun red(c: Context) = Prefs(c).load().accent.argb.toInt()

    /**
     * The park card: a slide of glass with a frosted foot, and the drop in it once the car is found. Level, place and time, and no position, so it
     * is safe to post.
     */
    fun card(c: Context, s: Spot, garage: String?, price: String?): Bitmap = bitmap(1080, 1350) {
        val tint = red(c); val glow = tint and 0xFFFFFF
        drawColor(0xFF000000.toInt())
        // The car, a red lamp standing on the dial behind the ticket.
        val cx = 540f; val cy = 470f; val ring = 640f; val at = Math.toRadians(38.0); val lx = cx + sin(at).toFloat() * ring * .74f; val ly = cy - cos(at).toFloat() * ring * .60f
        drawRect(0f, 0f, 1080f, 1350f, Paint().apply { shader = RadialGradient(lx, ly, 760f, intArrayOf(glow or (0xB0 shl 24), glow or (0x55 shl 24), glow or (0x16 shl 24), 0), floatArrayOf(0f, .30f, .66f, 1f), Shader.TileMode.CLAMP) })
        val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        for (d in 0 until 360 step 3) {
            val a = Math.toRadians(d.toDouble()); val sx = sin(a).toFloat(); val sy = -cos(a).toFloat(); val main = d % 30 == 0
            val near = 1f - (kotlin.math.hypot(cx + sx * ring - lx, cy + sy * ring - ly) / 620f).coerceIn(0f, 1f)
            tick.strokeWidth = if (main) 7f else 4f
            tick.color = (((if (main) .42f else .16f) + near * .5f) * 255).toInt().coerceAtMost(255) shl 24 or if (near > .25f) glow else 0xFFFFFF
            val inn = ring - if (main) 44f else 24f
            drawLine(cx + sx * inn, cy + sy * inn, cx + sx * ring, cy + sy * ring, tick)
        }
        drawCircle(lx, ly, 15f, fill(0xFFFFE9E8.toInt()))

        // The slide.
        val l = 90f; val r = 990f; val t = 250f; val b = 1130f; val tear = 850f
        val ticket = Path().apply { addRoundRect(RectF(l, t, r, b), 64f, 64f, Path.Direction.CW) }
        drawPath(ticket, fill(0xF2101012.toInt()))
        drawPath(ticket, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(lx, ly, 820f, intArrayOf(glow or (0x5A shl 24), glow or (0x1C shl 24), 0), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP) })
        drawPath(ticket, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; shader = LinearGradient(r, t, l, b, intArrayOf(glow or (0xFF shl 24), 0x55FFFFFF, 0x22FFFFFF), null, Shader.TileMode.CLAMP) })
        save(); clipPath(ticket); drawRect(l, tear, r, b, fill(0x1CFFFFFF)); drawRect(l, tear, r, tear + 3f, fill(0x33FFFFFF)); restore()
        if (s.foundAt != null) {
            val dx = r - 112f; val dy = t + 208f; val dr = 46f
            drawCircle(dx, dy, dr * 2.1f, Paint().apply { shader = RadialGradient(dx, dy, dr * 2.1f, glow or (0x66 shl 24), 0, Shader.TileMode.CLAMP) })
            drawPath(Path().apply { for (i in 0 until 60) { val a = i * 2 * Math.PI / 60; val k = dr * (1 + .035 * sin(2 * a + .6) + .022 * sin(3 * a + 1.3)); val px = (dx + k * cos(a)).toFloat(); val py = (dy + k * sin(a)).toFloat(); if (i == 0) moveTo(px, py) else lineTo(px, py) }; close() }, fill(tint))
            drawCircle(dx - dr * .34f, dy - dr * .58f, dr * .11f, fill(0x99FFFFFF.toInt()))
        }

        val x = l + 62f
        val way = sans(c, 700, 58f, -1); drawText("WAY", x, t + 108f, way); val bx = x + way.measureText("WAY") + 3f
        val back = pixel(c, 58f, -1); drawText("BACK", bx, t + 108f, back); drawCircle(bx + back.measureText("BACK") + 26f, t + 88f, 10f, fill(tint))
        drawText(s.serial, r - 62f, t + 106f, sans(c, 500, 36f, 0xB3FFFFFF.toInt(), Paint.Align.RIGHT))

        val signs = s.garage.entries().filter { it.first != "ENTRANCE" }
        val first = signs.firstOrNull()
        drawText(first?.first?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "Parked", x, t + 218f, sans(c, 500, 36f, 0x99FFFFFF.toInt()))
        val big = pixel(c, 330f, -1); val word = first?.second ?: "HERE"
        while (big.measureText(word) > r - l - 110f) big.textSize -= 10f
        drawText(word, x - 14f, t + 244f + big.textSize * .74f, big)

        val rest = signs.drop(1).take(4)
        if (rest.isEmpty()) drawText(garage ?: if (s.foundAt != null) "Found my way back." else "I left it here.", x, tear + 128f, sans(c, 600, 50f, -1))
        else rest.forEachIndexed { i, (n, v) ->
            val w = (r - l - 124f) / rest.size; val p = sans(c, 600, 62f, -1); while (p.measureText(v) > w - 18f) p.textSize -= 3f
            drawText(n.lowercase().replaceFirstChar { it.uppercase() }, x + i * w, tear + 82f, sans(c, 500, 32f, 0x99FFFFFF.toInt())); drawText(v, x + i * w, tear + 152f, p)
        }
        val time = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.ENGLISH).format(Date(s.created))
        val stay = s.foundAt?.let { "Parked for ${Readout.age(it - s.created).lowercase()}" }
        drawText(listOfNotNull(garage.takeIf { rest.isNotEmpty() }, time).joinToString("  ·  "), x, b - 56f, sans(c, 500, 32f, 0xB3FFFFFF.toInt()).apply { while (measureText(listOfNotNull(garage.takeIf { rest.isNotEmpty() }, time).joinToString("  ·  ")) > r - l - 124f) textSize -= 1f })
        drawText(listOfNotNull(stay, price).joinToString("  ·  ").ifEmpty { "Still out there somewhere." }, 540f, 1222f, sans(c, 600, 40f, -1, Paint.Align.CENTER))
        drawText("No internet was used to find this car.", 540f, 1282f, sans(c, 500, 30f, 0x80FFFFFF.toInt(), Paint.Align.CENTER))
    }

    fun cost(ms: Long, rate: Double?, free: Int?, currency: String) = Cost.now(ms, rate, free)?.takeIf { it > 0 }?.let { "about ${Cost.text(it, currency)}" }
}
