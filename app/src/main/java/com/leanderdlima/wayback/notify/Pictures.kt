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
import android.graphics.drawable.Icon
import com.leanderdlima.wayback.R
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.data.Cost
import com.leanderdlima.wayback.data.Prefs
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.dial.CarShape
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/** Everything WAYBACK draws outside its own window: the pictures in notifications, and the park card. */
object Pictures {
    private fun sans(c: Context, weight: Int, size: Float, colour: Int, align: Paint.Align = Paint.Align.LEFT) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = runCatching { c.resources.getFont(R.font.inter_tight) }.getOrDefault(Typeface.DEFAULT); fontVariationSettings = "'wght' $weight"
        textSize = size; color = colour; textAlign = align; letterSpacing = -.03f
    }
    private fun pixel(c: Context, size: Float, colour: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = runCatching { c.resources.getFont(R.font.departure_mono) }.getOrDefault(Typeface.MONOSPACE); textSize = size; color = colour }
    private fun fill(colour: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour }
    private fun bitmap(w: Int, h: Int = w, draw: Canvas.() -> Unit) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).draw() }
    private fun red(c: Context) = Prefs(c).load().accent.argb.toInt()
    private fun on(tint: Int) = if (android.graphics.Color.luminance(tint) > .42f) 0xFF000000.toInt() else -1

    /** The white level tile, as on the wall and in the app. Without a level, the red tile with the car. */
    fun tile(c: Context, level: String?): Icon = Icon.createWithBitmap(bitmap(192) {
        val short = level?.takeIf { it.length <= 5 }
        if (short == null) return@bitmap carTile(c, 96f, 96f, 96f)
        drawRoundRect(0f, 0f, 192f, 192f, 50f, 50f, fill(-1))
        val p = sans(c, 700, 108f, 0xFF000000.toInt(), Paint.Align.CENTER)
        while (p.measureText(short) > 164f) p.textSize -= 4f
        drawText(short, 96f, 96f + p.textSize * .355f, p)
    })

    private fun Canvas.carTile(c: Context, x: Float, y: Float, r: Float) {
        val tint = red(c)
        drawRoundRect(x - r, y - r, x + r, y + r, r * .52f, r * .52f, fill(tint))
        save(); translate(x, y + r * .04f); scale(r * 1.62f, r * 1.62f); drawPath(CarShape.path, fill(on(tint))); restore()
    }

    fun car(c: Context): Icon = Icon.createWithBitmap(bitmap(96) { carTile(c, 48f, 48f, 46f) })

    /** Pointing along the bar, towards the car. */
    fun arrow(c: Context): Icon = Icon.createWithBitmap(bitmap(96) { drawCircle(48f, 48f, 47f, fill(0xFF000000.toInt())); arrow(48f, 48f, 34f, 90f) })

    private fun Canvas.arrow(x: Float, y: Float, u: Float, angle: Float) {
        val whole = Path().apply { moveTo(0f, -1f); lineTo(.80f, .78f); quadTo(.86f, .98f, .66f, .90f); lineTo(0f, .56f); lineTo(-.66f, .90f); quadTo(-.86f, .98f, -.80f, .78f); close() }
        save(); translate(x, y); rotate(angle); scale(u, u)
        drawPath(whole, fill(0xFFF4F4F7.toInt()))
        save(); clipRect(0f, -2f, 2f, 2f); drawPath(whole, fill(0xFFB4B4BC.toInt())); restore()
        restore()
    }

    /**
     * The park card: a ticket out of the machine, printed by WAYBACK. Level, place and time, and no position, so it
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

        // The ticket, with a bite out of each side where it tears.
        val l = 90f; val r = 990f; val t = 250f; val b = 1130f; val tear = 850f
        val ticket = Path().apply { addRoundRect(RectF(l, t, r, b), 64f, 64f, Path.Direction.CW) }
        val bites = Path().apply { addCircle(l, tear, 34f, Path.Direction.CW); addCircle(r, tear, 34f, Path.Direction.CW) }
        ticket.op(bites, Path.Op.DIFFERENCE)
        drawPath(ticket, fill(0xF2101012.toInt()))
        drawPath(ticket, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(lx, ly, 820f, intArrayOf(glow or (0x5A shl 24), glow or (0x1C shl 24), 0), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP) })
        drawPath(ticket, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; shader = LinearGradient(r, t, l, b, intArrayOf(glow or (0xFF shl 24), 0x55FFFFFF, 0x22FFFFFF), null, Shader.TileMode.CLAMP) })
        for (x in 0..26) drawCircle(l + 62f + x * (r - l - 124f) / 26f, tear, 4f, fill(0x4DFFFFFF))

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
