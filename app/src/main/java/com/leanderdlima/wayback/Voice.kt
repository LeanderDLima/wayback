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
    private val idle = listOf(
        "Ready when you are.",
        "You will not remember. That's fine.",
        "It was near a pillar. They all are.",
        "“Level blue” is not a level. Check the sign.",
        "Park. I'll do the remembering.",
    )

    fun idle(seed: Int, gps: GpsState): String = when (gps) {
        GpsState.SEARCHING -> "Looking for satellites."
        GpsState.WEAK -> "A rough fix. You can still park on it."
        GpsState.NO_PERMISSION -> "Park asks for location once. Notes work without it."
        GpsState.OFF -> "Your phone's location is off. Notes still work."
        GpsState.APPROXIMATE -> "Approximate location can't find a car."
        GpsState.STALE -> "Lost the satellites. Park keeps the last good position."
        GpsState.ABSENT -> "No GPS in this device. Notes still work."
        else -> idle[Math.floorMod(seed, idle.size)]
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

    fun guide(g: Guidance, aligned: Boolean): String = when {
        g.arrived -> "This is the place, give or take."
        g.confidence == Confidence.ROUGH -> "Roughly that way."
        aligned -> "Keep going."
        else -> "Straight line, not a walking route."
    }

    fun capture(phase: Capture.Phase, gps: GpsState, walked: Boolean, hasPosition: Boolean): String = when {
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
