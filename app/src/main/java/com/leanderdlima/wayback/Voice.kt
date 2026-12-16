package com.leanderdlima.wayback

import com.leanderdlima.wayback.core.CompassState
import com.leanderdlima.wayback.core.Confidence
import com.leanderdlima.wayback.core.GpsState
import com.leanderdlima.wayback.core.Guidance
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.core.Reason
import com.leanderdlima.wayback.core.Units

/** Every line the instrument says, in one file. Change the personality here. */
object Voice {
    // Nothing parked
    private val idle = listOf(
        "BAY IS EMPTY.",
        "YOU WILL NOT REMEMBER. THAT IS FINE.",
        "IT WAS NEAR A PILLAR. THEY ALL ARE.",
        "READY WHEN YOU ARE.",
        "LEVEL BLUE IS NOT A LEVEL. CHECK THE SIGN.",
    )
    fun idle(seed: Int, gps: GpsState): String = when (gps) {
        GpsState.SEARCHING -> "SEEKING SKY."
        GpsState.WEAK -> "ROUGH FIX. YOU CAN STILL PARK ON IT."
        GpsState.NO_PERMISSION -> "PARK ASKS FOR LOCATION ONCE. NOTES WORK WITHOUT IT."
        GpsState.OFF -> "PHONE LOCATION IS OFF. NOTES STILL WORK."
        GpsState.APPROXIMATE -> "APPROXIMATE LOCATION CANNOT FIND A CAR."
        GpsState.STALE -> "LOST THE SKY. PARK KEEPS THE LAST GOOD POSITION."
        else -> idle[Math.floorMod(seed, idle.size)]
    }

    // Status words
    fun gps(s: GpsState) = when (s) {
        GpsState.NO_PERMISSION -> "NOT ALLOWED"
        GpsState.APPROXIMATE -> "APPROX ONLY"
        GpsState.OFF -> "OFF"
        GpsState.ABSENT -> "NONE"
        GpsState.SEARCHING -> "SEARCHING"
        GpsState.LIVE -> "ACTIVE"
        GpsState.WEAK -> "WEAK"
        GpsState.STALE -> "LOST"
        GpsState.ESTIMATED -> "STEPS ONLY"
    }

    fun compass(s: CompassState) = when (s) {
        CompassState.ABSENT -> "NONE"
        CompassState.WAITING -> "WAKING"
        CompassState.OK -> "OK"
        CompassState.ROUGH -> "ROUGH"
        CompassState.UNCALIBRATED -> "CALIBRATE"
        CompassState.INTERFERENCE -> "DISTURBED"
        CompassState.TILT -> "HOLD FLAT"
        CompassState.GPS_COURSE -> "GPS COURSE"
    }

    // Find screen
    data class Alert(val title: String, val detail: String, val grave: Boolean)

