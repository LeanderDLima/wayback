package com.leanderdlima.wayback.notify

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.leanderdlima.wayback.core.Fix
import com.leanderdlima.wayback.core.Geo
import com.leanderdlima.wayback.core.Guide
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.core.Smoother
import com.leanderdlima.wayback.data.Prefs
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.data.Store
import com.leanderdlima.wayback.sensor.FixSource
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Distance and level on the lock screen, for walking back with the phone put away. Off unless asked for. It starts
 * only from the open app, always shows itself, and ends by itself: on arrival, or after twenty minutes.
 *
 * Distance and compass point only. With the screen off nobody is holding an arrow, so none is promised.
 */
class GuideService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var source: FixSource? = null
    private val smoother = Smoother()
    private var spot: Spot? = null
    private var whole = 0
    private var near = 0
    private var last: Fix? = null
    private var told = ""

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == STOP) { end(); return START_NOT_STICKY }
        val s = runCatching { Store(this).use { st -> st.all().firstOrNull { it.active && it.hasPosition } } }.getOrNull()
        if (s == null) { end(); return START_NOT_STICKY }
        spot = s
        val n = Watch.guiding(this, s, "Finding you", "", 0, 1)
        val ok = runCatching { if (Build.VERSION.SDK_INT >= 29) startForeground(Watch.ID_GUIDE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) else startForeground(Watch.ID_GUIDE, n) }.isSuccess
        if (!ok) { stopSelf(); return START_NOT_STICKY }
        if (source == null) source = FixSource(this).also { it.onRaw = ::onFix; it.listen(4_000) }
        main.removeCallbacksAndMessages(null)
        main.postDelayed({ end() }, LONGEST_MS)
        main.postDelayed(::watchdog, 15_000)
        return START_NOT_STICKY
    }

    /** Public so a test can walk it home. */
    fun onFix(raw: Fix) {
        val s = spot ?: return
        val f = smoother.push(raw); last = f
        val d = Geo.distance(f.lat, f.lon, s.lat!!, s.lon!!)
        val margin = sqrt(f.accuracy * f.accuracy + s.error * s.error)
        if (whole < d) whole = d.roundToInt().coerceAtLeast(1)
        val set = Prefs(this).load()
        // Twice in a row, so one lucky reading does not end it.
        near = if (margin <= Guide.ARRIVE_MAX_MARGIN && d <= maxOf(set.arriveM.toDouble(), margin.toDouble())) near + 1 else 0
        if (near >= 2) { end(); Watch.near(this, s); return }
        say("${Readout.distance(d, margin, set.units).toString().lowercase()} ${WAYS[(((Geo.bearing(f.lat, f.lon, s.lat, s.lon) + 22.5f) / 45f).toInt()) % 8]}", "GPS ${Readout.error(f.accuracy, set.units).lowercase()}", d)
    }

    private fun watchdog() {
        val f = last; val s = spot
        if (f != null && s != null && f.ageMs(SystemClock.elapsedRealtime()) > 20_000) say("Signal lost", "last seen ${Readout.distance(Geo.distance(f.lat, f.lon, s.lat!!, s.lon!!), 99f, Prefs(this).load().units).toString().lowercase()} away", null)
        main.postDelayed(::watchdog, 15_000)
    }

    private fun say(title: String, detail: String, left: Double?) {
        if (title + detail == told) return
        told = title + detail
        Watch.show(this, Watch.ID_GUIDE, Watch.guiding(this, spot ?: return, title, detail, whole - (left?.roundToInt() ?: whole), whole))
    }

    private fun end() { main.removeCallbacksAndMessages(null); source?.stop(); source = null; stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    override fun onDestroy() { main.removeCallbacksAndMessages(null); source?.stop(); super.onDestroy() }

    companion object {
        const val STOP = "com.leanderdlima.wayback.STOP_GUIDE"
        private const val LONGEST_MS = 20 * 60_000L
        private val WAYS = listOf("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west")
        fun start(c: Context) { if (Watch.allowed(c)) runCatching { c.startForegroundService(Intent(c, GuideService::class.java)) } }
        fun stop(c: Context) { runCatching { c.stopService(Intent(c, GuideService::class.java)) } }
    }
}
