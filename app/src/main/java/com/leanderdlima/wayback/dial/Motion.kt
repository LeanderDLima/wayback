package com.leanderdlima.wayback.dial

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Color
import com.leanderdlima.wayback.Capture
import com.leanderdlima.wayback.Place
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.core.Attitude
import com.leanderdlima.wayback.core.CompassState
import com.leanderdlima.wayback.core.Confidence
import com.leanderdlima.wayback.core.Follower
import com.leanderdlima.wayback.core.Geo
import com.leanderdlima.wayback.core.GpsState
import com.leanderdlima.wayback.core.Guide
import com.leanderdlima.wayback.core.Sky
import com.leanderdlima.wayback.core.Spring
import com.leanderdlima.wayback.data.Bend
import com.leanderdlima.wayback.data.Finish
import com.leanderdlima.wayback.data.Glint
import com.leanderdlima.wayback.data.Movement
import com.leanderdlima.wayback.data.North
import com.leanderdlima.wayback.data.SunLight
import com.leanderdlima.wayback.ui.Ink
import androidx.compose.ui.graphics.lerp as mix
import kotlin.math.abs
import kotlin.math.roundToInt

/** What one frame of the dial looks like. Angles in degrees. Everything else is 0 to 1 unless it says so. */
class Look {
    /** The number on the dial, true or magnetic. */
    var heading = 0f
    var hasHeading = false
    /** The car, clockwise from the top of the phone. */
    var angle = 0f
    /** Where the light stands, the same way round. The car once there is one, and the sun before that. */
    var lamp = 0f
    /** 1 when the light is the car's, 0 when it is the sun's. And the colour that gives. */
    var car = 1f; var tint = Ink.accent
    /** The light is in the sky, the sun or the moon, and not something to walk to. */
    var sun = 0f
    /** 1 when that light is the moon. How much of its face is lit, and where its bright edge is, degrees from its top. */
    var moon = 0f; var lit = 1f; var limb = 0f
    /** A course held on the compass: how much of its mark shows, and where. */
    var way = 0f; var wayAngle = 0f
    /** How far the arrow's tail is behind its tip, degrees. */
    var trail = 0f
    /** Weights of the four shapes. */
    var arrow = 0f; var drop = 0f; var dot = 1f; var tile = 0f
    var size = 1f
    /** Nudge along the arrow when you take a step. */
    var push = 0f
    /** Roll and pitch of the arrow as a body in the air, radians. */
    var bank = 0f; var nod = 0f
    /** 0 is sharp, 1 is as far out of focus as it gets. */
    var haze = 0f
    /** Pointing at the car. */
    var lock = 0f
    /** The red light: how strong, how spread out, and where. 0 is the middle, 1 is on the ring. */
    var light = 0f; var spread = .3f; var reach = 0f
    /** The marker on the ring and the swell of the ticks under it. */
    var beacon = 0f
    var doubt = 8f
    /** Phone tilt against how you have been holding it, for depth. */
    var leanX = 0f; var leanY = 0f
    /** Which way is up: right, top, out of the screen. The reflections live by it. */
    var upX = 0f; var upY = 0f; var upZ = 1f
    /** The bubble of the level, sloshing after the real tilt. Right, top, as the sine of the tilt. And whether to show it. */
    var bubbleX = 0f; var bubbleY = 0f; var level = 0f
    /** GPS error circle, as a fraction of the dial. 0 hides it. */
    var halo = 0f
    /** A ring of light running outwards, 0 to 1. Above 1 it is gone. */
    var wave = 2f
    /** Slow pulse while waiting for GPS. */
    var breath = 0f
    var dim = 1f
    /** Chosen in settings: what the arrow is made of, and how much the light spills. */
    var finish = Finish.CERAMIC; var shine = 1f
    var bend = Bend.USUAL; var tip = 1f; var polish = Glint.USUAL.polish
    /** The car's tile is heavy: it moves about a third as far as an arrow does. */
    val weight get() = 1f - .67f * tile.coerceIn(0f, 1f)
    /** How far things follow the lean of the phone. */
    val sway get() = weight * tip
    /** Switching on, 0 to 1. The arrow does not wait for it. */
    var boot = 0f
    /** You are there, 0 to 1. The compass steps back and the ring closes. */
    var home = 0f
}

