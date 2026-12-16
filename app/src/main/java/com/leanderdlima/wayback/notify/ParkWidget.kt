package com.leanderdlima.wayback.notify

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.leanderdlima.wayback.MainActivity
import com.leanderdlima.wayback.R
import com.leanderdlima.wayback.data.Prefs
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.data.Store

/**
 * The parking record on the home screen: the same sign as in the app, and a clock Android runs by itself. It is
 * redrawn only when the record changes, so it costs nothing in between.
 */
class ParkWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = ids.forEach { m.updateAppWidget(it, views(c, spot(c), m.getAppWidgetOptions(it))) }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) = m.updateAppWidget(id, views(c, spot(c), o))

    companion object {
        private fun spot(c: Context) = runCatching { Store(c).use { s -> s.all().firstOrNull { it.active } } }.getOrNull()

        fun refresh(c: Context) {
            val m = AppWidgetManager.getInstance(c) ?: return
            val ids = runCatching { m.getAppWidgetIds(ComponentName(c, ParkWidget::class.java)) }.getOrNull() ?: return
            if (ids.isEmpty()) return
            val s = spot(c)
            ids.forEach { runCatching { m.updateAppWidget(it, views(c, s, m.getAppWidgetOptions(it))) } }
        }

        fun views(c: Context, s: Spot?, o: Bundle?): RemoteViews {
            val d = c.resources.displayMetrics.density
            val wide = ((o?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0).takeIf { it > 60 } ?: 300) - 28
            val v = RemoteViews(c.packageName, R.layout.widget)
            v.setImageViewBitmap(R.id.mark, mark(c, d, s != null))
            v.setViewVisibility(R.id.mark, if (s != null && wide < 220) View.INVISIBLE else View.VISIBLE)
            v.setOnClickPendingIntent(R.id.root, Watch.launch(c, if (s == null) MainActivity.PARK else MainActivity.RETURN))
            v.setViewVisibility(R.id.clock, if (s == null) View.GONE else View.VISIBLE)
            v.setImageViewBitmap(R.id.sign, if (s == null) button(c, d, wide) else sign(c, d, wide, s))
            v.setContentDescription(R.id.sign, if (s == null) "Park here" else "Find my car. " + s.garage.entries().joinToString { "${it.first.lowercase()} ${it.second}" })
            if (s != null) v.setChronometer(R.id.clock, SystemClock.elapsedRealtime() - (System.currentTimeMillis() - s.created), null, true)
            return v
        }

        private fun face(c: Context, weight: Int, size: Float, colour: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = runCatching { c.resources.getFont(R.font.inter_tight) }.getOrDefault(Typeface.DEFAULT); fontVariationSettings = "'wght' $weight"; textSize = size; color = colour; textAlign = Paint.Align.CENTER }

        private fun mark(c: Context, d: Float, parked: Boolean): Bitmap {
            val a = face(c, 700, 17 * d, -1).apply { textAlign = Paint.Align.LEFT }
            val b = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = runCatching { c.resources.getFont(R.font.departure_mono) }.getOrDefault(Typeface.MONOSPACE); textSize = 17 * d; color = -1 }
            val x = a.measureText("WAY") + d; val y = 17 * d
            return Bitmap.createBitmap((x + b.measureText("BACK") + 15 * d).toInt(), (22 * d).toInt(), Bitmap.Config.ARGB_8888).also { m ->
                val k = Canvas(m); k.drawText("WAY", 0f, y, a); k.drawText("BACK", x, y, b)
                k.drawCircle(m.width - 5 * d, 11 * d, 3 * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (parked) Prefs(c).load().accent.argb.toInt() else 0x80FFFFFF.toInt() })
            }
        }

        private fun button(c: Context, d: Float, wide: Int): Bitmap = Bitmap.createBitmap((wide * d).toInt(), (58 * d).toInt(), Bitmap.Config.ARGB_8888).also { m ->
            val tint = Prefs(c).load().accent.argb.toInt()
            val k = Canvas(m); k.drawRoundRect(0f, 0f, m.width.toFloat(), m.height.toFloat(), 29 * d, 29 * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint })
            val bright = android.graphics.Color.luminance(tint) > .42f
            k.drawText("Park", m.width / 2f, m.height / 2f + 7 * d, face(c, 600, 20 * d, if (bright) 0xFF000000.toInt() else -1))
        }

        /** The same joined sign as in the app. A narrow widget shows as much of it as fits, most useful first. */
        private fun sign(c: Context, d: Float, wide: Int, s: Spot): Bitmap {
            val all = s.garage.entries().filter { it.first != "ENTRANCE" }.ifEmpty { listOf("PARKED" to s.serial) }
            val parts = all.take((wide / 62).coerceIn(1, 5))
            val w = wide * d; val h = 58 * d
            return Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888).also { m ->
                val k = Canvas(m); val ground = Paint(Paint.ANTI_ALIAS_FLAG)
                k.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w, h), 18 * d, 18 * d, Path.Direction.CW) })
                ground.color = 0xFF232325.toInt(); k.drawRect(0f, 0f, w, h, ground)
                val sum = parts.sumOf { it.second.length.coerceIn(2, 7) + 1.2 }; var x = 0f
                parts.forEachIndexed { i, (n, t) ->
                    val one = ((t.length.coerceIn(2, 7) + 1.2) / sum * w).toFloat(); val first = i == 0
                    if (first) { ground.color = -1; k.drawRect(0f, 0f, one, h, ground) } else if (i > 1) { ground.color = 0x1FFFFFFF; k.drawRect(x, 15 * d, x + d, h - 15 * d, ground) }
                    k.drawText(n.lowercase().replaceFirstChar { it.uppercase() }, x + one / 2, 20 * d, face(c, 500, 10.5f * d, if (first) 0x99000000.toInt() else 0x80FFFFFF.toInt()))
                    val p = face(c, if (first) 700 else 600, (if (first) 23 else 20) * d, if (first) 0xFF000000.toInt() else -1)
                    while (p.measureText(t) > one - 8 * d && p.textSize > 10 * d) p.textSize -= d
                    k.drawText(t, x + one / 2, 43 * d, p); x += one
                }
            }
        }
    }
}
