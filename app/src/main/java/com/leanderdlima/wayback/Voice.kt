package com.leanderdlima.wayback

import com.leanderdlima.wayback.core.Air
import com.leanderdlima.wayback.core.CompassState
import com.leanderdlima.wayback.core.Confidence
import com.leanderdlima.wayback.core.GpsState
import com.leanderdlima.wayback.core.Guidance
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.core.Reason
import com.leanderdlima.wayback.core.Units
import com.leanderdlima.wayback.data.Extra

/** Every line the app says, in one file. Change the personality here. */
object Voice {
    /** Before parking: what the sky is like right now, and what that means for a record made here. */
    fun idle(gps: GpsState, accuracy: Float?, units: Units): String = when (gps) {
        GpsState.SEARCHING -> "Looking for satellites. Near a window or outside is quicker."
        GpsState.WEAK -> "A rough position. Park anyway, and add the level."
        GpsState.NO_PERMISSION -> "No location. The compass and your notes work without it."
        GpsState.OFF -> "Your phone's location is off. Notes still work."
        GpsState.APPROXIMATE -> "Approximate location can't find a car."
        GpsState.STALE -> "Lost the satellites. Park keeps the last good position."
        GpsState.ABSENT -> "No GPS in this device. Notes still work."
        else -> if ((accuracy ?: 99f) <= 6f) "Sharp position. Good to park." else "Fair position. It sharpens while you stand still."
    }

    /** On the way to a place that is not the car. */
    fun placeLine(vm: WaybackModel, g: Guidance?, aligned: Boolean): String = when {
        g == null -> idle(vm.gps, vm.fix?.accuracy, vm.settings.units)
        g.arrived || g.confidence == Confidence.SOLID -> guide(g, aligned, vm.settings.units)
        g.confidence == Confidence.ROUGH -> if (g.reason == Reason.ESTIMATED) "No GPS, so it's counting your steps." else "Roughly that way."
        else -> when (g.reason) {
            Reason.CALIBRATE -> "Draw a slow figure eight with the phone."
            Reason.INTERFERENCE -> "Steel or a magnetic case. Step away from it."
            Reason.TILT -> "Hold it flatter, screen up."
            Reason.STALE -> "Lost the satellites. This is the last direction."
            Reason.INSIDE_MARGIN -> "Very close. GPS can't point any finer."
            Reason.NO_COMPASS -> "Walk a few steps and GPS works out your direction."
            else -> idle(vm.gps, vm.fix?.accuracy, vm.settings.units)
        }
    }

    /** What is wrong on the way to the car. Beside a car you have just parked, only what would keep the arrow from ever starting. */
    fun trouble(vm: WaybackModel): Alert? {
        val g = vm.guidance ?: return null
        val lasting = g.reason == Reason.NO_PERMISSION || g.reason == Reason.APPROXIMATE || g.reason == Reason.OFF || g.reason == Reason.ABSENT
        return if (vm.leaving && !lasting) null else alert(g, vm.settings.units, vm.fix?.ageMs(vm.elapsedNow), vm.strides)
    }

    /** Saved, and not walked away yet. */
    const val LEAVING = "Off you go"
    const val LEAVING_MORE = "It's on record. The arrow starts once you've walked a little."
    val justParked = "You've just parked" to "There's nothing to find yet. The arrow starts once you've walked a little."

    val winds = listOf("North", "North east", "East", "South east", "South", "South west", "West", "North west")

    /** Under the heading while nothing is parked. Trouble first, then the course, then the sky. */
    fun compassLine(vm: WaybackModel): String = when (vm.heading.state) {
        CompassState.UNCALIBRATED -> "Draw a slow figure eight with the phone."
        CompassState.INTERFERENCE -> "Steel or a magnetic case. Step away from it."
        CompassState.TILT -> "Hold it flatter, screen up."
        else -> vm.way?.let { "Your way back is ${facing(Math.round(vm.onDial(it + 180f)) % 360)}." }
            ?: if (vm.gps != GpsState.LIVE && vm.gps != GpsState.SEARCHING) idle(vm.gps, vm.fix?.accuracy, vm.settings.units)
            else vm.sunNext?.let { "${if (it.rises) "Sunrise" else "Sunset"} at ${vm.clock(it.at)}." } ?: idle(vm.gps, vm.fix?.accuracy, vm.settings.units)
    }

