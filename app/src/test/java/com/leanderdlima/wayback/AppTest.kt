package com.leanderdlima.wayback

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Application
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.leanderdlima.wayback.core.*
import com.leanderdlima.wayback.data.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import kotlin.math.cos
import kotlin.math.sin

/** Drives the real app: real database, real sensor and GPS code, with the hardware played by the test. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rAE-w412dp-h892dp-xxhdpi")
class AppTest {
    @get:Rule val ui = createEmptyComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val sm = app.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private lateinit var rotation: Sensor
    private lateinit var magnet: Sensor
    private lateinit var game: Sensor
    private lateinit var air: Sensor
    private lateinit var scenario: ActivityScenario<MainActivity>
    private lateinit var vm: WaybackModel

    private val carLat = 25.11812
    private val carLon = 55.20061

    @Before fun hardware() {
        com.leanderdlima.wayback.dial.shaders = false
        rotation = ShadowSensor.newInstance(Sensor.TYPE_ROTATION_VECTOR)
        game = ShadowSensor.newInstance(Sensor.TYPE_GAME_ROTATION_VECTOR)
        magnet = ShadowSensor.newInstance(Sensor.TYPE_MAGNETIC_FIELD)
        for (s in listOf(rotation, magnet, game, ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER), ShadowSensor.newInstance(Sensor.TYPE_GYROSCOPE), ShadowSensor.newInstance(Sensor.TYPE_PRESSURE).also { air = it })) shadowOf(sm).addSensor(s)
        shadowOf(lm).setLocationEnabled(true)
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        ui.mainClock.autoAdvance = false
    }

    private fun allow() = shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
    private fun launch() { scenario = ActivityScenario.launch(MainActivity::class.java); scenario.onActivity { vm = it.vm }; pass(1500) }

    /** Lets time run on every clock the app uses. */
    private fun pass(ms: Long) {
        var left = ms
        while (left > 0) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); ShadowSystemClock.advanceBy(Duration.ofMillis(50)); shadowOf(android.os.Looper.getMainLooper()).idle(); ui.mainClock.advanceTimeBy(50); left -= 50 }
    }

    private fun gps(lat: Double, lon: Double, acc: Float = 4.6f) {
        shadowOf(lm).simulateLocation(Location(LocationManager.GPS_PROVIDER).apply {
            latitude = lat; longitude = lon; accuracy = acc; time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        })
        pass(100)
    }

    /** Turned by half-angle [z] about the vertical, then its top edge raised by [tilt] degrees. */
    private fun held(z: Double, tilt: Float): FloatArray {
        val x = Math.toRadians(tilt / 2.0)
        return floatArrayOf((cos(z) * sin(x)).toFloat(), (sin(z) * sin(x)).toFloat(), (sin(z) * cos(x)).toFloat(), (cos(z) * cos(x)).toFloat())
    }

    /** Phone held flat, top edge at [trueHeading]. */
    private fun face(trueHeading: Float, field: Float = 44f, status: Int = SensorManager.SENSOR_STATUS_ACCURACY_HIGH, ms: Long = 1600, tilt: Float = 0f) {
        val mag = trueHeading - (vm.declination ?: 0f)
        val half = Math.toRadians(-mag / 2.0)
        var t = 0L
        while (t < ms) {
            val now = SystemClock.elapsedRealtimeNanos()
            // The gyroscope's zero is arbitrary: here it is 70 degrees off.
            val g = half - Math.toRadians(35.0)
            shadowOf(sm).sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(game).setTimestamp(now).setValues(held(g, tilt)).build())
            shadowOf(sm).sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(rotation).setTimestamp(now).setValues(held(half, tilt) + .07f).build())
            shadowOf(sm).sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(magnet).setTimestamp(now).setAccuracy(status).setValues(floatArrayOf(0f, field, 0f)).build())
            pass(50); t += 50
        }
    }

    private fun press(m: SemanticsMatcher) { ui.onNode(m).performSemanticsAction(SemanticsActions.OnClick); pass(100) }
    private fun menu(name: String) { ui.onNodeWithContentDescription("Menu").performClick(); pass(700); ui.onNodeWithContentDescription(name).performClick() }
    private fun hold(name: String) { val n = ui.onNodeWithContentDescription("$name.", substring = true); n.performTouchInput { down(center) }; pass(1300); ui.onRoot().performTouchInput { up() }; pass(600) }
    private fun chip(name: String) = press(hasContentDescription(name))
    /** Scrolls the page itself. performScrollTo waits for a clock that this test drives by hand. */
    private fun reveal(text: String) {
        pass(600)
        val page = hasScrollAction() and !hasAnyAncestor(hasContentDescription("none")) and SemanticsMatcher("vertical") { SemanticsProperties.VerticalScrollAxisRange in it.config }
        repeat(60) {
            val n = ui.onAllNodesWithText(text).fetchSemanticsNodes().firstOrNull()
            if (n != null && n.boundsInRoot.height > 10 && n.boundsInRoot.bottom < ui.onRoot().fetchSemanticsNode().size.height + 1) return
            ui.onAllNodes(page).onLast().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 300f) }; pass(150)
        }
        fail("never saw $text")
    }

    private fun compassListening() = shadowOf(sm).listeners.any { it is com.leanderdlima.wayback.sensor.HeadingSource }

    private fun shot(name: String) = ui.onRoot().captureRoboImage("build/shots/$name.png")
    private fun tap(text: String) { ui.onNodeWithText(text).performClick(); pass(600) }
    /** Presses it by name, for things that may be only half on screen. */
    private fun act(text: String) { press(hasText(text) and hasClickAction()); pass(500) }
    private fun reads(text: String) = says(text)
    private fun says(text: String) = ui.onAllNodesWithContentDescription(text, substring = true).onFirst().assertExists()
    private fun sees(text: String, part: Boolean = false) = ui.onAllNodesWithText(text, substring = part).onFirst().assertExists()
    private fun store() = Store(app)
    private fun metresNorth(m: Double) = m / 111_195.0

    private fun seed(garage: Garage = Garage("B2", "C", "14", "C-08", "142", "WEST", "Near the blue elevator."), at: Boolean = true) {
        val now = System.currentTimeMillis()
        store().use { s ->
            repeat(41) { s.insertActive(Spot(created = now - (43 - it) * 86_400_000L, lat = 25.2 + it * .003, lon = 55.28, accuracy = 6f, source = Source.GPS, foundAt = now - (43 - it) * 86_400_000L + 7_000_000L + it * 400_000L, garage = Garage(listOf("B1", "L3", "G", "B2")[it % 4], listOf("A", "", "D", "F")[it % 4], listOf("7", "22", "", "3")[it % 4]))) }
            s.insertActive(Spot(created = now - 8_073_000, lat = carLat.takeIf { at }, lon = carLon.takeIf { at }, accuracy = 4.2f.takeIf { at }, source = if (at) Source.GPS else Source.NONE, heading = 112f, garage = garage))
        }
    }

    private fun walk(steps: Int, heading: Float) = repeat(steps) { vm.compass.onStep!!.invoke(); face(heading, ms = 400) }

    @Test fun `park, walk away, come back`() {
        allow(); launch()
        gps(carLat, carLon, 14f); face(20f); shot("01-empty"); reads("Facing 20°"); assertEquals(14f, vm.fix!!.accuracy, .1f)
        tap("Park")
        assertEquals("on disk at once", 14f, store().all().single().accuracy!!, .01f)
        shot("02-parking")
        repeat(4) { gps(carLat + metresNorth(if (it % 2 == 0) .6 else -.6), carLon, 4.6f); pass(900) }
        assertEquals(Capture.Phase.LOCKED, vm.capture!!.phase); sees("Position recorded", true)
        chip("Level B2"); pass(300); shot("03-recorded")
        tap("Details")
        ui.onNodeWithContentDescription("Row").performTextInput("14"); ui.onNodeWithContentDescription("Pillar").performTextInput("c-08"); pass(400); shot("04-details")
        tap("Done"); tap("Done")
        assertTrue(vm.leaving); assertFalse("nobody arrives at a car they have not left", vm.guidance!!.arrived); sees("Off you go"); sees("Parked"); reads("Parked at"); ui.onNodeWithText("You're probably at your car").assertDoesNotExist(); shot("04-leaving")
        store().all().single().let { assertEquals(Garage(level = "B2", row = "14", pillar = "C-08"), it.garage); assertEquals(4.6f, it.accuracy!!, .01f); assertTrue(Geo.distance(carLat, carLon, it.lat!!, it.lon!!) < 1); assertTrue(it.readings >= 4) }
        val saved = store().all().single()

        repeat(12) { gps(carLat - metresNorth(124.0 * (it + 1) / 12), carLon); face(0f, ms = 900) }
        repeat(6) { gps(carLat - metresNorth(124.0), carLon); face(0f, ms = 900) }
        assertEquals("the car stays put", saved, store().all().single()); assertFalse(vm.leaving)
        sees("Straight ahead"); assertEquals(Confidence.SOLID, vm.guidance!!.confidence); assertEquals(124.0, vm.guidance!!.distance!!, 2.0); shot("05-return-ahead")
        face(300f); sees("60° right"); shot("06-return-right")

        repeat(12) { gps(carLat - metresNorth(maxOf(4.0, 124.0 - 11 * it)), carLon); face(0f, ms = 900) }
        repeat(4) { gps(carLat - metresNorth(4.0), carLon); face(0f, ms = 900) }
        assertTrue(vm.guidance!!.arrived); sees("You're probably at your car"); pass(800); shot("07-arrived")
        ui.onNodeWithContentDescription("That's my car.", substring = true).performTouchInput { down(center) }; repeat(30) { if (vm.kept == null) pass(50) }; assertEquals("WB-001", vm.kept!!.serial)
        ui.onRoot().performTouchInput { up() }; for (i in 0..11) { shot("08-flown-$i"); pass(200) }; pass(900); assertNull("flown, and out of the way", vm.kept)
        assertNotNull(store().all().single().foundAt); assertNull(vm.active); tap("Bring back"); assertEquals("WB-001", vm.active!!.serial)
    }

    @Test fun `walking off ends the recording by itself`() {
        allow(); launch(); gps(carLat, carLon, 14f); face(0f); tap("Park"); gps(carLat, carLon, 13f)
        walk(6, 0f); assertFalse(vm.capture!!.running)
        gps(carLat + metresNorth(14.0), carLon, 3f); assertTrue(Geo.distance(carLat, carLon, store().all().single().lat!!, carLon) < 1)
        pass(3000); assertNotNull("still time to pick a level", vm.capture); pass(14_000); assertNull("back to the arrow", vm.capture)
    }

    private fun find(head: Float = 322f, dist: Double = 95.0, east: Double = -80.0, acc: Float = 4.6f) {
        allow(); seed(); launch()
        val lat = carLat - metresNorth(dist); val lon = carLon - east / (111_195.0 * cos(Math.toRadians(carLat)))
        repeat(3) { gps(lat, lon, acc); face(head, ms = 900) }; gps(lat, lon, acc)
    }

    @Test fun `weak signal wears the arrow`() { find(acc = 34f); sees("Weak signal", true); assertEquals(Confidence.ROUGH, vm.guidance!!.confidence); shot("11-weak"); reads("~120 m") }

    @Test fun `lost signal falls back to the wall`() {
        find(); pass(48_000); face(322f)
        sees("Signal lost", true); assertEquals(Confidence.GHOST, vm.guidance!!.confidence); ui.onNode(hasContentDescription("Pillar C-08", substring = true), useUnmergedTree = true).assertExists(); reads("Level B2"); shot("12-lost")
        gps(carLat - metresNorth(95.0), carLon); face(322f); assertEquals("recovers", Confidence.SOLID, vm.guidance!!.confidence)
    }

    @Test fun `steps carry on when GPS stops`() {
        find(head = 0f, dist = 100.0, east = 0.0); walk(40, 0f)
        assertEquals(GpsState.ESTIMATED, vm.gps); sees("counting steps", true); assertTrue("closer: ${vm.guidance!!.distance}", vm.guidance!!.distance!! in 66.0..77.0); assertEquals(Confidence.ROUGH, vm.guidance!!.confidence); shot("13-steps")
    }

    @Test fun `steel nearby is reported`() { find(); face(322f, field = 110f); sees("Steel nearby"); assertEquals(Confidence.SOLID, vm.guidance!!.confidence); repeat(52) { gps(vm.fix!!.lat, vm.fix!!.lon); face(322f, field = 110f, ms = 900) }; sees("Magnetic interference"); shot("14-steel") }
    @Test fun `bad calibration is reported`() { find(); face(322f, status = SensorManager.SENSOR_STATUS_UNRELIABLE); sees("Compass needs calibration"); assertEquals(Confidence.GHOST, vm.guidance!!.confidence) }

    @Test fun `no fix at all is still useful`() {
        allow(); seed(at = false); launch(); face(200f); sees("Notes only"); reads("Level B2"); assertNull(vm.guidance!!.distance); shot("15-notes-only")
    }

    @Test fun `a compass until you park`() {
        allow(); launch(); repeat(3) { gps(carLat, carLon); face(310f, ms = 500) }; face(310f); reads("Facing 310°"); sees("North west"); shot("60-compass")
        assertEquals("north is where the arrow goes", 0f, Geo.delta(vm.trueHeading(), 310f), 1f); assertNotNull(vm.sun); assertNotNull(vm.sunNext)
        tap("Hold course"); face(280f); sees("30° right"); sees("Your way back is 130° SE."); shot("61-course")
        face(310f); sees("On course"); shot("62-on-course"); assertNull("nothing was parked", vm.active)
        tap("Let go"); pass(300); assertNull(vm.way); face(45f); sees("North east"); shot("63-north-east")
        tap("Park"); pass(400); assertNotNull(vm.active)
    }

    @Test fun `the sun can be white, yellow or off, and every reading has its picture`() {
        // Tests run on the real clock, so stand wherever it is ten in the morning right now.
        val carLat = 10.0; val carLon = ((10 - System.currentTimeMillis() / 3_600_000.0 % 24) * 15 + 540).mod(360.0) - 180
        allow(); launch(); repeat(3) { gps(carLat, carLon); face(310f, ms = 500) }; pressure(1009f, 4)
        assertTrue("${vm.sun}", vm.sun!!.height > 10)
        for (x in SunLight.entries) { ui.runOnUiThread { vm.configure(vm.settings.copy(sun = x, detail = Detail.FULL)) }; gps(carLat, carLon); face(310f); shot("66-sun-${x.name.lowercase()}") }
        ui.runOnUiThread { vm.configure(vm.settings.copy(sun = SunLight.YELLOW, extras = listOf(Extra.SUN, Extra.DUSK, Extra.ALTITUDE, Extra.AGE))) }; gps(carLat, carLon); face(310f); shot("67-readings")
        val at = vm.positions.javaClass; fun play(name: String, v: Any) { val f = at.getDeclaredField(name); f.isAccessible = true; kotlinx.coroutines.flow.MutableStateFlow::class.java.getMethod("setValue", Any::class.java).invoke(f.get(vm.positions), v) }
        // The DEV app wraps the GPS in its simulator, which has no such fields.
        if (BuildConfig.FLAVOR == "stable") { play("_sats", 21 to 38); play("_sky", com.leanderdlima.wayback.sensor.Sky(36, true)) }
        shadowOf(lm).simulateLocation(Location(LocationManager.GPS_PROVIDER).apply { latitude = carLat; longitude = carLon; accuracy = 4.6f; speed = 1.4f; altitude = 420.0; time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() }); pass(300)
        ui.runOnUiThread { vm.configure(vm.settings.copy(extras = listOf(Extra.SATELLITES, Extra.SIGNAL, Extra.SPEED, Extra.ALTITUDE))) }; face(310f); pass(600); shot("67-readings-gps")
        ui.runOnUiThread { vm.configure(vm.settings.copy(extras = listOf(Extra.SUN, Extra.DUSK, Extra.ALTITUDE, Extra.AGE))) }
        assertEquals(SunLight.YELLOW, Prefs(app).load().sun)
        ui.runOnUiThread { vm.open(Place.READINGS) }; pass(900); shot("68-readings-page"); reveal("Sunset"); shot("69-readings-page-2")
        ui.runOnUiThread { vm.configure(vm.settings.copy(guideMin = 40, bend = Bend.FIRM, tip = Tip.NONE, glint = Glint.SHARP)) }
        val kept = Prefs(app).pack(); ui.runOnUiThread { vm.eraseEverything() }; pass(200); assertEquals(SunLight.WHITE, vm.settings.sun); assertEquals(20, vm.settings.guideMin)
        Prefs(app).unpack(Archive.read(Archive.write(emptyList(), settings = kept)).settings); assertEquals(SunLight.YELLOW, Prefs(app).load().sun)
        Prefs(app).load().let { assertEquals(40, it.guideMin); assertEquals(Bend.FIRM, it.bend); assertEquals(Tip.NONE, it.tip); assertEquals(Glint.SHARP, it.glint) }
        Prefs(app).unpack(mapOf("guide_min" to "9999", "bend" to "RUBBER")); Prefs(app).load().let { assertEquals("nonsense is ignored", 40, it.guideMin); assertEquals(Bend.USUAL, it.bend) }
    }

    @Test fun `at night the light is the moon`() {
        // Wherever on earth it is high in a dark sky right now. Around a new moon there is no such place.
        val now = System.currentTimeMillis()
        val lon = (-180 until 180 step 5).map { it.toDouble() }.filter { Sky.moonlit(Sun.at(10.0, it, now), Moon.at(10.0, it, now)) }.maxByOrNull { Moon.at(10.0, it, now).height }
        org.junit.Assume.assumeTrue(lon != null && Moon.at(10.0, lon, now).height > 6)
        allow(); launch(); repeat(3) { gps(10.0, lon!!); face(310f, ms = 500) }
        val m = vm.moon!!; assertTrue(Sky.moonlit(vm.sun, m)); face(Geo.norm360(m.bearing - 40)); assertEquals("Moon", Voice.corners(vm, com.leanderdlima.wayback.dial.Motion(vm, show = true), false).last()!!.name); shot("92-moon")
        ui.runOnUiThread { vm.configure(vm.settings.copy(sun = SunLight.OFF)) }; face(Geo.norm360(m.bearing - 40)); shot("92-moon-off")
    }

    @Test fun `a ticket comes up when you park and goes away again`() {
        allow(); launch(); gps(carLat, carLon, 14f); face(20f); tap("Park"); pass(700); shot("93-ticket-rising"); pass(1100); shot("93-ticket"); pass(4000); shot("93-ticket-gone")
        chip("Level B2"); assertEquals("B2", vm.active!!.garage.level)
        sees("WB-001"); shot("93-ticket-in-the-card")
    }

    @Test fun `with no signal, steps say you have left the car`() {
        allow(); launch(); gps(carLat, carLon); face(0f); tap("Park"); repeat(5) { gps(carLat, carLon); pass(900) }; ui.runOnUiThread { vm.settle() }; pass(300); assertTrue(vm.leaving)
        pass(48_000); assertNotEquals(GpsState.LIVE, vm.gps); assertTrue("waiting is not walking", vm.leaving); walk(12, 0f); assertTrue(vm.leaving); walk(24, 0f); assertFalse(vm.leaving)
    }

    @Test fun `beside the car it stays quiet, and taking the phone out later is coming back`() {
        allow(); launch(); repeat(3) { gps(carLat, carLon); face(0f, ms = 500) }; tap("Park"); repeat(5) { gps(carLat, carLon); pass(900) }; ui.runOnUiThread { vm.settle() }; pass(300)
        ui.runOnUiThread { vm.configure(vm.settings.copy(guideAway = true)); val s = vm.active!!; vm.edit { it.update(s.copy(created = s.created - 6 * 60_000)) } }; gps(carLat, carLon); assertTrue(vm.leaving); assertFalse("no guiding to a car beside you", vm.guidesAway())
        fun away(minutes: Long) { scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); ShadowSystemClock.advanceBy(Duration.ofMinutes(minutes)); scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); pass(1200) }
        away(2); assertTrue("a short look elsewhere", vm.leaving); scenario.recreate(); pass(800); assertTrue("turning the phone", vm.leaving)
        away(6); assertFalse(vm.leaving); repeat(4) { gps(carLat, carLon); pass(900) }; assertTrue("back at the car", vm.guidance!!.arrived)
    }

    @Test fun `the arrow lands on the tile`() {
        find(head = 0f, dist = 30.0, east = 0.0); repeat(60) { if (!vm.guidance!!.arrived) { gps(carLat - metresNorth(4.0), carLon); face(0f, ms = 100) } }; assertTrue(vm.guidance!!.arrived)
        for (i in 1..5) { pass(200); shot("94-landing-$i") }
    }

    @Test fun `the air is remembered and its trend is told`() {
        allow(); val now = System.currentTimeMillis()
        Prefs(app).air = (0..60).filter { it !in 22..34 }.map { Air.Sample(now - (61 - it) * 15 * 60_000L, 1014f - (it - 40).coerceAtLeast(0) * .25f + (it % 3) * .1f, 12f) }
        launch(); vm.positions; shadowOf(lm).simulateLocation(Location(LocationManager.GPS_PROVIDER).apply { latitude = carLat; longitude = carLon; accuracy = 4f; altitude = 14.0; time = now; elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() }); pressure(1009f, 4); face(20f)
        assertEquals(Air.Way.FALLING, vm.airTrend!!.way); assertTrue(Prefs(app).air.last().hpa == 1009f)
        ui.runOnUiThread { vm.configure(vm.settings.copy(detail = Detail.FULL)) }; pass(400); sees("Falling"); ui.runOnUiThread { vm.open(Place.INSTRUMENTS) }; pass(700); reveal("Trend"); shot("91-air")
    }

    @Test fun `readings about the car, and finding a record`() {
        find(head = 12f, east = 80.0); pressure(1009f, 3)
        ui.runOnUiThread { vm.configure(vm.settings.copy(detail = Detail.FULL, extras = listOf(Extra.BEARING, Extra.WALK, Extra.FIELD, Extra.PRESSURE))) }; gps(vm.fix!!.lat, vm.fix!!.lon); face(12f); shot("89-readings-car")
        ui.runOnUiThread { vm.open(Place.LOG) }; pass(700); ui.onNodeWithContentDescription("Find").performTextInput("B2 c-08"); pass(400); shot("89-find"); ui.onNodeWithText("Clear the log").assertDoesNotExist()
        ui.runOnUiThread { vm.home(); vm.open(Place.DIAL) }; pass(1200); ui.runOnUiThread { vm.configure(vm.settings.copy(sun = SunLight.YELLOW)) }; pass(300); reveal("Back to the usual look"); shot("89-dial-sun")
    }

    @Test fun `advanced settings open in view, are kept, and go back to usual`() {
        find(head = 12f, east = 80.0); ui.runOnUiThread { vm.open(Place.DIAL) }; pass(1200)
        reveal("Advanced"); ui.onNodeWithText("Arrow bend").assertDoesNotExist(); act("Advanced"); pass(900); shot("130-advanced"); sees("Arrow bend")
        val bottom = ui.onRoot().fetchSemanticsNode().size.height
        assertTrue("opened below the edge", ui.onNodeWithText("Arrow bend").fetchSemanticsNode().boundsInRoot.let { it.height > 10 && it.bottom <= bottom })
        ui.onNodeWithText("Metal glint").assertDoesNotExist()
        ui.runOnUiThread { vm.configure(vm.settings.copy(finish = Finish.METAL)) }; pass(400); sees("Metal glint")
        reveal("Firm"); act("Firm"); assertEquals(Bend.FIRM, Prefs(app).load().bend)
        reveal("Back to the usual look"); act("Back to the usual look"); assertEquals(Bend.USUAL, Prefs(app).load().bend); assertEquals(Finish.CERAMIC, vm.settings.finish)
        ui.runOnUiThread { vm.home(); vm.open(Place.BACK) }; pass(1000); reveal("Advanced"); act("Advanced"); pass(600); reveal("40 min"); act("40 min"); assertEquals(40, Prefs(app).load().guideMin)
    }

    @Test fun `the parking time picked stays lit`() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        find(head = 12f, east = 80.0); val id = vm.active!!.id
        ui.runOnUiThread { vm.open(Place.NOTES, id) }; pass(900); chip("Reminder 2 h"); pass(300)
        assertEquals(120, vm.endPick(vm.active!!)); assertTrue(ui.onNodeWithContentDescription("Reminder 2 h").fetchSemanticsNode().config[SemanticsProperties.Selected])
        chip("Reminder 2 h"); pass(300); assertNull("pressed again, it is off", vm.active!!.remindAt)
    }

    @Test fun `first time, it says why it wants location`() {
        launch(); sees("Allow location"); shot("64-welcome"); ui.onNodeWithText("Not now").performClick(); pass(400)
        assertFalse(vm.welcome); face(90f); sees("East"); shot("65-no-location"); assertTrue(Prefs(app).welcomed); assertFalse("Park can still ask", vm.askedLocation)
    }

    @Test fun `refused location still saves the level`() {
        app.getSharedPreferences("settings", 0).edit().putBoolean("asked_location", true).commit()
        launch(); tap("Park"); sees("No location access", true)
        chip("Level B1"); pass(200); tap("Done"); shot("16-refused")
        store().all().single().let { assertEquals("B1", it.garage.level); assertFalse(it.hasPosition) }; reads("Level B1")
    }

    @Test fun `permission taken away while navigating`() {
        find(); shadowOf(app).denyPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION); pass(1500)
        sees("Location not allowed"); assertNotEquals(Confidence.SOLID, vm.guidance!!.confidence); reads("Level B2")
    }

    @Test fun `a tap cannot replace the parked car, holding can, and undo works`() {
        allow(); seed(); launch(); gps(25.3, 55.4)
        ui.onNodeWithContentDescription("Park again", substring = true).performTouchInput { down(center) }; pass(200); ui.onNodeWithContentDescription("Park again", substring = true).performTouchInput { up() }; pass(1500); assertEquals(42, vm.spots.size)
        ui.onNodeWithContentDescription("Park again", substring = true).performTouchInput { down(center) }; pass(1200); ui.onNode(SemanticsMatcher("sign") { n -> n.config.contains(SemanticsProperties.ContentDescription) && n.config[SemanticsProperties.ContentDescription].any { it.contains("Level B2") } }, useUnmergedTree = true).assertExists()
        ui.onRoot().performTouchInput { up() }; pass(200)
        assertEquals(43, vm.spots.size); assertEquals("old one kept", "WB-042", vm.spots[1].serial)
        ui.onNodeWithContentDescription("Undo").performClick(); pass(700); assertEquals(42, vm.spots.size); assertEquals("WB-042", vm.active!!.serial)
    }

    @Test fun `pocketed without pressing Done`() {
        allow(); launch(); repeat(3) { gps(carLat, carLon); face(0f, ms = 500) }; tap("Park"); repeat(3) { gps(carLat, carLon); pass(900) }
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); ShadowSystemClock.advanceBy(Duration.ofMinutes(5)); assertNotNull(vm.capture)
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); pass(1200); assertNull("straight to the arrow", vm.capture); ui.onNodeWithContentDescription("Found it.", substring = true).assertExists()
    }

    @Test fun `driven off without pressing Done`() {
        allow(); launch(); repeat(3) { gps(carLat, carLon); face(0f, ms = 500) }; tap("Park"); repeat(5) { gps(carLat, carLon); pass(900) }
        assertNotNull(vm.capture); repeat(8) { gps(carLat + metresNorth(90.0), carLon); pass(900) }; assertNull(vm.capture); assertEquals(90.0, vm.guidance!!.distance!!, 4.0)
    }

    @Test fun `recreation and background`() {
        allow(); seed(); launch(); gps(carLat, carLon); menu("Settings"); pass(700)
        scenario.recreate(); scenario.onActivity { assertSame(vm, it.vm) }; pass(800); assertEquals(Place.SETTINGS, vm.here.place)
        ui.runOnUiThread { vm.home() }; pass(800)
        assertTrue(shadowOf(lm).getLocationRequests(LocationManager.GPS_PROVIDER).isNotEmpty())
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); pass(300)
        assertTrue("GPS off in background", shadowOf(lm).getLocationRequests(LocationManager.GPS_PROVIDER).isEmpty())
        assertFalse("sensors off in background", compassListening())
        scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); pass(1200)
        assertTrue(compassListening())
    }

    @Test fun `nothing moves, nothing is drawn`() {
        find(); pass(3000); val motion = vm.wake; assertTrue(motion.isEmpty)
    }

    @Test fun `the reminder survives a restart, and nothing else is shown while parked`() {
        allow(); shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS); seed(); launch()
        ui.runOnUiThread { vm.remind(vm.active!!.id, System.currentTimeMillis() + 3_600_000) }
        val nm = app.getSystemService(android.app.NotificationManager::class.java); val alarms = app.getSystemService(android.app.AlarmManager::class.java)
        assertEquals("parked, and quiet", 0, nm.activeNotifications.size); assertNotNull(shadowOf(alarms).nextScheduledAlarm)
        nm.cancelAll(); shadowOf(alarms).scheduledAlarms.clear()
        com.leanderdlima.wayback.notify.WatchReceiver().onReceive(app, android.content.Intent(android.content.Intent.ACTION_BOOT_COMPLETED))
        assertNotNull("alarm after restart", shadowOf(alarms).nextScheduledAlarm)
        com.leanderdlima.wayback.notify.WatchReceiver().onReceive(app, android.content.Intent(com.leanderdlima.wayback.notify.Watch.REMIND)); assertNotNull(shadowOf(nm).getNotification(2))
        ui.runOnUiThread { vm.found() }; assertNull(shadowOf(nm).getNotification(2))
    }

    @Test fun `you are told in time to walk back`() {
        allow(); seed(); launch(); val s = vm.active!!; val w = com.leanderdlima.wayback.notify.Watch
        Prefs(app).away = s.id to 900; assertEquals(15, w.walk(app, s)); assertEquals(20 * 60_000L, w.lead(app, s))
    }

    @Test fun `codes, moving the point, garages`() {
        find()
        ui.runOnUiThread { vm.open(Place.CODE, vm.active!!.id) }; pass(700); ui.onNodeWithContentDescription("Go to a Plus Code").performTextInput(PlusCode.shorten(PlusCode.encode(carLat + .01, carLon), carLat, carLon)); pass(300); says("Point me there"); shot("21-code")
        ui.runOnUiThread { vm.home(); vm.open(Place.MOVE, vm.active!!.id) }; pass(700); repeat(5) { press(hasText("N 1 m")); pass(80) }; repeat(3) { press(hasText("E 1 m")) }; pass(200); shot("22-move"); tap("Put it here")
        vm.active!!.let { assertTrue(it.refined); assertEquals(carLat, it.sensorLat!!, 1e-12); assertEquals(5.83, Geo.distance(carLat, carLon, it.lat!!, it.lon!!), .05) }
        ui.runOnUiThread { vm.undoMove(vm.active!!.id) }; assertEquals(carLat, vm.active!!.lat!!, 1e-12)
        ui.runOnUiThread { vm.saveSite(Site(name = "Mall of the Emirates", levels = "P3, P2, P1, G", clearanceCm = 200, lat = carLat, lon = carLon)); vm.saveVehicle(Vehicle(name = "Tall one", heightCm = 192)); vm.home(); vm.park() }; pass(1500)
        assertEquals("knows the place", 1L, vm.active!!.site); sees("That leaves 8 cm", true); ui.onNodeWithContentDescription("Level P3").assertExists(); shot("23-known-garage")
        ui.runOnUiThread { vm.open(Place.NOTES, vm.active!!.id) }; pass(700); shot("24-details")
    }

    @Test fun `other screens`() {
        allow(); seed(); launch(); gps(carLat, carLon); face(40f)
        menu("Parking log"); pass(700); shot("31-log")
        ui.onAllNodesWithText("WB-041", substring = true, useUnmergedTree = true).onFirst().performClick(); pass(700); shot("32-record"); ui.runOnUiThread { vm.home() }; pass(500)
        menu("Settings"); pass(700); face(40f); shot("33-settings")
        reveal("Internet permission"); pass(300); shot("35-about")
        for ((i, x) in listOf(Place.BACK, Place.PARKING, Place.READINGS, Place.TOUCH, Place.PHONE).withIndex()) { ui.runOnUiThread { vm.home(); vm.open(x) }; pass(900); shot("36-settings-$i") }; reveal("Wi-Fi")
    }

    @Test fun `other colours`() {
        find(head = 12f, east = 80.0)
        for (a in listOf(Accent.CYAN, Accent.YELLOW, Accent.WHITE)) { ui.runOnUiThread { vm.configure(vm.settings.copy(accent = a)) }; gps(vm.fix!!.lat, vm.fix!!.lon); face(40f); shot("44-" + a.name.lowercase()) }
        assertEquals("kept", Accent.WHITE, Prefs(app).load().accent)
    }

    @Test fun `morph strip`() {
        allow(); launch(); repeat(3) { gps(carLat, carLon); face(0f, ms = 500) }
        ui.onNodeWithText("Park").performSemanticsAction(SemanticsActions.OnClick); for (i in 0..7) { shot("70-park-$i"); pass(50) }
        repeat(5) { gps(carLat, carLon); pass(900) }; repeat(6) { gps(carLat - metresNorth(70.0), carLon); face(40f, ms = 500) }
        if (vm.capture != null) { vm.settle(); pass(1500) }; gps(carLat - metresNorth(70.0), carLon); face(90f); shot("71-turn-0")
        for (i in 1..7) { face(90f - i * 13f, ms = 50); shot("71-turn-$i") }
        repeat(9) { gps(carLat - metresNorth(70.0 - 7.2 * it), carLon); face(0f, ms = 900); if (it in 3..8) shot("72-near-$it") }
        for (i in 0..5) { gps(carLat - metresNorth(4.0), carLon); pass(60); shot("73-arrive-$i") }
    }

    @Test fun `tile and shortcut park once and never replace a car`() {
        allow(); launch(); gps(carLat, carLon)
        ui.runOnUiThread { vm.wantPark() }; pass(500); assertEquals(1, vm.spots.size); ui.runOnUiThread { vm.settle() }; pass(500)
        ui.runOnUiThread { vm.wantPark() }; pass(500); assertEquals("still one", 1, vm.spots.size); assertNull(vm.capture)
    }

    @Test fun `photo is kept, shown, and goes with its record`() {
        find(head = 12f, east = 80.0); val id = vm.active!!.id; val dir = java.io.File(app.filesDir, "photos")
        vm.photoFor = id; vm.photos.draftUri()
        val b = android.graphics.Bitmap.createBitmap(2400, 1800, android.graphics.Bitmap.Config.ARGB_8888); android.graphics.Canvas(b).apply { drawColor(0xFF8A8F98.toInt()); drawRect(800f, 0f, 1500f, 1800f, android.graphics.Paint().apply { color = 0xFFE9C420.toInt() }); drawText("B2 C-08", 860f, 900f, android.graphics.Paint().apply { textSize = 170f }) }
        java.io.File(dir, "draft.jpg").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        ui.runOnUiThread { vm.photoTaken() }; repeat(20) { if (vm.active!!.photo == null) { Thread.sleep(100); pass(50) } }
        val name = vm.active!!.photo!!; assertTrue(java.io.File(dir, name).exists()); assertFalse(java.io.File(dir, "draft.jpg").exists()); repeat(5) { Thread.sleep(60); pass(100) }; shot("45-photo"); ui.runOnUiThread { vm.home() }; pass(600); repeat(12) { gps(carLat, carLon); pass(900) }; repeat(6) { Thread.sleep(60); pass(500) }; assertTrue(vm.guidance!!.arrived); ui.onNodeWithContentDescription("Back to the dial").assertExists(); shot("46-photo-arrived"); ui.onNodeWithContentDescription("Back to the dial").performClick(); pass(600); ui.onNodeWithContentDescription("Back to the dial").assertDoesNotExist()
        ui.runOnUiThread { vm.delete(id) }; pass(200); assertFalse("gone with the record", java.io.File(dir, name).exists())
    }

    @Test fun `the log is a box you run a finger over`() {
        val now = System.currentTimeMillis()
        store().use { d -> for (i in 1..30) { val s = d.insertActive(Spot(created = now - (31 - i) * 86_400_000L, garage = Garage(level = "B${i % 4 + 1}", notes = "Visit $i"))); d.update(s.copy(active = false, foundAt = s.created + 3_600_000)) } }
        allow(); launch(); ui.runOnUiThread { vm.open(Place.LOG) }; pass(900); shot("32-box"); sees("Visit 30")
        val box = ui.onNode(hasScrollAction() and SemanticsMatcher("long") { SemanticsProperties.VerticalScrollAxisRange in it.config })
        box.performTouchInput { down(androidx.compose.ui.geometry.Offset(centerX, height * .2f)); repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(0f, height * .04f)) } }; pass(500); shot("32-box-flicked"); assertEquals("a finger going over them opens nothing", Place.LOG, vm.here.place)
        box.performTouchInput { up() }; pass(400); assertEquals(Place.LOG, vm.here.place)
        press(hasText("Visit 30") and hasClickAction()); pass(700); assertEquals("a tap does", Place.RECORD, vm.here.place)
    }

    @Test fun `guide by touch is on until you turn it off`() {
        app.getSharedPreferences("settings", 0).edit().clear().putBoolean("touch_guide", false).commit()
        assertTrue("off was only ever the old default", Prefs(app).load().touchGuide)
        Prefs(app).let { it.save(it.load().copy(touchGuide = false)) }; assertFalse("your own choice stays", Prefs(app).load().touchGuide)
        val kept = Prefs(app).pack(); Prefs(app).erase(); Prefs(app).unpack(kept); assertFalse("and travels in an export", Prefs(app).load().touchGuide); Prefs(app).erase()
    }

    @Test fun `the car park's ticket is read and kept, and yours can have a name`() {
        find(head = 12f, east = 80.0); val id = vm.active!!.id; val dir = java.io.File(app.filesDir, "photos")
        fun take(paint: (android.graphics.Canvas) -> Unit) {
            vm.photoFor = -id; dir.mkdirs(); val b = android.graphics.Bitmap.createBitmap(1500, 2000, android.graphics.Bitmap.Config.ARGB_8888); android.graphics.Canvas(b).apply { drawColor(0xFFF4F1EA.toInt()); paint(this) }
            java.io.File(dir, "draft.jpg").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
            ui.runOnUiThread { vm.photoTaken() }; repeat(150) { if (vm.readingPass) { Thread.sleep(100); pass(50) } }; assertFalse(vm.readingPass)
        }
        take { c -> val m = PassCode.draw("PARK*0042*2026", "QR_CODE")!!; val ink = android.graphics.Paint().apply { color = 0xFF222222.toInt() }; for (y in 0 until m.height) for (x in 0 until m.width) if (m[x, y]) c.drawRect(400f + x * 26, 600f + y * 26, 426f + x * 26, 626f + y * 26, ink) }
        val first = vm.active!!; assertEquals("PARK*0042*2026", first.passCode); assertEquals("QR_CODE", first.passKind); assertNull("not the photo of the spot", first.photo); assertTrue(java.io.File(dir, first.pass!!).exists())
        pass(400); sees("Car park's ticket"); shot("47-pass-on-the-card"); ui.runOnUiThread { vm.open(Place.PASS, id) }; pass(900); sees("PARK*0042*2026"); shot("47-pass")
        take { }; assertNull("a blank ticket has no code", vm.active!!.passCode); assertNotNull(vm.active!!.pass); assertFalse("the old picture is gone", java.io.File(dir, first.pass!!).exists()); pass(400); sees("No code found", true)
        ui.runOnUiThread { vm.dropPass(id) }; pass(600); assertNull(vm.active!!.pass)

        ui.runOnUiThread { vm.home(); vm.open(Place.NOTES, id) }; pass(900); ui.onNodeWithContentDescription("Name of this ticket").performTextInput("Mall, Saturday"); pass(700); shot("48-name")
        assertEquals("Mall, Saturday", store().all().first { it.active }.serial); ui.runOnUiThread { vm.home() }; pass(700); sees("Mall, Saturday"); shot("48-named-card")
        ui.runOnUiThread { vm.nameTicket(id, "") }; pass(300); sees("WB-042")
    }

    @Test fun `an export brings the photo back, and old exports still work`() {
        allow(); launch(); val dir = java.io.File(app.filesDir, "photos").apply { mkdirs() }
        java.io.File(dir, "7-1.jpg").outputStream().use { android.graphics.Bitmap.createBitmap(40, 30, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        val picture = java.io.File(dir, "7-1.jpg").readBytes()
        val s = com.leanderdlima.wayback.data.Spot(created = 1_700_000_000_000, lat = carLat, lon = carLon, photo = "7-1.jpg")
        ui.runOnUiThread { vm.edit { it.insertActive(s) } }; pass(300)
        val out = java.io.ByteArrayOutputStream(); assertEquals("Exported 1 record, 1 photo and your settings.", vm.exportTo(out))
        ui.runOnUiThread { vm.eraseEverything() }; pass(300); assertTrue(vm.spots.isEmpty()); assertFalse(java.io.File(dir, "7-1.jpg").exists())
        assertEquals("Imported 1 record and 1 photo.", vm.importFrom(out.toByteArray().inputStream())); ui.runOnUiThread { vm.reload() }; pass(300)
        assertArrayEquals(picture, java.io.File(dir, vm.spots.single().photo!!).readBytes())
        assertEquals("No new records in that file.", vm.importFrom(out.toByteArray().inputStream()))
        assertEquals("Imported 1 record.", vm.importFrom(Archive.write(listOf(s.copy(created = 5, photo = null))).byteInputStream()))
        assertThrows(IllegalArgumentException::class.java) { vm.importFrom("hello".byteInputStream()) }
    }

    @Test fun `tilt is measured and the instruments open from the dial`() {
        find(head = 12f, east = 80.0); shot("80-flat")
        for (t in listOf(8f, 25f, 45f, 75f)) { face(12f, tilt = t); pass(600); ui.runOnUiThread { }; shot("81-tilt-${t.toInt()}"); assertEquals(t, com.leanderdlima.wayback.core.Attitude.tilt(vm.compass.leanX, vm.compass.leanY, vm.compass.leanZ), 1.5f) }
        val f = vm.fix!!; gps(f.lat, f.lon); face(12f, tilt = 30f)
        ui.onNode(SemanticsMatcher("dial") { SemanticsActions.OnClick in it.config && it.config[SemanticsActions.OnClick].label == "Open the instruments" }).performSemanticsAction(SemanticsActions.OnClick); pass(900)
        assertEquals(Place.INSTRUMENTS, vm.here.place); shot("82-instruments"); ui.onNodeWithText("I know where your car is").assertExists(); ui.onNodeWithText("30°").assertExists()
        reveal("Barometer"); shot("83-instruments-2")
    }

    private fun pressure(hpa: Float, n: Int = 12) = repeat(n) { shadowOf(sm).sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(air).setTimestamp(SystemClock.elapsedRealtimeNanos()).setValues(floatArrayOf(hpa)).build()); pass(500) }

    @Test fun `two floors up it says the car is below`() {
        allow(); launch(); gps(carLat, carLon); pressure(1012f, 3)
        ui.onNodeWithText("Park").performSemanticsAction(SemanticsActions.OnClick); pressure(1012f, 4); ui.runOnUiThread { vm.settle() }; pass(500)
        assertNull(com.leanderdlima.wayback.Voice.height(vm.aboveCar, vm.settings.units))
        pressure(1011.28f); gps(carLat - metresNorth(60.0), carLon); face(30f); gps(carLat - metresNorth(60.0), carLon); pass(1200)
        assertEquals(6.0, vm.aboveCar!!.metres, .6); ui.onNodeWithText("Your car is about 6 m below you.").assertExists(); shot("84-floor")
    }

    private fun send(action: String, id: Long) { scenario.onActivity { a -> a.startActivity(android.content.Intent(a, MainActivity::class.java).setAction(action).putExtra("id", id)); shadowOf(a).nextStartedActivity; androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(a, android.content.Intent(a, MainActivity::class.java).setAction(action).putExtra("id", id)) }; pass(700) }

    @Test fun `car bluetooth asks, saves on yes, and protects an open record`() {
        allow(); shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS); launch(); gps(carLat, carLon)
        val car = vm.vehicles.let { vm.saveVehicle(com.leanderdlima.wayback.data.Vehicle(name = "Yaris", bluetooth = "00:11:22:33:44:55", bluetoothName = "Yaris audio")); vm.vehicles.single() }
        assertEquals("Yaris audio", car.bluetoothName)
        val nm = app.getSystemService(android.app.NotificationManager::class.java)
        com.leanderdlima.wayback.notify.CarLink.left(app, car)
        assertEquals("only asks", 0, vm.spots.size); assertEquals("Parked here?", nm.activeNotifications.single { it.id == 3 }.notification.extras.getString("android.title"))
        send(MainActivity.PARKED_HERE, car.id); assertEquals(1, vm.spots.size); assertEquals(car.id, vm.active!!.vehicle); ui.runOnUiThread { vm.settle() }; pass(400)
        com.leanderdlima.wayback.notify.CarLink.left(app, car); send(MainActivity.PARKED_HERE, car.id); assertEquals("open record untouched", 1, vm.spots.size); assertTrue(vm.notice!!.contains("WB-001"))
        ui.runOnUiThread { vm.foundByCar(vm.active!!.id) }; pass(300); assertNull(vm.active)
        Prefs(app).leftCarAt = System.currentTimeMillis() - 6 * 60_000; send(MainActivity.PARKED_HERE, car.id); assertEquals("too late to be sure", 1, vm.spots.size)
    }

    @Test fun `a dropout on the road saves nothing`() {
        allow(); launch(); com.leanderdlima.wayback.notify.CarLink.left(app, com.leanderdlima.wayback.data.Vehicle(name = "Yaris"))
        send(MainActivity.PARKED_HERE, 0); assertEquals(1, vm.spots.size)
        vm.positions.onRaw!!(com.leanderdlima.wayback.core.Fix(carLat, carLon, 5f, System.currentTimeMillis(), SystemClock.elapsedRealtime(), speed = 14f)); pass(300)
        assertEquals(0, vm.spots.size); assertEquals("You're still moving, so nothing was saved.", vm.notice)
    }

    @Test fun `dial page previews every choice`() {
        find(head = 12f, east = 80.0); ui.runOnUiThread { vm.open(Place.DIAL) }; pass(1600); shot("85-dial")
        ui.onNodeWithText("Metal").performClick(); pass(900); shot("86-metal"); assertEquals(com.leanderdlima.wayback.data.Finish.METAL, Prefs(app).load().finish)
        ui.runOnUiThread { vm.configure(vm.settings.copy(accent = Accent.CYAN, detail = com.leanderdlima.wayback.data.Detail.FULL, finish = com.leanderdlima.wayback.data.Finish.METAL)); vm.home() }; pass(1500); gps(vm.fix!!.lat, vm.fix!!.lon); face(12f, tilt = 20f); shot("87-full")
        ui.runOnUiThread { vm.configure(vm.settings.copy(accent = Accent.RED, detail = com.leanderdlima.wayback.data.Detail.MINIMAL, finish = com.leanderdlima.wayback.data.Finish.COLOUR, shine = com.leanderdlima.wayback.data.Shine.SOFT)) }; gps(vm.fix!!.lat, vm.fix!!.lon); face(12f, tilt = 20f); shot("88-minimal")
    }

    @Test fun `found it needs a hold, not a tap`() {
        find(head = 12f, east = 80.0); val id = vm.active!!.id
        val n = ui.onNodeWithContentDescription("Found it.", substring = true)
        n.performTouchInput { down(center) }; pass(450); shot("90-holding"); n.performTouchInput { up() }; pass(900); assertEquals("a tap keeps it", id, vm.active?.id)
        hold("Found it"); assertNull(vm.active); assertNotNull(vm.spot(id)!!.foundAt)
    }

    @Test fun `menu holds what is not always needed`() {
        find(head = 12f, east = 80.0); ui.onNodeWithContentDescription("Settings").assertDoesNotExist()
        ui.onNodeWithContentDescription("Menu").performClick(); pass(700); shot("91-menu"); ui.onNodeWithContentDescription("Settings").assertExists(); pass(7000); ui.onNodeWithContentDescription("Settings").assertDoesNotExist()
    }

    @Test fun `guides from the lock screen and stops at the car`() {
        allow(); shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS); seed()
        val nm = app.getSystemService(android.app.NotificationManager::class.java)
        val c = org.robolectric.Robolectric.buildService(com.leanderdlima.wayback.notify.GuideService::class.java).create().startCommand(0, 1)
        fun at(m: Double) = c.get().onFix(com.leanderdlima.wayback.core.Fix(carLat - metresNorth(m), carLon, 4f, System.currentTimeMillis(), SystemClock.elapsedRealtime().also { ShadowSystemClock.advanceBy(Duration.ofSeconds(20)) }))
        at(200.0); val n = nm.activeNotifications.single { it.id == 4 }.notification.extras
        assertTrue(n.getCharSequence("android.title").toString(), n.getCharSequence("android.title").toString().startsWith("200 m north")); assertTrue(n.getCharSequence("android.text").toString().startsWith("B2 C 14"))
        at(3.0); at(3.0); assertEquals("You're probably at your car", nm.activeNotifications.single { it.id == 4 }.notification.extras.getCharSequence("android.title").toString())
    }

    @Test fun `widget shows the sign, and Park when there is no car`() {
        val o = android.os.Bundle().apply { putInt("appWidgetMinWidth", 340) }
        fun pic(name: String, s: com.leanderdlima.wayback.data.Spot?, w: Int) { o.putInt("appWidgetMinWidth", w); val v = com.leanderdlima.wayback.notify.ParkWidget.views(app, s, o).apply(app, android.widget.FrameLayout(app)); val d = app.resources.displayMetrics.density
            v.measure(android.view.View.MeasureSpec.makeMeasureSpec((w * d).toInt(), android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec((122 * d).toInt(), android.view.View.MeasureSpec.EXACTLY)); v.layout(0, 0, v.measuredWidth, v.measuredHeight)
            val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); java.io.File("build/shots/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        seed(); val s = store().all().first { it.active }; pic("95-widget", s, 340); pic("96-widget-small", s, 160); pic("97-widget-empty", null, 340)
    }

    @Test fun `the car is a solid thing`() {
        find(head = 12f, dist = 3.0, east = 0.0); pass(2500); assertTrue(vm.guidance!!.arrived); shot("100-car-flat")
        face(12f, tilt = 24f, ms = 250); shot("101-car-tilted")
    }

    @Test fun `places never touch the car`() {
        find(head = 12f, east = 80.0); val car = vm.active!!.id
        menu("Places"); pass(900); shot("102-places-empty"); ui.onNodeWithContentDescription("Name Hotel").performClick(); pass(200); tap("Save this place"); sees("Hotel"); assertEquals(1, vm.pins.size)
        gps(vm.fix!!.lat - metresNorth(200.0), vm.fix!!.lon); gps(vm.fix!!.lat, vm.fix!!.lon); gps(vm.pins[0].lat - metresNorth(200.0), vm.pins[0].lon); shot("103-places")
        ui.runOnUiThread { vm.open(Place.PLACE, vm.pins[0].id) }; pass(900); shot("104-place"); tap("Point me there"); face(20f); gps(vm.pins[0].lat - metresNorth(200.0), vm.pins[0].lon); face(20f)
        assertEquals(Place.MAIN, vm.here.place); assertEquals("Hotel", vm.aim!!.name); assertEquals("car untouched", car, vm.active!!.id); assertTrue("${vm.guidance!!.distance}", vm.guidance!!.distance!! in 150.0..230.0); sees("20° left"); shot("105-to-place")
        repeat(4) { gps(vm.pins[0].lat, vm.pins[0].lon); pass(900) }; sees("You're probably there"); shot("106-at-place")
        tap("Back to my car"); assertNull(vm.aim); assertEquals(car, vm.active!!.id)
    }

    @Test fun `a shared place is shown before it is used`() {
        allow(); launch(); gps(carLat, carLon); ui.runOnUiThread { vm.receive("geo:25.21000,55.28000?q=25.21000,55.28000(Meet+here)") }; pass(900)
        assertNull(vm.aim); assertEquals(0, vm.pins.size); sees("Somebody shared a place with you"); shot("107-shared"); tap("Point me there"); assertEquals("Meet here", vm.aim!!.name); assertNull("no car was made", vm.active)
        ui.runOnUiThread { vm.receive("geo:nonsense") }; pass(300); assertEquals("There was no place in that link.", vm.notice)
    }

    @Test fun `price, history and the last picture`() {
        find(head = 12f, east = 80.0); val s = vm.active!!
        ui.runOnUiThread { vm.setRate(s, 10.0); vm.configure(vm.settings.copy(currency = "AED")) }; pass(300); assertEquals("about 30 AED", vm.cost(vm.active!!))
        shot("108-price"); ui.runOnUiThread { vm.open(Place.NOTES, s.id) }; pass(600); reveal("What it costs"); shot("109-money")
        ui.runOnUiThread { vm.home(); vm.battery = 7 }; pass(900); sees("7% battery left. Remember this:"); shot("110-low"); tap("Got it"); assertEquals(s.id, vm.lowSeen); ui.runOnUiThread { vm.battery = null }
        fun card(n: String, x: com.leanderdlima.wayback.data.Spot, g: String?, c: String?) = java.io.File("build/shots/$n.png").apply { parentFile!!.mkdirs() }.outputStream().use { com.leanderdlima.wayback.notify.Pictures.card(app, x, g, c).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        card("112-card", s.copy(foundAt = s.created + 8_000_000), "Dubai Mall", "about 30 AED"); card("113-card-bare", s.copy(garage = Garage(level = "P3")), null, null)
        ui.runOnUiThread { vm.found() }; pass(200); assertTrue(vm.notice!!, vm.notice!!.contains("Parking came to about 30 AED"))
    }

    @Test fun `taking the position again can be undone, and the record stays`() {
        find(); val was = vm.active!!
        ui.runOnUiThread { vm.retake(was.id) }; gps(carLat - metresNorth(95.0), carLon); pass(300); assertNotEquals(was.lat!!, vm.active!!.lat!!, 1e-6)
        ui.runOnUiThread { vm.discardCapture() }; pass(300); assertFalse("as it was: already left", vm.leaving); assertEquals(was, store().all().first { it.active }); assertEquals(42, vm.spots.size)
        ui.runOnUiThread { vm.retake(was.id); vm.delete(was.id) }; pass(300); assertNull("nothing left to record", vm.capture)
    }

    @Test fun `walking off does not close the page you are typing in`() {
        allow(); launch(); repeat(3) { gps(carLat, carLon); face(0f, ms = 500) }; tap("Park"); repeat(5) { gps(carLat, carLon); pass(900) }
        ui.runOnUiThread { vm.open(Place.NOTES, vm.active!!.id) }; pass(700); repeat(20) { gps(carLat + metresNorth(90.0), carLon); pass(900) }
        assertNull(vm.capture); assertEquals(Place.NOTES, vm.here.place)
    }

    @Test fun `asking for the car lets go of a place`() {
        find(); ui.runOnUiThread { vm.savePin("Hotel"); vm.aimAt(vm.pins[0]) }; pass(300); assertNotNull(vm.aim)
        send(MainActivity.RETURN, 0); assertNull(vm.aim); assertEquals("WB-042", vm.active!!.serial)
    }

    @Test fun `too far for the early warning, so it comes now, and once`() {
        allow(); shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS); seed()
        val end = System.currentTimeMillis() + 20 * 60_000; val s = store().all().first { it.active }.copy(remindAt = end); Prefs(app).away = s.id to 1500
        val w = com.leanderdlima.wayback.notify.Watch; val alarms = shadowOf(app.getSystemService(android.app.AlarmManager::class.java))
        w.sync(app, s); assertTrue(alarms.nextScheduledAlarm!!.triggerAtMs < System.currentTimeMillis() + 10_000)
        w.fireReminder(app, s); w.sync(app, s); assertEquals(end, alarms.nextScheduledAlarm!!.triggerAtMs)
    }

    @Test fun `more parking time, straight from the notification`() {
        find(); val end = System.currentTimeMillis() + 5 * 60_000; ui.runOnUiThread { vm.remind(vm.active!!.id, end) }; pass(300); sees("Parking ends in", true); sees("Parking ends at", true); shot("120-ends")
        com.leanderdlima.wayback.notify.WatchReceiver().onReceive(app, android.content.Intent(com.leanderdlima.wayback.notify.Watch.EXTEND)); pass(300)
        assertEquals(end + 30 * 60_000, vm.active!!.remindAt)
    }

    @Test fun `turning the phone keeps what was typed`() {
        allow(); launch(); ui.runOnUiThread { vm.open(Place.GARAGE) }; pass(900); ui.onNodeWithContentDescription("Name").performTextInput("Mall"); pass(300)
        scenario.recreate(); pass(1200); assertEquals(Place.GARAGE, vm.here.place); sees("Mall")
    }

    @Test fun `still mode`() {
        find(head = 12f, east = 80.0); shot("40-return")
        ui.runOnUiThread { vm.configure(vm.settings.copy(units = Units.IMPERIAL, movement = Movement.STILL)) }; face(12f); sees("Half right"); reads("407 ft"); shot("43-still")
    }

    @Test @Config(qualifiers = "en-rAE-w892dp-h412dp-land-xxhdpi") fun `landscape`() { find(head = 12f, east = 80.0); shot("50-landscape"); pass(48_000); shot("51-landscape-lost"); ui.runOnUiThread { vm.found() }; pass(900); gps(carLat, carLon); pass(900); shot("52-landscape-empty") }
    @Test @Config(qualifiers = "en-rAE-w340dp-h600dp-xhdpi") fun `small phone`() { find(head = 12f, east = 80.0, acc = 34f); shot("53-small"); ui.runOnUiThread { vm.found() }; pass(900); gps(carLat, carLon); pass(900); shot("54-small-empty") }
    @Test @Config(fontScale = 1.8f) fun `large type`() { find(head = 12f, east = 80.0); shot("55-large-type") }
}
