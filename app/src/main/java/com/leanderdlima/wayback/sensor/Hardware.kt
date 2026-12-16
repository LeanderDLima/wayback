package com.leanderdlima.wayback.sensor

import com.leanderdlima.wayback.core.Fix
import com.leanderdlima.wayback.core.GpsState
import kotlinx.coroutines.flow.StateFlow

/** Where positions come from. The real app has one source: Android. The DEV app can stand in for it. */
interface Positions {
    val fix: StateFlow<Fix?>
    /** Satellites used to total heard, or null when GPS has not reported yet. */
    val sats: StateFlow<Pair<Int, Int>?>
    /** Every raw fix, before the better-of-two choice. */
    var onRaw: ((Fix) -> Unit)?
    val hasGps: Boolean
    fun precise(): Boolean
    fun blocker(): GpsState?
    fun listen(intervalMs: Long)
    fun stop()
    fun clear()
    fun lastKnown(): Fix?
}

data class Parts(val magnetometer: Boolean, val accelerometer: Boolean, val gyroscope: Boolean, val method: String)

interface Compass {
    val status: StateFlow<HeadingStatus>
    val parts: Parts
    /** Filtered heading from magnetic north. NaN until known. */
    val magnetic: Float
    /** Degrees per second, clockwise positive. */
    val rate: Float
    /** How far the screen leans to the right and to the top, -1..1. */
    val leanX: Float
    val leanY: Float
    var displayRotation: Int
    /** Called when the heading or the lean has moved enough to be worth drawing. */
    var onTurn: (() -> Unit)?
    var onStep: (() -> Unit)?
    fun start()
    fun stop()
    fun calibrateFor(fix: Fix)
}

/** What the app runs on. Each build flavour supplies its own in Rig.kt. */
class Hardware(val positions: Positions, val compass: Compass)