    fun gps(s: GpsState) = when (s) {
        GpsState.NO_PERMISSION -> "Not allowed"
        GpsState.APPROXIMATE -> "Approximate only"
        GpsState.OFF -> "Off"
        GpsState.ABSENT -> "None"
        GpsState.SEARCHING -> "Searching"
        GpsState.LIVE -> "Good"
        GpsState.WEAK -> "Weak"
        GpsState.STALE -> "Lost"
        GpsState.ESTIMATED -> "Steps only"
    }

    fun compass(s: CompassState) = when (s) {
        CompassState.ABSENT -> "None"
        CompassState.WAITING -> "Waking"
        CompassState.OK -> "Good"
        CompassState.ROUGH -> "Rough"
        CompassState.UNCALIBRATED -> "Needs calibration"
        CompassState.INTERFERENCE -> "Disturbed"
        CompassState.HOLDING -> "Steady on gyro"
        CompassState.TILT -> "Hold it flatter"
        CompassState.GPS_COURSE -> "From GPS"
    }

    /** [title] goes in the capsule at the top, [detail] under the number. */
    data class Alert(val title: String, val detail: String, val grave: Boolean)

    fun alert(g: Guidance, units: Units, fixAgeMs: Long?, steps: Int = 0): Alert? {
        val m = g.margin?.let { Readout.error(it, units).lowercase() }.orEmpty()
        return when (g.reason) {
            Reason.NONE, Reason.ARRIVED -> null
            Reason.NO_COORDS -> Alert("Notes only", "Saved without GPS. Look for the level.", true)
            Reason.NO_PERMISSION -> Alert("Location not allowed", "The arrow needs it. Your notes don't.", true)
            Reason.APPROXIMATE -> Alert("Approximate location", "That's off by a kilometre. Allow precise location for the arrow.", true)
            Reason.OFF -> Alert("Location is off", "Switch it on in your phone's quick settings.", true)
            Reason.ABSENT -> Alert("No GPS here", "This device can only keep notes.", true)
            Reason.SEARCHING -> Alert("Finding you", "Indoors this may never arrive. The level is what counts.", false)
            Reason.STALE -> Alert(if ((fixAgeMs ?: 0) < 60_000) "Signal lost" else "Signal lost ${Readout.age(fixAgeMs ?: 0).lowercase()} ago", "Last known direction. Don't trust the arrow.", true)
            Reason.ESTIMATED -> Alert("No GPS, counting steps", "$steps steps since the last fix, so $m. Less sure as you walk.", true)
            Reason.INSIDE_MARGIN -> Alert("Very close, $m", "GPS can't point any finer than this. Look around.", false)
            Reason.WEAK -> Alert("Weak signal, $m", "Rough direction only. Trust the level more.", true)
            Reason.NO_COMPASS -> Alert("No compass", "Walk a few steps and GPS works out your direction.", true)
            Reason.CALIBRATE -> Alert("Compass needs calibration", "Draw a slow figure eight with the phone.", true)
            Reason.INTERFERENCE -> Alert("Magnetic interference", "Steel or a magnetic case. Step away from cars and pillars.", true)
            Reason.HOLDING -> Alert("Steel nearby", "Holding steady on the gyroscope.", false)
            Reason.TILT -> Alert("Hold it flatter", "Screen up, top edge pointing away from you.", false)
        }
    }

    /** A small readout: the figure that matters, and quietly after it its unit. */
    data class Reading(val name: String, val value: String, val unit: String = "", val trouble: Boolean = false, val sensor: Boolean = false, /** 0 to 4 bars, or null when there is nothing to grade. */ val bars: Int? = null)