/**
 * Turns targets from the sensors into movement with weight, and goes to sleep when nothing moves.
 * The frame loop exists only between "something changed" and "it has arrived".
 */
@Stable
class Motion(private val vm: WaybackModel, private val show: Boolean = false) {
    val look = Look()

    /** Bumped when [look] is worth drawing again. Read only while drawing. */
    var revision by mutableIntStateOf(0); private set
    var aligned by mutableStateOf(false); private set
    var turn by mutableStateOf(""); private set
    /** Eight-way version, for TalkBack and the still mode. */
    var sector by mutableIntStateOf(0); private set
    var metres by mutableIntStateOf(0); private set
    /** One of eight winds you are facing, 0 for north. */
    var wind by mutableIntStateOf(0); private set
    /** The arrow has come down on the tile and the ring is shut. What you feel on arriving waits for this. */
    var landed by mutableStateOf(false); private set
    /** Whole degrees off level, 0 flat to 180 face down. Null without the sensors. */
    var tilt by mutableStateOf<Int?>(null); private set
    /** Whole degrees on the dial. Null without a compass. */
    var course by mutableStateOf<Int?>(null); private set

    /** Frames drawn and how long the drawing code took, for the diagnostics. */
    var frames = 0L; private set
    var drawNs = 0L; private set

    private val heading = Follower(50f, angular = true)
    private val bearing = Follower(4.5f, angular = true)
    private val tail = Follower(19f, angular = true)
    private val distance = Follower(6f, angular = false)
    private val doubt = Follower(6f, angular = false)
    private val restX = Follower(1.1f, angular = false)
    private val restY = Follower(1.1f, angular = false)
    private val arrow = Spring(13f, .72f)
    private val drop = Spring(13f, .72f)
    private val dot = Spring(13f, .72f, 1f)
    private val tile = Spring(14f, .62f)
    private val size = Spring(16f, .6f, 1f)
    private val push = Spring(20f, .55f)
    // Loose and a little underdamped: it banks into a turn, swings back, and nods when you step.
    private val bank = Spring(10f, .34f)
    private val nod = Spring(13f, .30f)
    private val bubbleX = Spring(11f, .42f)
    private val bubbleY = Spring(11f, .42f)
    private var swing = 0f
    private var lastAngle = Float.NaN
    private val haze = Spring(8f, 1f)
    private val home = Spring(5.5f, 1f)
    private val lock = Spring(16f, .9f)
    private val light = Spring(7f, 1f)
    private val spread = Spring(6f, 1f, .3f)
    private val reach = Spring(9f, .82f)
    private val beacon = Spring(10f, .8f)
    private val halo = Spring(9f, .85f)
    private val car = Spring(7f, 1f, if (vm.active != null || show) 1f else 0f)
    private val way = Spring(14f, .7f)
    private val day = Spring(9f, 1f)
    private var clock = 0f
    private var waveAt = 10f
    private var phase: Capture.Phase? = null
    private var wasAligned = false
    private var wasThere = false
    /** Seconds since you got there. */
    private var landing = 0f
    private var glow = Color.White
    private var lost = false

    var systemStill = false
    private val quiet get() = vm.settings.movement == Movement.CALM
    val still get() = systemStill || vm.settings.movement == Movement.STILL

    init { if (!show) vm.onStride = { if (!still && !quiet && look.arrow + look.drop > .5f) { push.velocity += 2.0f; nod.velocity += 2.6f; poke() } } }

    fun poke() { vm.wake.trySend(Unit) }

    suspend fun run() {
        if (show) return perform()
        poke()
        while (true) {
            vm.wake.receive()
            if (hidden) continue // coming back to the dial pokes it awake
            var last = 0L
            var moving = true
            while (moving) withFrameNanos { t ->
                moving = step(if (last == 0L) .008f else ((t - last) / 1e9f).coerceIn(0f, .1f))
                last = t
            }
        }
    }

    private var sunUntil = 0L
    fun showSun() { sunUntil = System.nanoTime() + 5_000_000_000L }

