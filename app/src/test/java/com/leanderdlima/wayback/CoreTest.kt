package com.leanderdlima.wayback

import com.leanderdlima.wayback.core.*
import com.leanderdlima.wayback.data.*
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    private fun fix(lat: Double, lon: Double, acc: Float = 5f, at: Long = 100_000) = Fix(lat, lon, acc, at, at)

    // ---- distance and bearing ----

    @Test fun `distance matches a known pair`() {
        // Burj Khalifa to Burj Al Arab, about 10.9 km
        assertEquals(10_917.0, Geo.distance(25.1972, 55.2744, 25.1412, 55.1853), 30.0)
        assertEquals(0.0, Geo.distance(25.0, 55.0, 25.0, 55.0), 1e-9)
        // One degree of latitude
        assertEquals(111_195.0, Geo.distance(0.0, 0.0, 1.0, 0.0), 5.0)
    }

    @Test fun `bearing hits the four corners`() {
        assertEquals(0f, Geo.bearing(25.0, 55.0, 25.01, 55.0), .01f)
        assertEquals(90f, Geo.bearing(25.0, 55.0, 25.0, 55.01), .01f)
        assertEquals(180f, Geo.bearing(25.0, 55.0, 24.99, 55.0), .01f)
        assertEquals(270f, Geo.bearing(25.0, 55.0, 25.0, 54.99), .01f)
        assertEquals("across the date line", 90f, Geo.bearing(0.0, 179.999, 0.0, -179.999), .01f)
    }

    @Test fun `angles wrap`() {
        assertEquals(2f, Geo.delta(359f, 1f), 1e-4f)
        assertEquals(-2f, Geo.delta(1f, 359f), 1e-4f)
        assertEquals(0f, Geo.norm360(360f), 0f)
        assertEquals(0f, Geo.norm360(-1e-9f), 1e-3f)
        assertEquals("000", Geo.degrees(359.7f))
        assertEquals("038", Geo.degrees(38.2f))
        assertEquals("N", Geo.cardinal(338f)); assertEquals("NE", Geo.cardinal(38f)); assertEquals("N", Geo.cardinal(359f))
    }

    // ---- which way is forward ----

    /** Device axes in world terms (east, north, up) for a heading, then a pitch up from flat. */
    private fun pose(heading: Double, pitch: Double): FloatArray {
        val h = Math.toRadians(heading); val p = Math.toRadians(pitch)
        val x = doubleArrayOf(cos(h), -sin(h), 0.0)
        val y = doubleArrayOf(sin(h) * cos(p), cos(h) * cos(p), sin(p))
        val z = doubleArrayOf(x[1] * y[2] - x[2] * y[1], x[2] * y[0] - x[0] * y[2], x[0] * y[1] - x[1] * y[0])
        return FloatArray(9) { i -> (when (i % 3) { 0 -> x; 1 -> y; else -> z })[i / 3].toFloat() }
    }

    @Test fun `heading holds from flat to upright`() {
        for (h in 0 until 360 step 15) for (pitch in -40..90 step 10)
            assertTrue("h=$h pitch=$pitch", Geo.within(h.toFloat(), Attitude.azimuth(pose(h.toDouble(), pitch.toDouble()), 0), .1f))
        assertTrue(Attitude.azimuth(pose(10.0, -80.0), 0).isNaN())
    }

    @Test fun `heading follows the screen when it rotates`() {
        // Flat phone, top edge north. In ROTATION_90 the screen's top is the right-hand edge: east.
        val m = pose(0.0, 0.0)
        assertEquals(90f, Attitude.azimuth(m, Attitude.ROT_90), .1f)
        assertEquals(180f, Attitude.azimuth(m, Attitude.ROT_180), .1f)
        assertEquals(270f, Attitude.azimuth(m, Attitude.ROT_270), .1f)
    }

    // ---- filters ----

    @Test fun `noise is removed, across north`() {
        val f = AngleFilter(); val r = Random(7)
        val out = (0 until 400).map { f.push(Geo.norm360(r.nextFloat() * 4f - 2f), .02f) }.drop(100)
        val swing = out.maxOf { Geo.delta(0f, it) } - out.minOf { Geo.delta(0f, it) }
        assertTrue("±2° of noise leaves $swing", swing < 1.6f)
        assertTrue(out.zipWithNext().all { (a, b) -> abs(Geo.delta(a, b)) < .2f })
    }

    @Test fun `a quarter turn lands quickly and never the long way round`() {
        val f = AngleFilter(); val n = Follower(28f, true)
        repeat(50) { n.step(f.push(350f, .02f), .02f) }
        var shown = 0f
        for (i in 1..60) { // 90° in 0.4 s, then hold
            val raw = Geo.norm360(350f + 90f * minOf(1f, i / 20f))
            shown = n.step(f.push(raw, .02f), .02f)
            assertTrue("went backwards: $shown", Geo.delta(350f, shown) > -1f && Geo.delta(350f, shown) < 93f)
        }
        assertTrue("0.8 s after the turn it reads $shown", Geo.within(80f, shown, 3f))
    }

    @Test fun `needle does not overshoot`() {
        val n = Follower(28f, true); n.step(0f, .016f)
        var prev = 0f
        repeat(120) { val v = n.step(120f, .016f); assertTrue(v <= 120.01f && v >= prev - .01f); prev = v }
        assertEquals(120f, prev, .1f)
    }

    // ---- honesty ----

    private fun guide(f: Fix?, gps: GpsState, c: CompassState = CompassState.OK, arrived: Boolean = false, now: Long = 100_000, err: Float = 5f) =
        Guide.compute(25.0, 55.0, err, f, gps, c, null, arrived, now)

    private val north100 = fix(25.0 - 100 / 111_195.0, 55.0)

    @Test fun `good fix gives a solid needle`() {
        val g = guide(north100, GpsState.LIVE)
        assertEquals(Confidence.SOLID, g.confidence); assertEquals(100.0, g.distance!!, 1.0); assertEquals(Reason.NONE, g.reason)
        assertTrue(Geo.within(0f, g.bearing!!, .1f))
    }

    @Test fun `nothing is invented without a fix`() {
        for (s in listOf(GpsState.NO_PERMISSION, GpsState.OFF, GpsState.SEARCHING)) {
            val g = guide(null, s)
            assertNull(g.distance); assertNull(g.bearing); assertEquals(Confidence.NONE, g.confidence)
        }
        val g = Guide.compute(null, null, 0f, north100, GpsState.LIVE, CompassState.OK, null, false, 0)
        assertNull(g.bearing); assertEquals(Reason.NO_COORDS, g.reason)
    }

    @Test fun `stale fix never looks sure and its margin grows`() {
        val a = guide(north100, GpsState.STALE, now = 130_000); val b = guide(north100, GpsState.STALE, now = 160_000)
        assertEquals(Confidence.GHOST, a.confidence); assertEquals(Reason.STALE, a.reason); assertTrue(b.margin!! > a.margin!!)
    }

    @Test fun `bad compass weakens the needle`() {
        assertEquals(Confidence.ROUGH, guide(north100, GpsState.LIVE, CompassState.INTERFERENCE).confidence)
        assertEquals(Confidence.GHOST, guide(north100, GpsState.LIVE, CompassState.UNCALIBRATED).confidence)
        assertEquals(Confidence.NONE, guide(north100, GpsState.LIVE, CompassState.ABSENT).confidence)
    }

    @Test fun `arrival needs a tight fresh fix`() {
        val close = fix(25.0 - 8 / 111_195.0, 55.0)
        assertTrue(guide(close, GpsState.LIVE).arrived)
        assertFalse("weak", guide(close.copy(accuracy = 60f), GpsState.WEAK).arrived)
        assertFalse("stale", guide(close, GpsState.STALE, now = 130_000).arrived)
        assertFalse("badly saved", guide(close, GpsState.LIVE, err = 80f).arrived)
        val edge = fix(25.0 - 15 / 111_195.0, 55.0)
        assertFalse(guide(edge, GpsState.LIVE).arrived); assertTrue("does not flicker", guide(edge, GpsState.LIVE, arrived = true).arrived)
    }

    @Test fun `turn instructions`() {
        assertEquals("26° RIGHT", Guide.turn(26f)); assertEquals("90° LEFT", Guide.turn(270f))
        assertEquals("DEAD AHEAD", Guide.turn(357f)); assertEquals("BEHIND YOU", Guide.turn(178f))
    }

    // ---- choosing fixes ----

    @Test fun `a coarse fix does not replace a sharp one until it ages`() {
        val sharp = fix(25.0, 55.0, 5f, 10_000)
        assertSame(sharp, FixPolicy.better(sharp, fix(25.001, 55.0, 60f, 11_000)))
        val late = fix(25.001, 55.0, 60f, 16_000)
        assertSame(late, FixPolicy.better(sharp, late))
    }

    // ---- the parking position ----

    private val kx = 111_195.0 * cos(Math.toRadians(25.0))
    private fun off(n: Double, e: Double, acc: Float, at: Long) = fix(25.0 + n / 111_195.0, 55.0 + e / kx, acc, at)
    private fun missBy(e: Estimator.Estimate) = Geo.distance(25.0, 55.0, e.lat, e.lon)

    @Test fun `a wild reading is thrown out, not averaged in`() {
        val e = Estimator()
        listOf(off(1.0, 1.0, 5f, 1), off(-1.0, 0.5, 5f, 2), off(140.0, 90.0, 5f, 3), off(0.5, -1.0, 6f, 4)).forEach(e::add)
        val r = e.estimate()!!
        assertTrue("missed by ${missBy(r)}", missBy(r) < 1.5); assertEquals(3, r.used); assertEquals(4, r.heard)
    }

    @Test fun `bad readings never drag a good one`() {
        val e = Estimator(); e.add(off(0.0, 0.0, 4f, 1)); e.add(off(40.0, 0.0, 60f, 2)); e.add(off(50.0, 0.0, 60f, 3))
        val r = e.estimate()!!; assertTrue(missBy(r) < .01); assertEquals(4f, r.accuracy); assertEquals(1, r.used)
    }

    @Test fun `averaging does not invent accuracy`() {
        val e = Estimator(); repeat(20) { e.add(off(0.0, 0.0, 6f, it.toLong())) }
        assertEquals(6f, e.estimate()!!.accuracy)
    }

    @Test fun `one jumpy reading hardly moves the walker`() {
        val s = Smoother(); repeat(6) { s.push(off(0.0, 0.0, 5f, 1000L * it)) }
        val j = s.push(off(30.0, 0.0, 25f, 6000)); assertTrue(Geo.distance(25.0, 55.0, j.lat, j.lon) < 5)
        var last = j; repeat(20) { last = s.push(off(1.4 * it, 0.0, 5f, 7000L + 1000 * it)) }
        assertTrue("keeps up with a walk", Geo.distance(25.0 + 1.4 * 19 / 111_195, 55.0, last.lat, last.lon) < 3)
    }

    @Test fun `an old reading from another city is forgotten at once`() {
        val s = Smoother(); s.push(fix(37.42, -122.08, 5f, 0)); assertEquals(0.0, s.push(fix(25.0, 55.0, 5f, 1000)).let { Geo.distance(25.0, 55.0, it.lat, it.lon) }, .01)
    }

    // ---- steps ----

    @Test fun `counts steps, ignores a table and a turn of the wrist`() {
        var n = 0; val p = Pedometer { n++ }; val r = Random(3)
        fun feed(sec: Int, wave: (Double) -> Double) = repeat(sec * 50) { i -> p.push(0f, 0f, (9.81 + wave(i / 50.0) + r.nextDouble(-.15, .15)).toFloat(), clock.also { clock += 20_000_000L }) }
        feed(5) { 0.0 }; assertEquals(0, n)
        feed(5) { .6 * sin(it * 2) }; assertEquals(0, n)
        feed(10) { 2.8 * sin(it * 2 * Math.PI * 1.8) }; assertTrue("18 steps counted as $n", n in 16..20)
    }
    private var clock = 1_000_000_000L

    @Test fun `dead reckoning gets less sure, then stops`() {
        val d = DeadReckoner(); assertNull(d.position()); d.anchor(fix(25.0, 55.0)); assertNull(d.position())
        repeat(20) { d.step(0f) }; val a = d.position()!!
        assertEquals(14.4, Geo.distance(25.0, 55.0, a.lat, a.lon), .1); assertTrue(a.accuracy > 8f)
        repeat(160) { d.step(0f) }; assertNull("too much guessing", d.position())
    }

    // ---- Plus Codes, against Google's own data ----

    private fun csv(name: String) = javaClass.getResource("/$name.csv")!!.readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split(',') }

    @Test fun `encodes like Google`() {
        val rows = csv("encoding"); assertTrue(rows.size > 300)
        for (r in rows) if (r[5].isEmpty()) assertThrows(IllegalArgumentException::class.java) { PlusCode.encode(r[0].toDouble(), r[1].toDouble(), r[4].toInt()) }
        else { assertEquals(r.toString(), r[5], PlusCode.encodeUnits(r[2].toLong(), r[3].toLong(), r[4].toInt())) }
        // Floating point may land one grid step off in the last digit of the longest codes. Ours stop at 12.
        val ours = rows.filter { it[4].toInt() <= 12 && it[5].isNotEmpty() }
        val same = ours.count { it[5] == PlusCode.encode(it[0].toDouble(), it[1].toDouble(), it[4].toInt()) }
        assertTrue("$same of ${ours.size}", same >= ours.size * .97)
    }

    @Test fun `decodes like Google`() {
        for (r in csv("decoding")) { val a = PlusCode.decode(r[0]); val m = r.toString()
            assertEquals(m, r[1].toInt(), a.length); assertEquals(m, r[2].toDouble(), a.south, 1e-9); assertEquals(m, r[3].toDouble(), a.west, 1e-9)
            assertEquals(m, r[4].toDouble(), a.north, 1e-9); assertEquals(m, r[5].toDouble(), a.east, 1e-9) }
    }

    @Test fun `judges codes like Google`() {
        for (r in csv("validityTests")) { assertEquals("valid $r", r[1].toBoolean(), PlusCode.isValid(r[0])); assertEquals("short $r", r[2].toBoolean(), PlusCode.isShort(r[0])); assertEquals("full $r", r[3].toBoolean(), PlusCode.isFull(r[0])) }
    }

    @Test fun `shortens and completes like Google`() {
        for (r in csv("shortCodeTests")) { val (la, lo) = r[1].toDouble() to r[2].toDouble()
            if (r[4] != "R") assertEquals(r.toString(), r[3], PlusCode.shorten(r[0], la, lo)); if (r[4] != "S") assertEquals(r.toString(), r[0], PlusCode.recover(r[3], la, lo)) }
    }

    @Test fun `a code never vouches for more than GPS does`() {
        assertEquals(10, PlusCode.trusted(5f)); assertEquals(8, PlusCode.trusted(20f)); assertEquals(11, PlusCode.trusted(2f)); assertEquals(12, PlusCode.trusted(.4f)); assertEquals(6, PlusCode.trusted(900f))
        assertEquals("7HQQ5733+6C", PlusCode.clean(" 7hqq5733+6c Dubai "))
    }

    // ---- the big reading ----

    @Test fun `headline shows the most useful true thing`() {
        val wall = listOf("LEVEL" to "B2", "SLOT" to "142"); val m = Units.METRIC
        assertEquals(Headline("GPS ERROR", "±5", "M"), Headlines.pick(null, 4.6f, emptyList(), m, null))
        assertEquals("100", Headlines.pick(guide(north100, GpsState.LIVE), null, wall, m, null).value)
        assertEquals("B2", Headlines.pick(guide(north100, GpsState.STALE, now = 130_000), null, wall, m, null).value)
        assertEquals("B2", Headlines.pick(guide(null, GpsState.SEARCHING), null, wall, m, null).value)
        assertEquals("142", Headlines.pick(guide(fix(25.0, 55.0), GpsState.LIVE), null, wall, m, null).value)
        assertEquals("--", Headlines.pick(guide(null, GpsState.SEARCHING), null, emptyList(), m, null).value)
    }

    @Test fun `height signs`() {
        assertEquals(210, Clearance.parse("2.1")); assertEquals(210, Clearance.parse("2,10 m")); assertEquals(210, Clearance.parse("210")); assertNull(Clearance.parse("tall")); assertNull(Clearance.parse("21"))
        assertNull(Clearance.check(Vehicle(name = "x"), Site(name = "y", clearanceCm = 200)))
    }

    // ---- the instrument ----

    @Test fun `marks on the edge are really in that direction`() {
        val g = com.leanderdlima.wayback.pixel.PixelGrid(160, 330); val e = com.leanderdlima.wayback.pixel.Instrument.Edge()
        for ((x, y) in listOf(80f to 165f, 80f to 190f, 40f to 60f)) { val f = com.leanderdlima.wayback.pixel.Frame().apply { px = x; py = y }
            for (d in 0 until 360) { com.leanderdlima.wayback.pixel.Instrument.edge(g, f, d.toFloat(), e)
                val seen = Math.toDegrees(kotlin.math.atan2((e.x - x).toDouble(), (y - e.y).toDouble())).toFloat()
                assertTrue("$d seen at $seen", Geo.within(d.toFloat(), seen, 1.2f)); assertTrue(e.x == 0 || e.y == 0 || e.x == g.w - 1 || e.y == g.h - 1) } }
    }

    @Test fun `a frame costs almost nothing`() {
        val g = com.leanderdlima.wayback.pixel.PixelGrid(160, 330); val f = com.leanderdlima.wayback.pixel.Frame().apply { px = 80f; py = 165f; reach = 60f; relative = 20f; paint = .6f; doubt = 20f; hasHeading = true }
        repeat(300) { com.leanderdlima.wayback.pixel.Instrument.draw(g, f) }
        val t = System.nanoTime(); repeat(300) { f.heading = it.toFloat(); f.shownHeading = f.heading; com.leanderdlima.wayback.pixel.Instrument.draw(g, f) }
        val ms = (System.nanoTime() - t) / 3e8; println("FRAME %.3f ms".format(ms)); assertTrue("$ms ms", ms < 4)
    }

    @Test fun `paint left on the arrow matches the number`() {
        val g = com.leanderdlima.wayback.pixel.PixelGrid(160, 330); val f = com.leanderdlima.wayback.pixel.Frame().apply { px = 80f; py = 165f; reach = 60f; relative = 0f; signal = 7; arrival = 0f }
        fun lit(p: Float): Int { f.paint = p; com.leanderdlima.wayback.pixel.Instrument.draw(g, f); return (40 until 250).sumOf { y -> (20 until 140).count { g.cells[y * 160 + it] == 7 } } }
        val all = lit(1f).toFloat(); assertTrue(all > 2500); assertEquals(.58f, lit(.58f) / all, .09f); assertEquals(.22f, lit(.22f) / all, .09f)
    }

    // ---- readouts ----

    @Test fun `distance never claims more than GPS knows`() {
        assertEquals("124 M", Readout.distance(124.3, 6f, Units.METRIC).toString())
        assertEquals("<12 M", Readout.distance(4.0, 11.2f, Units.METRIC).toString())
        assertEquals("~130 M", Readout.distance(127.0, 48f, Units.METRIC).toString())
        assertEquals("1.2 KM", Readout.distance(1240.0, 6f, Units.METRIC).toString())
        assertEquals("407 FT", Readout.distance(124.0, 6f, Units.IMPERIAL).toString())
        assertEquals("1.0 MI", Readout.distance(1609.0, 6f, Units.IMPERIAL).toString())
        assertEquals("T+02:14:33", Readout.clock((2 * 3600 + 14 * 60 + 33) * 1000L))
    }

    // ---- garage memory ----

    @Test fun `offers the nearest garage first and no stale slot`() {
        fun s(id: Long, level: String, lat: Double) = Spot(id, id * 1000, lat, 55.0, garage = Garage(level = level, zone = "C", slot = "142"))
        val o = GarageMemory.offers(listOf(s(3, "L4", 25.2), s(2, "B2", 25.0001), s(1, "B2", 25.0002)), 25.0, 55.0, excludeId = 9)
        assertEquals(listOf("B2", "L4"), o.map { it.garage.level }); assertTrue(o[0].near); assertEquals("", o[0].garage.slot)
    }
}
