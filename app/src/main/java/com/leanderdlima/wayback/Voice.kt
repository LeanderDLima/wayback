package com.leanderdlima.wayback

import com.leanderdlima.wayback.core.CompassState
import com.leanderdlima.wayback.core.Confidence
import com.leanderdlima.wayback.core.GpsState
import com.leanderdlima.wayback.core.Guidance
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.core.Reason
import com.leanderdlima.wayback.core.Units

/** Every line the app says, in one file. Change the personality here. */
object Voice {
    /** Before parking: what the sky is like right now, and what that means for a record made here. */
    fun idle(gps: GpsState, accuracy: Float?, units: Units): String = when (gps) {
        GpsState.SEARCHING -> "Looking for satellites. Near a window or outside is quicker."
        GpsState.WEAK -> "A rough position. Park anyway, and add the level."
        GpsState.NO_PERMISSION -> "Park asks for location once. Notes work without it."
        GpsState.OFF -> "Your phone's location is off. Notes still work."
        GpsState.APPROXIMATE -> "Approximate location can't find a car."
        GpsState.STALE -> "Lost the satellites. Park keeps the last good position."
        GpsState.ABSENT -> "No GPS in this device. Notes still work."
        else -> if ((accuracy ?: 99f) <= 6f) "Sharp position. Good to park." else "Fair position. It sharpens while you stand still."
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
            Reason.STALE -> Alert("Signal lost ${Readout.age(fixAgeMs ?: 0).lowercase()} ago", "Last known direction. Don't trust the arrow.", true)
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

    /** The four readings engraved around the dial: top left, top right, bottom left, bottom right. Name and value. */
    fun bezel(vm: WaybackModel, motion: com.leanderdlima.wayback.dial.Motion, returning: Boolean): List<Pair<String, String>?> {
        val age = vm.fix?.ageMs(vm.elapsedNow) ?: 0
        val gps = when {
            vm.gps == GpsState.STALE -> "Last fix" to "${Readout.age(age).lowercase()} ago"
            vm.gps == GpsState.ESTIMATED -> "Steps" to "${vm.strides}"
            !returning && vm.sats != null -> "Satellites" to "${vm.sats!!.first}/${vm.sats!!.second}"
            vm.fix != null -> "GPS" to Readout.error(vm.fix!!.accuracy, vm.settings.units).lowercase()
            else -> "GPS" to gps(vm.gps).lowercase()
        }
        val state = vm.guidance?.compass ?: vm.heading.state
        val compass = "Compass" to when (state) {
            CompassState.OK, CompassState.ROUGH -> vm.heading.errorDeg?.let { "±${it.toInt()}°" } ?: compass(state).lowercase()
            CompassState.HOLDING -> "on gyro"
            CompassState.UNCALIBRATED -> "unsure"
            CompassState.TILT -> "too steep"
            else -> compass(state).lowercase()
        }
        return listOf(gps, compass, motion.tilt?.let { "Tilt" to tilt(it) }, motion.course?.let { "Facing" to facing(it) })
    }

    /** "Your car is about 6 m below you." [c] is how far you are above it. */
    fun height(c: com.leanderdlima.wayback.core.Climb?, units: Units): String? = c?.takeIf { it.telling }?.let { "Your car is about ${span(it, units)} ${if (it.metres > 0) "below" else "above"} you." }
    /** When the car is too long ago to compare with, at least how far you have come since opening the app. */
    fun moved(c: com.leanderdlima.wayback.core.Climb?, units: Units): String? = c?.takeIf { it.telling }?.let { "You've gone ${if (it.metres > 0) "up" else "down"} about ${span(it, units)}." }
    fun span(c: com.leanderdlima.wayback.core.Climb, units: Units): String { val m = kotlin.math.abs(c.metres); return if (units == Units.METRIC) "${Math.round(m)} m" else "${Math.round(m * 3.28084 / 5) * 5} ft" }

    /** Compass trouble has its own colour, because the cure is different from GPS trouble. */
    fun isSensor(r: Reason?) = r == Reason.NO_COMPASS || r == Reason.CALIBRATE || r == Reason.INTERFERENCE || r == Reason.TILT || r == Reason.HOLDING

    /** One line of raw readings, for people who like them. */
    fun raw(vm: WaybackModel): String = listOfNotNull(
        vm.guidance?.bearing?.let { "Bearing ${facing(it.toInt())}" },
        vm.heading.fieldUt?.let { "Field ${it.toInt()} µT" },
        vm.sats?.let { "Satellites ${it.first}/${it.second}" },
        vm.sinceOpening?.takeIf { it.telling }?.let { "Height ${if (it.metres > 0) "+" else "-"}${span(it, vm.settings.units)}" },
    ).joinToString("  ·  ")

    fun tilt(t: Int) = if (t > 90) "face down" else if (t < 2) "flat" else "$t°"
    fun facing(c: Int) = "$c° ${com.leanderdlima.wayback.core.Geo.cardinal(c.toFloat())}"

    /** What it knows about your car, said plainly. [g] is null when nothing is parked. */
    fun certainty(g: Guidance?, units: Units): Pair<String, String> {
        val m = g?.margin?.let { Readout.error(it, units).lowercase() }
        return when {
            g == null -> "No car parked" to "These are the readings a new record would start from."
            g.reason == Reason.NO_COORDS -> "I only have your notes" to "There was no signal where you parked. Go by the level."
            g.arrived -> "You're probably at your car" to "GPS can't tell any finer than $m. Look around."
            g.distance == null -> "I know where you parked, not where you are" to "Waiting for a position. Until then, go by your notes."
            g.reason == Reason.INSIDE_MARGIN -> "You're very close" to "The car is somewhere within $m, so an arrow would be a guess."
            g.confidence == Confidence.SOLID -> "I know where your car is" to "To within $m, and the arrow to within ${g.doubt.toInt().coerceAtLeast(1)}°."
            g.confidence == Confidence.ROUGH -> "I know roughly where your car is" to "To within $m, and the arrow to within ${g.doubt.toInt().coerceAtLeast(1)}°."
            else -> "I know where you parked, but can't guide you right now" to "The arrow shows the last direction I trusted. Go by your notes."
        }
    }

    fun guide(g: Guidance, aligned: Boolean): String = when {
        g.arrived -> "This is the place, give or take."
        g.confidence == Confidence.ROUGH -> "Roughly that way."
        aligned -> "Keep going."
        else -> "Straight line, not a walking route."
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