    /** The four corners around the dial: top left, top right, bottom left, bottom right. */
    fun corners(vm: WaybackModel, motion: com.leanderdlima.wayback.dial.Motion, returning: Boolean): List<Reading?> {
        val age = vm.fix?.ageMs(vm.elapsedNow) ?: 0
        val gps = when {
            vm.gps == GpsState.STALE -> Readout.age(age).lowercase().let { Reading("Last fix", it.substringBefore(' '), it.substringAfter(' ') + " ago", trouble = true) }
            vm.gps == GpsState.ESTIMATED -> Reading("GPS lost", "${vm.strides}", "steps", trouble = true)
            vm.fix != null -> Readout.error(vm.fix!!.accuracy, vm.settings.units).lowercase().let { Reading("GPS", it.substringBefore(' '), it.substringAfter(' '), trouble = vm.gps == GpsState.WEAK) }
            else -> Reading("GPS", gps(vm.gps), trouble = vm.gps != GpsState.SEARCHING)
        }
        val state = vm.guidance?.compass ?: vm.heading.state
        val compass = when (state) {
            CompassState.OK, CompassState.ROUGH -> vm.heading.errorDeg?.let { Reading("Compass", "±${it.toInt()}°") } ?: Reading("Compass", compass(state), trouble = state == CompassState.ROUGH, sensor = true)
            CompassState.HOLDING -> Reading("Compass", "Gyro", "only")
            CompassState.UNCALIBRATED -> Reading("Compass", "Unsure", trouble = true, sensor = true)
            CompassState.TILT -> Reading("Compass", "Too steep", trouble = true, sensor = true)
            else -> Reading("Compass", compass(state), trouble = state == CompassState.INTERFERENCE || state == CompassState.ABSENT, sensor = true)
        }
        return listOf(gps.copy(bars = bars(vm.gps, vm.fix?.accuracy)), compass.copy(bars = bars(state, vm.heading.errorDeg)), motion.tilt?.let { lean(it) }, if (returning) motion.course?.let { heading(it) } else sky(vm))
    }

    private fun bars(gps: GpsState, accuracy: Float?) = when {
        gps != GpsState.LIVE && gps != GpsState.WEAK -> 0
        accuracy == null -> 0
        accuracy <= 6f -> 4
        accuracy <= 12f -> 3
        accuracy <= 25f -> 2
        else -> 1
    }
    private fun bars(s: CompassState, error: Float?) = when (s) {
        CompassState.OK -> if ((error ?: 0f) <= 10f) 4 else 3
        CompassState.HOLDING, CompassState.ROUGH, CompassState.GPS_COURSE -> 2
        CompassState.UNCALIBRATED, CompassState.INTERFERENCE, CompassState.TILT -> 1
        else -> 0
    }

    fun lean(t: Int) = Reading("Tilt", tilt(t).replaceFirstChar { it.uppercase() })
    fun heading(c: Int) = Reading("Facing", "$c°", com.leanderdlima.wayback.core.Geo.cardinal(c.toFloat()))

    /** With nothing parked the big number is the heading, so this corner has the sun, or the moon at night. With neither, which north it is. */
    private fun sky(vm: WaybackModel) = vm.sun?.takeIf { it.height > -.8f }?.let { s -> (Math.round(vm.onDial(s.bearing)) % 360).let { Reading("Sun", "$it°", com.leanderdlima.wayback.core.Geo.cardinal(it.toFloat())) } }
        ?: vm.moon?.takeIf { com.leanderdlima.wayback.core.Sky.moonlit(vm.sun, it) }?.let { m -> (Math.round(vm.onDial(m.bearing)) % 360).let { Reading("Moon", "$it°", com.leanderdlima.wayback.core.Geo.cardinal(it.toFloat())) } }
        ?: Reading("North", if (vm.declination != null && vm.settings.north == com.leanderdlima.wayback.data.North.TRUE) "True" else "Magnetic")

    /** "Your car is about 6 m below you." [c] is how far you are above it. */
    fun height(c: com.leanderdlima.wayback.core.Climb?, units: Units): String? = c?.takeIf { it.telling }?.let { "Your car is about ${span(it, units)} ${if (it.metres > 0) "below" else "above"} you." }
    /** When the car is too long ago to compare with, at least how far you have come since opening the app. */
    fun moved(c: com.leanderdlima.wayback.core.Climb?, units: Units): String? = c?.takeIf { it.telling }?.let { "You've gone ${if (it.metres > 0) "up" else "down"} about ${span(it, units)}." }
    fun span(c: com.leanderdlima.wayback.core.Climb, units: Units): String { val m = kotlin.math.abs(c.metres); return if (units == Units.METRIC) "${Math.round(m)} m" else "${Math.round(m * 3.28084 / 5) * 5} ft" }

    /** Compass trouble has its own colour, because the cure is different from GPS trouble. */
    fun isSensor(r: Reason?) = r == Reason.NO_COMPASS || r == Reason.CALIBRATE || r == Reason.INTERFERENCE || r == Reason.TILT || r == Reason.HOLDING

    const val LEVEL = "You're on your car's level."

