package com.leanderdlima.wayback

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.leanderdlima.wayback.data.Garage
import com.leanderdlima.wayback.data.Prefs
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.data.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Live Update needs Android 16 to exist. A second Android is a lot of memory, so this runs only with -Plive. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test fun `live update for the Now Bar`() {
        org.robolectric.Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val s = Store(app).use { st -> st.insertActive(Spot(created = System.currentTimeMillis() - 8_000_000, lat = 25.2, lon = 55.3, accuracy = 5f, garage = Garage(level = "B2", zone = "C", row = "14", pillar = "C-08", slot = "142"))) }
        val w = com.leanderdlima.wayback.notify.Watch
        val plain = w.parked(app, s); assertTrue(plain.hasPromotableCharacteristics()); assertTrue(plain.extras.getBoolean("android.requestPromotedOngoing")); assertEquals("B2", plain.shortCriticalText); assertEquals("Parked at B2 C 14 C-08 142", plain.extras.getCharSequence("android.title").toString())
        val timed = w.parked(app, s.copy(remindAt = System.currentTimeMillis() + 3_600_000)); assertTrue(timed.extras.getBoolean("android.chronometerCountDown")); assertEquals("android.app.Notification\$ProgressStyle", timed.extras.getString("android.template")); assertNotNull(timed.getLargeIcon())
        assertTrue(timed.hasPromotableCharacteristics())
        val away = w.guiding(app, s, "124 m north", "GPS ±5 m", 30, 154); assertTrue(away.hasPromotableCharacteristics()); assertEquals("124 m", away.shortCriticalText)
        Prefs(app).away = s.id to 900; assertEquals(15, w.walk(app, s)); assertEquals(20 * 60_000L, w.lead(app, s))
        fun pic(n: String, i: android.graphics.drawable.Icon) = i.loadDrawable(app)!!.let { d -> val b = android.graphics.Bitmap.createBitmap(192, 192, android.graphics.Bitmap.Config.ARGB_8888); d.setBounds(0, 0, 192, 192); d.draw(android.graphics.Canvas(b)); java.io.File("build/shots/$n.png").apply { parentFile!!.mkdirs() }.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        with(com.leanderdlima.wayback.notify.Pictures) { pic("114-tile", tile(app, "B2")); pic("115-car", car(app)); pic("116-arrow", arrow(app)); pic("117-none", tile(app, null)) }
    }
}
