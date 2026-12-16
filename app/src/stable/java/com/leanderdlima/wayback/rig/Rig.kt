package com.leanderdlima.wayback.rig

import android.app.Application
import androidx.compose.runtime.Composable
import com.leanderdlima.wayback.WaybackModel
import com.leanderdlima.wayback.pixel.Motion
import com.leanderdlima.wayback.sensor.FixSource
import com.leanderdlima.wayback.sensor.Hardware
import com.leanderdlima.wayback.sensor.HeadingSource

/** The real app runs on the real phone. Nothing in this build can fake a position. */
object Rig {
    fun hardware(app: Application) = Hardware(FixSource(app), HeadingSource(app))

    @Composable
    fun Bench(vm: WaybackModel, motion: Motion) = Unit
}
