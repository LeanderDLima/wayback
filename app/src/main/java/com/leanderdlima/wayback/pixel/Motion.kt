package com.leanderdlima.wayback.pixel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.CompassState
import com.leanderdlima.wayback.core.Confidence
import com.leanderdlima.wayback.core.Follower
import com.leanderdlima.wayback.core.Geo
import com.leanderdlima.wayback.core.Guide
import com.leanderdlima.wayback.data.Movement
import com.leanderdlima.wayback.data.North
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Turns targets from the sensors into movement with weight, and goes to sleep when nothing moves.
 * The frame loop exists only between "something changed" and "it has arrived".
 */
@Stable
class Motion(private val vm: WaybackModel) {
    val frame = Frame()

    /** Bumped when [frame] is worth drawing again. Read only while drawing. */
    var revision by mutableIntStateOf(0); private set
    var aligned by mutableStateOf(false); private set
    var turn by mutableStateOf(""); private set
    /** Eight-way version, for TalkBack and for the still mode. It changes rarely enough to be spoken. */
    var sector by mutableIntStateOf(0); private set
    /** Displayed distance in whole metres. */
    var metres by mutableIntStateOf(0); private set
    var facing by mutableIntStateOf(-1); private set

    /** Engine readings for the DEV app and the diagnostics row. */
    var frames = 0L; private set
    var rasterNs = 0L

    private val heading = Follower(28f, angular = true)
    private val bearing = Follower(4.5f, angular = true)
    private val doubt = Follower(5f, angular = false)
    private val distance = Follower(5f, angular = false)
    private var capturing = false
    private var bayClock = 0f

    var systemStill = false
    val still get() = systemStill || vm.settings.movement == Movement.STILL

    fun redraw() { revision++ }
    fun poke() { vm.wake.trySend(Unit) }

    suspend fun run() {
        poke()
        while (true) {
            vm.wake.receive()
            var last = 0L
            var moving = true
            while (moving) withFrameNanos { t ->
                moving = step(if (last == 0L) .016f else ((t - last) / 1e9f).coerceIn(0f, .1f))
                last = t
            }
        }
    }

    /** One step of everything. Returns whether another is needed. */
    private fun step(dt: Float): Boolean {
        val f = frame
        val g = vm.guidance
        val raw = vm.trueHeading()
        val c = vm.capture
        val snap = still
        var moving = false
        var changed = false

        f.still = snap
        f.hasHeading = !raw.isNaN()
        if (f.hasHeading) {
            val h = if (snap) raw else heading.step(raw, dt)
            if (abs(Geo.delta(f.heading, h)) > .05f) { f.heading = h; changed = true }
            if (!snap && abs(Geo.delta(h, raw)) > .08f) moving = true
        }
        else if (vm.heading.state == CompassState.ABSENT && f.heading != 0f) { f.heading = 0f; heading.reset(); changed = true } // a plain chart, north up
        val offset = if (vm.settings.north == North.MAGNETIC) vm.declination ?: 0f else 0f
        val shown = Geo.norm360(f.heading - offset)
        if (shown != f.shownHeading) { f.shownHeading = shown; changed = true }
        facing = if (f.hasHeading) Geo.norm360(shown).roundToInt() % 360 else -1

        // At the car there is nothing to point at: the bay stands in the middle instead.
        val pointing = g?.bearing != null && c == null
        var relative = Float.NaN
        if (pointing) {
            val b = if (snap) g.bearing else bearing.step(g.bearing, dt)
            if (!snap && abs(Geo.delta(b, g.bearing)) > .08f) moving = true
            val exact = Geo.delta(f.heading, b)
            val sure = f.hasHeading && (g.confidence == Confidence.SOLID || g.confidence == Confidence.ROUGH)
            aligned = sure && !g.arrived && abs(exact) < if (aligned) 10f else 6f
            turn = Guide.turn(exact)
            // The still arrow moves in eighths, and has to be well past the line before it does.
            if (abs(Geo.delta(sector * 45f, exact)) > 29f) sector = Math.floorMod((exact / 45f).roundToInt(), 8)
            relative = if (snap) sector * 45f else exact
        } else { aligned = false; bearing.reset() }
        if (f.aligned != aligned) { f.aligned = aligned; changed = true }
        if (relative != f.relative && !(relative.isNaN() && f.relative.isNaN())) { f.relative = relative; changed = true }

        g?.distance?.let { d ->
            val v = distance.step(d.toFloat(), dt)
            metres = v.roundToInt()
            if (abs(v - d.toFloat()) > .3f) moving = true
        } ?: distance.reset()
        val wide = doubt.step(if (pointing) g.doubt else 0f, dt)
        if (abs(wide - f.doubt) > .2f) { f.doubt = wide; moving = true; changed = true }

        fun toward(now: Float, goal: Float, perSecond: Float): Float {
            if (now == goal) return now
            changed = true
            if (snap) return goal
            val next = if (goal > now) minOf(goal, now + perSecond * dt) else maxOf(goal, now - perSecond * dt)
            if (next != goal) moving = true
            return next
        }

        val paint = if (!pointing || g.arrived) 0f else when (g.confidence) {
            Confidence.SOLID -> Instrument.SOLID; Confidence.ROUGH -> Instrument.ROUGH
            Confidence.GHOST -> Instrument.GHOST; Confidence.NONE -> 0f
        }
        f.paint = toward(f.paint, paint, 2.2f)

        if (c != null && !capturing) bayClock = 0f          // PARK pressed: paint the bay again, then drive in
        if (c == null && capturing && pointing) f.arrival = 1f // walking away: the bay leaves the middle for the edge
        if ((c != null) != capturing) { capturing = c != null; changed = true }
        f.arrival = toward(f.arrival, if (pointing && g.arrived) 1f else 0f, 2.4f)

        when {
            c != null -> {
                bayClock = toward(bayClock, 1f, 1.5f)
                f.bay = (bayClock / .62f).coerceAtMost(1f)
                val t = ((bayClock - .6f) / .4f).coerceIn(0f, 1f)
                f.carInBay = 1 - (1 - t) * (1 - t)
            }
            vm.active == null -> {
                if (f.bay != 1f || f.carInBay != 0f) changed = true
                f.bay = 1f; f.carInBay = 0f
            }
            else -> {
                // A record without coordinates still has its bay. There is just no direction to it.
                val b = if (pointing) -1f else 1f
                if (f.bay != b) changed = true
                f.bay = b; f.carInBay = 1f
            }
        }
        val acc = if (pointing) null else if (c != null) vm.spot(c.spotId)?.accuracy else if (vm.active == null) vm.fix?.accuracy else null
        val goal = acc?.let { f.reach * (.6f + .4f * sqrt(minOf(it, 60f) / 60f)) } ?: -1f
        f.errorRadius = if (goal < 0 || f.errorRadius < 0) goal.also { if (it != f.errorRadius) changed = true } else toward(f.errorRadius, goal, f.reach * 1.2f)

        if (changed) revision++
        return moving
    }

    fun drawn(ns: Long) {
        frames++
        rasterNs = if (rasterNs == 0L) ns else (rasterNs * 15 + ns) / 16
    }
}

@Composable
fun rememberMotion(vm: WaybackModel): Motion {
    val motion = remember { Motion(vm) }
    LaunchedEffect(motion) { motion.run() }
    return motion
}
