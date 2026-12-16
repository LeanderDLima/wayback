package com.leanderdlima.wayback.rig

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.leanderdlima.wayback.core.Estimator
import com.leanderdlima.wayback.core.Geo
import kotlin.math.cos
import kotlin.math.sin

/** The pretend world behind WAYBACK DEV. Only this build contains it. */
object SimWorld {
    enum class Signal(val metres: Float) { GOOD(4f), FAIR(12f), WEAK(38f), LOST(0f) }
    enum class Fault { NONE, HOLD, STEEL, UNCALIBRATED, NO_COMPASS, TILTED }
    enum class Turn { REAL, MANUAL, SPIN }

    /** Simulated GPS. Off means the phone's own. */
    var on by mutableStateOf(false)
    var signal by mutableStateOf(Signal.GOOD)
    /** Real GPS wanders even when you stand still. So does this one. */
    var noise by mutableStateOf(true)
    var fault by mutableStateOf(Fault.NONE)
    var turn by mutableStateOf(Turn.REAL)
    var manual by mutableFloatStateOf(0f)

    /** Metres covered per real step. 0 ignores steps. */
    var stepMetres by mutableIntStateOf(5)
    /** Walks by itself, along the heading. Metres per second. */
    var pace by mutableFloatStateOf(0f)
    /** Walks by itself, straight to the car. */
    var homing by mutableStateOf(false)
    /** Hides distance and arrow, so you can test yourself against the notes. */
    var steps by mutableIntStateOf(0)

    // Dubai Mall, so a first run has a believable place to stand.
    var lat by mutableStateOf(25.19720)
    var lon by mutableStateOf(55.27960)

    fun move(heading: Float, metres: Double) {
        val a = Math.toRadians(heading.toDouble())
        lat += metres * cos(a) / Estimator.METRES
        lon += metres * sin(a) / (Estimator.METRES * cos(Math.toRadians(lat)))
    }

    fun walkToward(toLat: Double, toLon: Double, metres: Double): Boolean {
        val d = Geo.distance(lat, lon, toLat, toLon)
        if (d < 1.0) return false
        move(Geo.bearing(lat, lon, toLat, toLon), minOf(metres, d))
        return true
    }

    val log = mutableStateListOf<String>()
    fun note(line: String) {
        log.add(0, java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date()) + "  " + line)
        while (log.size > 200) log.removeAt(log.lastIndex)
    }

    fun reset() {
        signal = Signal.GOOD; noise = true; fault = Fault.NONE; turn = Turn.REAL; pace = 0f; homing = false; stepMetres = 5
    }
}