    fun alert(g: Guidance, units: Units, fixAgeMs: Long?, steps: Int = 0): Alert? {
        val m = g.margin?.let { Readout.error(it, units) }.orEmpty()
        return when (g.reason) {
            Reason.NONE, Reason.ARRIVED -> null
            Reason.NO_COORDS -> Alert("NO COORDINATES ON THIS RECORD", "Saved without GPS. Follow the garage notes below.", true)
            Reason.NO_PERMISSION -> Alert("LOCATION NOT ALLOWED", "The arrow needs it. Your garage notes don't.", true)
            Reason.APPROXIMATE -> Alert("ONLY APPROXIMATE LOCATION", "That is off by a kilometre or more. Allow precise location to use the arrow.", true)
            Reason.OFF -> Alert("LOCATION IS OFF", "Switch it on in your phone's quick settings.", true)
            Reason.ABSENT -> Alert("NO GPS HARDWARE", "This device can only keep garage notes.", true)
            Reason.SEARCHING -> Alert("SEEKING SKY", "No position yet. Indoors this may never arrive, so use the notes below.", false)
            Reason.STALE -> Alert("SIGNAL LOST / ${Readout.age(fixAgeMs ?: 0)} AGO", "Showing your last known position. Don't trust the arrow.", true)
            Reason.ESTIMATED -> Alert("NO GPS / COUNTING STEPS", "$steps steps from your last fix, now $m. It gets less sure as you walk.", true)
            Reason.INSIDE_MARGIN -> Alert("INSIDE THE ERROR CIRCLE / $m", "The car is somewhere close. GPS cannot point any finer than this.", false)
            Reason.WEAK -> Alert("WEAK SIGNAL / $m", "Good for a general direction. Trust the garage notes more.", true)
            Reason.NO_COMPASS -> Alert("NO COMPASS IN THIS PHONE", "Walk a few steps and GPS will work out your direction.", true)
            Reason.CALIBRATE -> Alert("COMPASS NEEDS CALIBRATION", "Draw a slow figure eight with the phone, a few times.", true)
            Reason.INTERFERENCE -> Alert("MAGNETIC INTERFERENCE", "Steel or a magnetic case nearby. Step away from cars and pillars.", true)
            Reason.TILT -> Alert("HOLD THE PHONE FLATTER", "Screen up, top edge pointing away from you.", false)
        }
    }

    fun console(g: Guidance, aligned: Boolean): String = when {
        g.arrived -> "THIS IS THE PLACE, GIVE OR TAKE. USE YOUR EYES."
        g.reason == Reason.NO_COORDS -> "I KNOW THE LEVEL. YOU KNOW THE REST."
        g.reason == Reason.SEARCHING -> "LISTENING."
        g.reason == Reason.STALE -> "CONCRETE IS THICK."
        g.reason == Reason.ESTIMATED -> "FEELING MY WAY ALONG THE WALL."
        g.reason == Reason.INTERFERENCE -> "SOMETHING METAL IS LYING TO ME."
        g.confidence == Confidence.GHOST || g.confidence == Confidence.NONE -> "NOT SURE. NOT PRETENDING."
        g.confidence == Confidence.ROUGH -> "ROUGHLY THAT WAY."
        aligned -> "ON HEADING. WALK."
        else -> "TURN UNTIL THE ARROW POINTS UP."
    }

    // Record screen
    fun capture(phase: Capture.Phase, gps: GpsState, walked: Boolean, hasPosition: Boolean): String = when {
        phase == Capture.Phase.LOCKED && walked -> "YOU WALKED OFF, SO I STOPPED THERE. RECORDED."
        phase == Capture.Phase.LOCKED -> "POSITION RECORDED. COORDINATES STORED LOCALLY."
        gps == GpsState.OFF -> "PHONE LOCATION IS OFF. WRITE DOWN THE LEVEL."
        gps == GpsState.NO_PERMISSION || gps == GpsState.APPROXIMATE -> "NO LOCATION ACCESS. WRITE DOWN THE LEVEL."
        phase == Capture.Phase.REFINING -> "SAVED. STAND STILL AND IT GETS SHARPER."
        phase == Capture.Phase.NO_SKY && hasPosition -> "KEPT THE LAST GOOD POSITION FROM THE WAY IN."
        phase == Capture.Phase.NO_SKY -> "NO SKY DOWN HERE. THE LEVEL MATTERS MOST."
        else -> "SEEKING SKY. WRITE DOWN THE LEVEL MEANWHILE."
    }

    fun found(parkedMs: Long) = "CAR FOUND. ${Readout.clock(parkedMs)}. RECORD FILED."
    const val HISTORY_EMPTY = "NO RECORDS. SUSPICIOUSLY CLEAN."
    const val ERASED = "MEMORY ERASED. WE NEVER MET."

    /** Tap the serial plate in settings. */
    val plate = listOf(
        "STILL A COMPASS.",
        "IT DOES ONE THING.",
        "NO, IT CANNOT FIND YOUR KEYS.",
        "THE CAR IS WHERE YOU LEFT IT. THAT WAS NEVER THE PROBLEM.",
    )
}