    /** One of the readings you can put under the distance: its name and its value, or a dash when it has none right now. */
    fun extra(vm: WaybackModel, x: Extra): Pair<String, String> {
        val metric = vm.settings.units == Units.METRIC
        val f = vm.fix
        fun whole(m: Double) = if (metric) "${Math.round(m)} m" else "${Math.round(m * 3.28084)} ft"
        var name = x.label
        val value: String? = when (x) {
            Extra.HEIGHT -> if (vm.aboveCar != null) { name = "Car's height"; vm.aboveCar!!.let { if (!it.telling) "Level" else "${span(it, vm.settings.units)} ${if (it.metres > 0) "down" else "up"}" } } else vm.sinceOpening?.let { name = "Since opening";  if (!it.telling) whole(0.0) else "${if (it.metres > 0) "+" else "-"}${span(it, vm.settings.units)}" }
            Extra.PRESSURE -> vm.barometer.hpa.takeIf { !it.isNaN() }?.let { vm.airTrend?.way?.let { w -> if (w == Air.Way.FALLING) name = "Falling" else if (w == Air.Way.RISING) name = "Rising" }; String.format(java.util.Locale.US, "%.1f hPa", it) }
            Extra.SATELLITES -> vm.sats?.let { "${it.first} of ${it.second}" }
            Extra.SIGNAL -> vm.sky?.let { "${it.strength} dB" }
            Extra.BEARING -> vm.guidance?.takeIf { vm.capture == null && !vm.leaving && !it.arrived }?.bearing?.let { facing(vm.onDial(it).toInt()) }
            Extra.WALK -> vm.guidance?.takeIf { vm.capture == null && !vm.leaving && !it.arrived }?.distance?.let { d -> (d / 1.3 / 60).let { if (it < 1) "< 1 min" else "${kotlin.math.ceil(it).toInt()} min" } }
            Extra.FIELD -> vm.heading.fieldUt?.let { "${it.toInt()} µT" }
            Extra.SPEED -> f?.takeIf { vm.gps == GpsState.LIVE }?.speed?.let { if (metric) "${Math.round(it * 3.6f)} km/h" else "${Math.round(it * 2.23694f)} mph" }
            Extra.ALTITUDE -> f?.altitude?.let { whole(it) }
            Extra.SUN -> vm.sun?.let { if (it.height < -.8f) "Set" else facing(vm.onDial(it.bearing).toInt()) }
            Extra.LIGHT -> vm.dusk.lux?.let { "$it lx" }
            Extra.DUSK -> vm.sunNext?.let { if (it.rises) name = "Sunrise"; vm.clock(it.at) }
            Extra.AGE -> f?.let { Readout.age(it.ageMs(vm.elapsedNow)).lowercase() }
        }
        return name to (value ?: "–")
    }

    /** What the air has been doing, and what that usually means. It is a hint, not a forecast. */
    fun air(t: Air.Trend?): Pair<String, String> = when (t?.way) {
        null -> "Not known yet" to "It needs two looks a few hours apart, at the same height. It only measures while WAYBACK is open."
        Air.Way.STEADY -> "Steady" to "No change worth mentioning."
        Air.Way.FALLING -> "Falling" to "Down ${change(t)}. Wind or rain often follows."
        Air.Way.RISING -> "Rising" to "Up ${change(t)}. That usually means it's settling."
    }
    private fun change(t: Air.Trend) = String.format(java.util.Locale.US, "%.1f hPa in %d hours", kotlin.math.abs(t.change), Math.round(t.hours))

    /** Why a reading can never show on this phone, or null when it can. */
    fun missing(vm: WaybackModel, x: Extra): String? = when (x) {
        Extra.HEIGHT, Extra.PRESSURE -> if (vm.barometer.fitted) null else "No barometer in this phone"
        Extra.FIELD -> if (vm.compass.parts.magnetometer) null else "No compass in this phone"
        Extra.LIGHT -> if (vm.dusk.fitted) null else "No light sensor in this phone"
        Extra.SATELLITES, Extra.SIGNAL, Extra.SPEED, Extra.ALTITUDE, Extra.AGE -> if (vm.positions.hasGps) null else "No GPS in this phone"
        else -> null
    }

    fun tilt(t: Int) = if (t > 90) "face down" else if (t < 2) "flat" else "$t°"
    fun facing(c: Int) = "$c° ${com.leanderdlima.wayback.core.Geo.cardinal(c.toFloat())}"