    /** The instrument on display in settings: turning in an unseen hand, with everything you picked applied. */
    private suspend fun perform() {
        val l = look
        l.hasHeading = true; l.arrow = 1f; l.dot = 0f; l.reach = 1f; l.beacon = 1f; l.boot = 1f; l.doubt = 8f; l.spread = .27f; l.light = .8f
        var last = 0L
        while (true) {
            withFrameNanos { t -> if (last != 0L) clock += ((t - last) / 1e9f).coerceIn(0f, .1f); last = t }
            val calm = still
            val t = if (calm) 1.2f else clock
            fun at(t: Float) = 24f + 46f * kotlin.math.sin(t * .62f) + 9f * kotlin.math.sin(t * 1.7f)
            val v = (at(t + .02f) - at(t - .02f)) / .04f
            l.heading = Geo.norm360(at(t)); l.angle = Geo.norm360(52f - at(t)); l.lamp = l.angle; l.tint = Ink.accent
            // Just picked how the sun looks: the lamp plays the sun for a moment, then goes back to being the car.
            val sunny = System.nanoTime() < sunUntil
            val bright = if (sunny && vm.settings.sun == SunLight.OFF) 0f else 1f
            l.light = .8f * bright; l.beacon = bright; l.reach = bright; l.sun = if (sunny) 1f else 0f
            if (sunny) l.tint = if (vm.settings.sun == SunLight.YELLOW) Ink.sun else Color.White
            val off = abs(Geo.delta(0f, l.angle))
            val lively = if (calm || quiet) 0f else 1f
            l.lock = (1f - (off - 5f) / 5f).coerceIn(0f, 1f); aligned = off < 7f
            l.bank = -v * .0042f * lively; l.trail = v * .10f * lively
            l.nod = .10f * kotlin.math.sin(t * 2.3f) * lively
            l.leanX = .10f * kotlin.math.sin(t * .9f) * lively; l.leanY = .07f * kotlin.math.sin(t * .7f) * lively
            l.upX = .22f * kotlin.math.sin(t * .9f); l.upY = .34f + .16f * kotlin.math.sin(t * .5f); l.upZ = kotlin.math.sqrt(1 - l.upX * l.upX - l.upY * l.upY)
            l.bubbleX = l.upX; l.bubbleY = l.upY; l.level = if (calm) 0f else 1f
            l.finish = vm.settings.finish; l.shine = vm.settings.shine.amount; l.bend = vm.settings.bend; l.tip = vm.settings.tip.amount; l.polish = vm.settings.glint.polish
            tilt = Attitude.tilt(l.upX, l.upY, l.upZ).roundToInt(); course = l.heading.roundToInt() % 360
            revision++
            if (calm) { kotlinx.coroutines.delay(250); last = 0L }
        }
    }

    private val hidden get() = vm.here.place != Place.MAIN && clock > 0f

