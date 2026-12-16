package com.leanderdlima.wayback

import android.app.Application
import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.leanderdlima.wayback.core.*
import com.leanderdlima.wayback.rig.*
import java.time.Duration
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

/** The DEV app's simulator drives the same app code. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rAE-w412dp-h892dp-xxhdpi")
class BenchTest {
    @get:Rule val ui = createEmptyComposeRule()
    private lateinit var vm: WaybackModel
    private fun pass(ms: Long) { var left = ms; while (left > 0) { Snapshot.sendApplyNotifications(); ShadowSystemClock.advanceBy(Duration.ofMillis(50)); shadowOf(Looper.getMainLooper()).idle(); ui.mainClock.advanceTimeBy(50); left -= 50 } }
    private fun press(t: String) { ui.onNode(hasText(t) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick); pass(400) }
    private fun shot(n: String) = ui.onRoot().captureRoboImage("build/shots/$n.png")

    @Test fun `simulate a whole trip indoors`() {
        ApplicationProvider.getApplicationContext<Application>()
        ui.mainClock.autoAdvance = false
        ActivityScenario.launch(MainActivity::class.java).onActivity { vm = it.vm }; pass(1200)
        ui.onNodeWithContentDescription("Open test bench").performSemanticsAction(SemanticsActions.OnClick); pass(400)
        press("SIMULATED GPS"); pass(2500); assertEquals(GpsState.LIVE, vm.gps)
        press("BY HAND"); SimWorld.noise = false; pass(1500); shot("60-bench-walk")
        press("PLACE"); press("150 M"); pass(5000); assertEquals(150.0, vm.guidance!!.distance!!, 8.0)
        SimWorld.manual = vm.guidance!!.bearing!!; repeat(20) { Rig.compass.fakeStep(); pass(300) }; pass(6000)
        assertTrue("20 steps of 5 m: ${vm.guidance!!.distance}", vm.guidance!!.distance!! in 40.0..62.0)
        press("BREAK"); press("±38 M"); pass(16_000); assertEquals(GpsState.WEAK, vm.gps); press("STEEL"); pass(600); assertEquals(CompassState.INTERFERENCE, vm.guidance!!.compass); shot("61-bench-break")
        press("LOST"); pass(16_000); assertEquals(GpsState.STALE, vm.gps)
        press("FIX EVERYTHING"); pass(3000); assertEquals(GpsState.LIVE, vm.gps)
        press("LIVE"); pass(500); shot("62-bench-live"); press("SPEED"); pass(500); press("DATA"); press("ADD 40 RECORDS"); assertEquals(41, vm.spots.size); press("ADD GARAGE + CAR"); assertEquals(1, vm.sites.size)
        press("HIDE"); SimWorld.pace = 8f; SimWorld.homing = true; pass(16_000); assertTrue(vm.guidance!!.arrived); shot("63-bench-hidden")
        println("RACE\n" + Race.run())
    }
}