    /** What it knows about your car, said plainly. [g] is null when nothing is parked. */
    fun certainty(g: Guidance?, units: Units): Pair<String, String> {
        val m = g?.margin?.let { Readout.error(it, units).lowercase() }
        return when {
            g == null -> "No car parked" to "Until you park, it's a compass. These are the readings a new record would start from."
            g.reason == Reason.NO_COORDS -> "I only have your notes" to "There was no signal where you parked. Go by the level."
            g.arrived -> "You're probably at your car" to "GPS can't tell any finer than $m. Look around."
            g.distance == null -> "I know where you parked, not where you are" to "Waiting for a position. Until then, go by your notes."
            g.reason == Reason.INSIDE_MARGIN -> "You're very close" to "The car is somewhere within $m, so an arrow would be a guess."
            g.confidence == Confidence.SOLID -> "I know where your car is" to "To within $m, and the arrow to within ${g.doubt.toInt().coerceAtLeast(1)}°."
            g.confidence == Confidence.ROUGH -> "I know roughly where your car is" to "To within $m, and the arrow to within ${g.doubt.toInt().coerceAtLeast(1)}°."
            else -> "I know where you parked, but can't guide you right now" to "The arrow shows the last direction I trusted. Go by your notes."
        }
    }

    fun guide(g: Guidance, aligned: Boolean, units: Units = Units.METRIC): String = when {
        g.arrived -> "Somewhere within ${g.margin?.let { Readout.error(it, units).lowercase().removePrefix("±") } ?: "a few steps"}. GPS can't point any closer."
        g.confidence == Confidence.ROUGH -> "Roughly that way."
        aligned -> "Keep going."
        else -> "Not a walking route. Go round what's in the way."
    }

    fun capture(phase: Capture.Phase, gps: GpsState, walked: Boolean, hasPosition: Boolean, poor: Boolean = false): String = when {
        phase == Capture.Phase.LOCKED && poor -> "Saved, but GPS was rough here. Add the level."
        phase == Capture.Phase.LOCKED && walked -> "You walked off, so I stopped there."
        phase == Capture.Phase.LOCKED -> "Position recorded. Stored on this phone."
        gps == GpsState.OFF -> "Your phone's location is off. Add the level."
        gps == GpsState.NO_PERMISSION || gps == GpsState.APPROXIMATE -> "No location access. Add the level."
        phase == Capture.Phase.REFINING -> "Saved. Stand still and it gets sharper."
        phase == Capture.Phase.NO_SKY && hasPosition -> "Kept the last good position from the way in."
        phase == Capture.Phase.NO_SKY -> "No signal down here. The level matters most."
        else -> "Looking for satellites. Add the level meanwhile."
    }

    const val WELCOME = "Allow your precise location and it can point you back to the car."
    const val WELCOME_NOTIFY = " Android asks about notifications next. Those are up to you."

    /** The first-open card, written like a parking ticket: what is asked for, and on what terms. */
    val ticket = listOf(
        "Location" to "Only while you're using it",
        "Notifications" to "About your car. Nothing else",
        "Internet" to "None. We never asked",
    )
    const val TICKET_PS = "P.S. We can't see where you park. We made sure."

    const val REMINDER = "Counted from now. You're told while there's still time to walk back, and again when it ends, even if WAYBACK is closed."
    const val REMINDER_BLOCKED = "Android is blocking WAYBACK's notifications, so this reminder can't reach you. Allow them in Android's settings."

    const val PASS = "Some gates give you a paper ticket. Take a picture and WAYBACK keeps it with your car, and reads the code if there is one. Keep the paper too."
    const val PASS_REDRAWN = "Drawn again from your photo. If the machine won't take it, use the paper."
    const val PASS_NONE = "No code found in this picture. If there is one, lay the ticket flat, get closer and take it again."

    fun found(parkedMs: Long) = "Found, after ${Readout.age(parkedMs).lowercase()}."
    const val HISTORY_EMPTY = "Nothing here. Suspiciously clean."
    const val ERASED = "Everything erased. We never met."

    /** Tap the name in settings. */
    val plate = listOf(
        "It points at your car. That's all it does.",
        "Still a compass.",
        "No, it can't find your keys.",
        "The car is where you left it. That was never the problem.",
    )
}