    private fun step(dt: Float): Boolean {
        // Under a sheet the dial is frosted over. Nobody can see it move, so it does not.
        if (hidden) return false
        val l = look
        val g = vm.guidance
        val c = vm.capture
        val calm = still
        var moving = false
        clock += dt
        l.finish = vm.settings.finish; l.shine = vm.settings.shine.amount; l.bend = vm.settings.bend; l.tip = vm.settings.tip.amount; l.polish = vm.settings.glint.polish
        if (calm) l.boot = 1f else if (l.boot < 1f) { l.boot = (l.boot + dt / .55f).coerceAtMost(1f); moving = true }

        // ---- direction: exact, quick, never springy ----
        val raw = vm.trueHeading()
        l.hasHeading = !raw.isNaN()
        var shown = heading.value.takeIf { !it.isNaN() } ?: 0f
        if (l.hasHeading) {
            // Aim at where the hand will be when this frame reaches the eye. Cancels the lag of the glass itself.
            val ahead = if (calm || abs(vm.compass.rate) < 4f) raw else Geo.norm360(raw + vm.compass.rate.coerceIn(-400f, 400f) * .034f)
            shown = if (calm) raw else heading.step(ahead, dt)
            if (!calm && abs(Geo.delta(shown, ahead)) > .03f) moving = true
        } else if (vm.heading.state == CompassState.ABSENT) { shown = 0f; heading.reset() } // a plain chart, north up
        val offset = if (vm.settings.north == North.MAGNETIC) vm.declination ?: 0f else 0f
        l.heading = Geo.norm360(shown - offset)

        // Beside a car you have just parked the tile stays where it is, as while saving. It turns into the arrow once you walk off.
        val leaving = vm.leaving
        val pointing = g?.bearing != null && c == null && !leaving
        // Nothing parked: it is a compass. The arrow shows north, or the course you hold.
        val pin = vm.aim != null && c == null
        val compass = vm.active == null && c == null && !pin && (l.hasHeading || vm.heading.state == CompassState.WAITING)
        val held = if (compass) vm.way else null
        val goal = if (pointing) g.bearing else if (compass) held ?: offset else null
        if (goal != null) {
            val b = if (calm) goal else bearing.step(goal, dt)
            if (!calm && abs(Geo.delta(b, goal)) > .05f) moving = true
            val exact = Geo.delta(shown, b)
            aligned = if (compass) held != null && l.hasHeading && abs(exact) < (if (aligned) 6f else 3f)
                else l.hasHeading && g?.arrived == false && (g.confidence == Confidence.SOLID || g.confidence == Confidence.ROUGH) && abs(exact) < if (aligned) 11f else 6f
            turn = Guide.turn(exact)
            if (abs(Geo.delta(sector * 45f, exact)) > 29f) sector = Math.floorMod((exact / 45f).roundToInt(), 8)
            l.angle = if (calm && !compass) sector * 45f else Geo.norm360(exact)
            val back = if (calm || quiet || lost) { tail.reset(); tail.step(l.angle, dt) } else tail.step(l.angle, dt)
            l.trail = Geo.delta(l.angle, back).let { it / (1f + abs(it) / 34f) } // bends easily at first, and never far
            if (abs(l.trail) > .05f) moving = true
            lost = false
        } else { aligned = false; bearing.reset(); tail.reset(); l.trail = 0f; lost = true }

        if (l.hasHeading && abs(Geo.delta(wind * 45f, l.heading)) > 25f) wind = Math.floorMod((l.heading / 45f).roundToInt(), 8)
        if (held != null) l.wayAngle = Geo.norm360(held - shown)
        // The sky's own light, while there is no car to show. The sun fades out before the moon fades in, so the one lamp can be both.
        val open = compass && vm.settings.sun != SunLight.OFF && l.hasHeading
        val sun = vm.sun?.takeIf { open && Sky.sun(it.height) > 0f }
        val moon = vm.moon?.takeIf { open && Sky.moonlit(vm.sun, it) }
        val sky = if (sun != null) Sky.sun(sun.height) else if (moon != null) Sky.moon(moon.height) else 0f
        if (sun != null) {
            l.lamp = Geo.norm360(sun.bearing - shown); l.moon = 0f
            glow = if (vm.settings.sun == SunLight.YELLOW) mix(Ink.ember, Ink.sun, Sky.high(sun.height)) else Color.White
        } else if (moon != null) {
            l.lamp = Geo.norm360(moon.bearing - shown); l.moon = 1f; l.lit = moon.lit; l.limb = moon.limb; glow = Ink.moon
        } else if (!compass) l.lamp = l.angle

        g?.distance?.let { d ->
            val v = if (calm) d.toFloat() else distance.step(d.toFloat(), dt)
            metres = v.roundToInt()
            if (abs(v - d.toFloat()) > .3f) moving = true
        } ?: distance.reset()

        // ---- depth: how the phone leans against how you usually hold it ----
        if (!calm && !quiet) {
            val x = vm.compass.leanX; val y = vm.compass.leanY
            l.leanX = (x - restX.step(x, dt)).coerceIn(-.35f, .35f)
            l.leanY = (y - restY.step(y, dt)).coerceIn(-.35f, .35f)
            if (abs(l.leanX) + abs(l.leanY) > .004f) moving = true
        } else { l.leanX = 0f; l.leanY = 0f }
        val z = vm.compass.leanZ
        val felt = !z.isNaN()
        if (felt && !calm) { l.upX = vm.compass.leanX; l.upY = vm.compass.leanY; l.upZ = z } else { l.upX = 0f; l.upY = 0f; l.upZ = 1f }
        val exactTilt = if (felt) Attitude.tilt(vm.compass.leanX, vm.compass.leanY, z) else null
        // A hand is never quite still, so a number holds until it is clearly the next one.
        tilt = exactTilt?.let { hold(tilt, it, if (calm) 5 else 1) }
        course = if (l.hasHeading) hold(course, l.heading, if (calm) 5 else 1, around = true) else null

        // ---- shape, light and focus: alive ----
        fun Spring.go(goal: Float, close: Float = .002f): Float {
            if (calm) { snap(goal); return goal }
            val v = step(goal, dt)
            if (resting(goal, close)) { snap(goal); return goal }
            moving = true
            return v
        }
        l.level = if (felt && !calm) 1f else 0f
        l.bubbleX = bubbleX.go(if (felt) l.upX else 0f, .004f)
        l.bubbleY = bubbleY.go(if (felt) l.upY else 0f, .004f)
        val conf = g?.confidence
        val showArrow = pointing && !g.arrived && conf != Confidence.NONE
        val near = if (showArrow && g.distance != null) (1f - ((g.distance.toFloat() - 14f) / 36f)).coerceIn(0f, 1f) else 0f
        // Arriving takes a moment: the arrow lifts, the ring closes, and it comes down as the tile just as the ring shuts.
        val there = g?.arrived == true && c == null
        if (!there) landing = 0f else if (calm) landing = LAND else if (landing < LAND) { landing = (landing + dt).coerceAtMost(LAND); moving = true }
        val aloft = there && landing < DROP
        val showTile = !aloft && (c != null || vm.active != null && !pin && !showArrow && !(pointing && conf == Confidence.NONE && !g.arrived))
        l.arrow = arrow.go(if (showArrow) 1f - near else if (compass) 1f else 0f)
        l.drop = drop.go(if (showArrow) near else if (aloft) 1f else 0f)
        l.tile = tile.go(if (showTile) 1f else 0f)
        l.dot = dot.go(if (!showArrow && !showTile && !compass && !aloft) 1f else 0f)
        l.lock = lock.go(if (aligned && !compass && !pin || showTile && c == null && g?.arrived == true) 1f else if (c != null || leaving) 1f else 0f)
        l.size = size.go(when { aloft -> 1.22f; showArrow || compass -> if (aligned) 1.07f else 1f; g?.arrived == true -> 1.1f; else -> .86f })
        l.push = push.go(0f)
        if (dt > 0f) {
            val v = if (goal != null && !lastAngle.isNaN()) (Geo.delta(lastAngle, l.angle) / dt).coerceIn(-500f, 500f) else 0f
            swing += (v - swing) * (dt / (.05f + dt))
            lastAngle = if (goal != null) l.angle else Float.NaN
        }
        if (abs(swing) < .5f) swing = 0f
        l.bank = bank.go(if (calm || quiet) 0f else (swing * .0034f).coerceIn(-.55f, .55f), .003f)
        l.nod = nod.go(0f, .003f)
        l.haze = haze.go(when {
            compass -> when (vm.heading.state) { CompassState.UNCALIBRATED -> .9f; CompassState.INTERFERENCE -> .6f; CompassState.ROUGH, CompassState.TILT -> .3f; else -> 0f }
            !showArrow -> 0f; conf == Confidence.SOLID -> 0f; conf == Confidence.ROUGH -> .38f; else -> 1f })
        l.doubt = doubt.step(if (pointing) g.doubt.coerceIn(5f, 90f) else 8f, if (calm) 1f else dt)
        if (pointing && abs(l.doubt - g.doubt.coerceIn(5f, 90f)) > .3f) moving = true

        val inCentre = c != null || leaving || g?.arrived == true
        l.light = light.go(when {
            inCentre -> .95f
            pointing -> when (conf) { Confidence.SOLID -> if (aligned) 1f else .72f; Confidence.ROUGH -> .55f; else -> .26f }
            vm.active != null -> .5f
            // A low sun rakes across the glass softly, a high one is bright.
            sun != null -> sky * (.34f + .26f * (sun.height / 40f).coerceIn(0f, 1f))
            // A full moon lights the glass. A thin one hardly does.
            moon != null -> sky * (.08f + .24f * moon.lit)
            else -> 0f
        })
        l.spread = spread.go(when { inCentre -> .40f; pointing -> when (conf) { Confidence.SOLID -> .27f; Confidence.ROUGH -> .34f; else -> .36f }; sun != null -> .34f + .10f * (1 - Sky.high(sun.height)); else -> .34f })
        l.home = if (there && !calm) {
            // On the clock and not on a spring, so it shuts at the moment you feel it.
            val t = landing / LAND
            home.snap(maxOf(home.value, t * t * (3 - 2 * t))); home.value
        } else home.go(if (there) 1f else 0f)
        l.reach = reach.go(if (pointing && !g.arrived || sky > 0f) 1f else 0f)
        l.beacon = beacon.go(if (pointing && !g.arrived) 1f else sky)
        l.car = car.go(if (vm.active == null && c == null || pin) 0f else 1f).coerceIn(0f, 1f)
        l.sun = day.go(if (sky > 0f) 1f else 0f)
        l.tint = if (l.car > .999f) Ink.accent else mix(mix(Color.White, glow, l.sun.coerceIn(0f, 1f)), Ink.accent, l.car)
        l.way = way.go(if (held != null) 1f else 0f)
        val acc = if (pointing) null else if (c != null) vm.spot(c.spotId)?.accuracy else if (leaving) vm.active?.accuracy else if (vm.active == null && !compass) vm.fix?.accuracy else null
        l.halo = halo.go(acc?.let { .30f + .52f * kotlin.math.sqrt(it.coerceIn(0f, 60f) / 60f) } ?: 0f)

        // ---- moments ----
        if (c?.phase != phase) {
            if (c != null && phase == null || c?.phase == Capture.Phase.LOCKED) { waveAt = 0f; if (!calm) size.velocity += if (c.phase == Capture.Phase.LOCKED) 3f else -4f }
            phase = c?.phase
        }
        // The light leaves the ring and meets the arrow in the middle. As it comes down, it gives a little and the glass rings once.
        val down = there && landing >= LAND
        if (down && !wasThere) { waveAt = 0f; if (!calm) { size.velocity -= 3.2f; nod.velocity += 1.4f } }
        wasThere = down
        landed = down
        if (aligned && !wasAligned) { waveAt = minOf(waveAt, 0f); if (!calm) nod.velocity -= 2.2f }
        wasAligned = aligned
        if (waveAt < 1.2f && !calm) { waveAt += dt * 1.25f; moving = true } else if (calm) waveAt = 10f
        l.wave = if (waveAt < 0f) 2f else waveAt

        val waiting = !calm && !compass && vm.active == null && vm.gps == GpsState.SEARCHING || !calm && c?.running == true
        l.breath = if (waiting) { moving = true; .5f - .5f * kotlin.math.cos(clock * 2.6f) } else 0f

        revision++
        return moving
    }

    private fun hold(now: Int?, exact: Float, step: Int, around: Boolean = false): Int {
        val off = now?.let { if (around) abs(Geo.delta(it.toFloat(), exact)) else abs(exact - it) }
        if (off != null && off < step * .75f) return now
        val v = (exact / step).roundToInt() * step
        return if (around) v % 360 else v
    }

    private companion object {
        /** Seconds from getting there to the ring being shut, and when the arrow starts coming down. It needs about a fifth of a second. */
        const val LAND = .72f
        const val DROP = .50f
    }

    fun drew(ns: Long) { frames++; drawNs = if (drawNs == 0L) ns else (drawNs * 15 + ns) / 16 }
}

@Composable
fun rememberMotion(vm: WaybackModel, show: Boolean = false): Motion {
    val motion = remember { Motion(vm, show) }
    LaunchedEffect(motion) { motion.run() }
    return motion
}
