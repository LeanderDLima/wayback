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

    @Test fun `a still hand is still, across north`() {
        val f = AngleFilter(); val r = java.util.Random(7)
        val out = (0 until 1500).map { f.push(Geo.norm360((r.nextGaussian() * .06).toFloat()), .008f) }.drop(200)
        val swing = out.maxOf { Geo.delta(0f, it) } - out.minOf { Geo.delta(0f, it) }
        assertTrue("shimmer $swing", swing < .2f)
    }

    /** Runs a hand movement through the filter and the display follower, 125 sensor readings a second. Returns what the eye sees. */
    private fun see(raw: List<Float>): List<Float> {
        val f = AngleFilter(); val n = Follower(50f, true)
        return raw.map { val h = f.push(Geo.norm360(it), .008f); n.step(Geo.norm360(h + if (abs(f.rate) < 4f) 0f else f.rate * .034f), .008f) }
    }

    @Test fun `small movements show at once`() {
        val hand = List(100) { 0f } + (1..25).map { it * 3f / 25 } + List(60) { 3f } // 3 degrees in a fifth of a second
        val late = see(hand).indexOfFirst { Geo.delta(0f, it) > 1.5f } - hand.indexOfFirst { it > 1.5f }
        assertTrue("half way there ${late * 8} ms late", late * 8 <= 24)
    }

    @Test fun `a quarter turn is followed without lag or overshoot, never the long way round`() {
        val hand = List(60) { 350f } + (1..50).map { 350f + 90f * it / 50 } + List(80) { 440f }
        val seen = see(hand); val turned = seen.map { Geo.delta(350f, it) }
        assertTrue("went backwards", turned.all { it > -1f }); assertTrue("overshot to ${turned.max()}", turned.max() < 94f)
        val mid = (80 until 108).maxOf { abs(Geo.delta(seen[it], Geo.norm360(hand[it]))) }; assertTrue("behind by $mid during the turn", mid < 5f)
        assertEquals(90f, turned.last(), .3f)
    }

    // ---- two senses of direction ----

    private fun fuse(f: HeadingFusion, seconds: Double, t0: Double, real: (Double) -> Float, north: (Double) -> Float, calm: Boolean = true): List<Float> =
        (0 until (seconds * 50).toInt()).map { i -> val t = t0 + i / 50.0; f.turn(Geo.norm360(real(t) + 70f)); f.north(Geo.norm360(north(t)), calm, (t * 1e9).toLong() + 1); f.heading }

    @Test fun `finds north in well under a second`() { val h = fuse(HeadingFusion(), .5, 0.0, { 120f }, { 120f }); assertEquals(120f, h.last(), .5f) }

    @Test fun `a steel pillar cannot swing the arrow`() {
        val f = HeadingFusion(); fuse(f, 6.0, 0.0, { 40f }, { 40f })
        val by = fuse(f, 3.5, 6.0, { 40f + (it.toFloat() - 6f) * 20f }, { 40f + (it.toFloat() - 6f) * 20f + 55f }) // walking past it while turning
        by.forEachIndexed { i, h -> assertTrue("off by ${Geo.delta(40f + i / 50f * 20f, h)}", Geo.within(40f + i / 50f * 20f, h, 1.5f)) }
        val known = HeadingFusion(); fuse(known, 6.0, 0.0, { 40f }, { 40f }); assertTrue(fuse(known, 30.0, 6.0, { 40f }, { 95f }, calm = false).all { Geo.within(40f, it, .5f) }); assertTrue(known.alone > 29f)
    }

    @Test fun `but a correction that lasts is believed`() {
        val f = HeadingFusion(); fuse(f, 6.0, 0.0, { 40f }, { 90f }) // started next to steel
        assertTrue(Geo.within(40f, fuse(f, 9.0, 6.0, { 40f }, { 40f }).last(), 3f))
    }

    @Test fun `every shape is whole, and the arrow's tip is dead centre`() {
        for (s in listOf(com.leanderdlima.wayback.dial.Shape.arrow, com.leanderdlima.wayback.dial.Shape.drop, com.leanderdlima.wayback.dial.Shape.tile)) {
            assertTrue(s.all { it > .25f && it < 1.2f })
            val n = s.size; for (i in 1 until n / 2) assertEquals("left is right at $i", s[i], s[n - i], .002f)
            assertTrue("no jumps", (0 until n).all { abs(s[it] - s[(it + 1) % n]) < .09f })
        }
        assertEquals(0, com.leanderdlima.wayback.dial.Shape.arrow.indices.maxBy { if (com.leanderdlima.wayback.dial.Shape.cosines[it] > .7f) com.leanderdlima.wayback.dial.Shape.arrow[it] else 0f })
    }

    @Test fun `the tips get enough points to be round`() {
        val t = com.leanderdlima.wayback.dial.Shape.turns
        assertTrue("clockwise, never twice the same", (1 until t.size).all { t[it] > t[it - 1] }); assertEquals(180.0, t[t.size / 2], 1e-9)
        val wing = Math.toDegrees(kotlin.math.atan2(.80, -.74)); assertTrue("the ridge ends in a point of its own", t.any { abs(it - wing) < 1e-9 })
        assertTrue(t.count { it < 4 || it > 356 } >= 9); assertTrue(t.count { abs(it - wing) < 5 } >= 9)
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
        assertEquals(Confidence.SOLID, guide(north100, GpsState.LIVE, CompassState.HOLDING).confidence)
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

    @Test fun `a car is left once you are clearly out of its circle`() {
        assertFalse(Guide.left(18.0, 5f)); assertTrue(Guide.left(20.0, 5f))
        assertFalse("a rough position proves nothing yet", Guide.left(40.0, 30f)); assertTrue(Guide.left(50.0, 30f))
        // Whatever still counts as arrived has not been left.
        for (m in 4..20) { val at = fix(25.0 - m / 111_195.0, 55.0); val g = guide(at, GpsState.LIVE, arrived = true); if (g.arrived) assertFalse("$m m", Guide.left(g.distance!!, g.margin!!)) }
    }

    @Test fun `turn instructions`() {
        assertEquals("26° right", Guide.turn(26f)); assertEquals("90° left", Guide.turn(270f))
        assertEquals("Straight ahead", Guide.turn(357f)); assertEquals("Behind you", Guide.turn(178f))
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

    @Test fun `tilt runs from flat to face down`() {
        assertEquals(0f, Attitude.tilt(0f, 0f, 1f), .01f); assertEquals(90f, Attitude.tilt(0f, 1f, 0f), .01f); assertEquals(30f, Attitude.tilt(.5f, 0f, .8660254f), .01f); assertEquals(180f, Attitude.tilt(0f, 0f, -1f), .01f)
    }

    @Test fun `wander is measured standing still and forgotten when you walk`() {
        val w = Wander()
        for (i in 0..7) w.push(Fix(25.0 + (if (i % 2 == 0) 1 else -1) * 3 / 111_195.0, 55.0, 5f, 0, i * 1000L))
        assertEquals(3.0, w.metres!!, .1); w.moved(); assertNull(w.metres)
    }

    @Test fun `height from pressure fades with the weather`() {
        val up = Climb.between(1013f, 1012.28f, 60_000)!!
        assertEquals(6.0, up.metres, .2); assertTrue(up.telling)
        assertFalse("one step is not a floor", Climb.between(1013f, 1012.9f, 60_000)!!.telling)
        assertNull("an hour later the weather could have done it", Climb.between(1013f, 1012.28f, 3_600_000))
    }

    @Test fun `sensor rate is counted`() { val p = Pulse(); for (i in 0..250) p.beat(1_000_000L + i * 8_000_000L); assertTrue("${p.hz}", p.hz in 123..126) }
}

class SunTest {
    @org.junit.Test fun `the sun is where it should be`() {
        // Dubai, 21 June 2026. Solar noon is about 08:21 UTC, and there it passes almost overhead at 88 degrees.
        val noon = com.leanderdlima.wayback.core.Sun.at(25.2, 55.27, 1_782_030_060_000)
        org.junit.Assert.assertEquals(88.2f, noon.height, .6f)
        // On the equator at an equinox it comes up in the east and goes down in the west.
        val rise = com.leanderdlima.wayback.core.Sun.at(0.0, 0.0, 1_774_000_000_000 / 86_400_000 * 86_400_000 + 6 * 3_600_000 + 15 * 60_000)
        // Dubai, 22 December 2026: sunset is 17:34 local, 13:34 UTC.
        val set = com.leanderdlima.wayback.core.Sun.next(25.2, 55.27, 1_797_930_000_000)!!
        org.junit.Assert.assertFalse(set.rises); org.junit.Assert.assertEquals(13 * 60 + 34f, (set.at / 60_000 % 1440).toFloat(), 3f)
        org.junit.Assert.assertEquals(90f, rise.bearing, 1.5f); org.junit.Assert.assertEquals(0f, rise.height, 3f)
    }
}

class MoonTest {
    private fun at(iso: String) = java.time.Instant.parse(iso).toEpochMilli()

    @Test fun `eclipses put the moon where it has to be`() {
        // Total eclipse of the moon, 7 September 2025: full, and exactly opposite the sun.
        val t = at("2025-09-07T18:12:00Z"); val full = Moon.at(25.2, 55.27, t); val sun = Sun.at(25.2, 55.27, t)
        assertTrue("${full.lit}", full.lit > .995f); assertEquals(0f, Geo.delta(full.bearing, sun.bearing + 180), 2f); assertEquals(-sun.height, full.height, 2f)
        // Total eclipse of the sun, 8 April 2024, seen from Mexico: the two are in the same place.
        val s = at("2024-04-08T18:18:00Z"); val dark = Moon.at(25.3, -104.1, s); val behind = Sun.at(25.3, -104.1, s)
        assertTrue("${dark.lit}", dark.lit < .005f); assertEquals(behind.height, dark.height, 1f); assertEquals(0f, Geo.delta(dark.bearing, behind.bearing), 2f)
    }

    @Test fun `half moons are lit on the right side`() {
        // An evening half moon looks after the sun that has just set in the west, so facing south it is lit on the right.
        val young = Moon.at(25.2, 55.27, at("2025-01-06T15:00:00Z")); assertEquals(.5f, young.lit, .06f); assertTrue("${young.limb}", young.limb in 90f..180f)
        val old = Moon.at(25.2, 55.27, at("2025-01-21T22:00:00Z")); assertEquals(.5f, old.lit, .06f); assertTrue("${old.limb}", old.limb in 180f..270f)
    }

    @Test fun `the moon waits for the last of the sun`() {
        assertEquals(1f, Sky.sun(-.8f), .001f); assertTrue(Sky.sun(-3f) in .2f..(.8f)); assertEquals(0f, Sky.sun(-6f), 0f)
        val up = Moon.Position(90f, 30f, 1f, 0f)
        assertFalse(Sky.moonlit(Sun.Position(270f, -3f), up)); assertTrue(Sky.moonlit(Sun.Position(270f, -7f), up)); assertFalse(Sky.moonlit(Sun.Position(270f, -7f), up.copy(height = -2f)))
    }

    @Test fun `an unsure hand is a slow one`() {
        assertEquals(1000L, com.leanderdlima.wayback.ui.Touch.pace(1000f, 0f)); assertTrue(com.leanderdlima.wayback.ui.Touch.pace(1000f, .38f) in 1080L..1400L)
    }
}

class PlaceTest {
    @org.junit.Test fun `every kind of car park code can be drawn again and still says the same`() {
        for ((kind, text) in listOf("QR_CODE" to "PARK*0042*2026", "DATA_MATRIX" to "PARK0042", "AZTEC" to "PARK0042", "PDF_417" to "PARK0042-2026", "CODE_128" to "T-004217", "CODE_39" to "T004217", "ITF" to "0042172026", "EAN_13" to "4006381333931")) {
            val m = com.leanderdlima.wayback.data.PassCode.draw(text, kind)!!
            val u = 8; val edge = 80; val tall = if (m.height == 1) 30 else 1; val w = m.width * u + 2 * edge; val h = m.height * u * tall + 2 * edge
            val px = IntArray(w * h) { val x = it % w - edge; val y = it / w - edge; if (x >= 0 && y >= 0 && x < m.width * u && y < m.height * u * tall && m[x / u, y / (u * tall)]) 0xFF000000.toInt() else -1 }
            val hints = mapOf(com.google.zxing.DecodeHintType.POSSIBLE_FORMATS to listOf(com.google.zxing.BarcodeFormat.valueOf(kind)), com.google.zxing.DecodeHintType.TRY_HARDER to true)
            val back = com.google.zxing.MultiFormatReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(com.google.zxing.RGBLuminanceSource(w, h, px))), hints)
            org.junit.Assert.assertEquals(kind, text, back.text)
        }
        org.junit.Assert.assertNull(com.leanderdlima.wayback.data.PassCode.draw("not a number", "EAN_13")); org.junit.Assert.assertNull(com.leanderdlima.wayback.data.PassCode.draw("x", "NONSENSE"))
    }

    @org.junit.Test fun `a QR code comes back as the same place`() {
        val pin = com.leanderdlima.wayback.data.Pin(name = "Mum's tent", lat = 25.197197, lon = 55.274376)
        // Read back with a real decoder, the way another phone would.
        val m = com.google.zxing.qrcode.QRCodeWriter().encode(pin.geo(), com.google.zxing.BarcodeFormat.QR_CODE, 300, 300)
        val px = IntArray(300 * 300) { if (m[it % 300, it / 300]) 0xFF000000.toInt() else -1 }
        val text = com.google.zxing.qrcode.QRCodeReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(com.google.zxing.RGBLuminanceSource(300, 300, px)))).text
        val back = com.leanderdlima.wayback.data.Pin.from(text)!!
        org.junit.Assert.assertEquals("Mum's tent", back.name); org.junit.Assert.assertEquals(pin.lat, back.lat, 1e-6); org.junit.Assert.assertEquals(pin.lon, back.lon, 1e-6)
    }

    @org.junit.Test fun `links from other apps`() {
        val from = com.leanderdlima.wayback.data.Pin.Companion::from
        from("geo:0,0?q=25.2,55.3(Gate%204)")!!.let { org.junit.Assert.assertEquals(25.2, it.lat, 1e-9); org.junit.Assert.assertEquals("Gate 4", it.name) }
        org.junit.Assert.assertEquals(-33.8, from("geo:-33.8,151.2;u=35")!!.lat, 1e-9)
        for (bad in listOf("geo:0,0?q=pizza", "geo:95,10", "https://x.y", "geo:")) org.junit.Assert.assertNull(bad, from(bad))
    }

    @org.junit.Test fun `every started hour counts`() {
        val c = com.leanderdlima.wayback.data.Cost; val h = 3_600_000L
        org.junit.Assert.assertEquals(10.0, c.now(5 * 60_000, 10.0, null)!!, 0.0); org.junit.Assert.assertEquals(30.0, c.now(2 * h + 1, 10.0, null)!!, 0.0)
        org.junit.Assert.assertEquals(0.0, c.now(h, 10.0, 120)!!, 0.0); org.junit.Assert.assertEquals(10.0, c.now(2 * h + 60_000, 10.0, 120)!!, 0.0); org.junit.Assert.assertNull(c.now(h, null, null))
        org.junit.Assert.assertEquals("7.50 AED", c.text(7.5, "AED")); org.junit.Assert.assertEquals(7.5, c.parse("7,5")!!, 0.0)
    }

    @Test fun `air trend knows weather from hills`() {
        val h = 3_600_000L; val t = 100 * h
        fun two(d: Float, up: Float? = 0f) = listOf(Air.Sample(t - 3 * h, 1012f, 10f), Air.Sample(t, 1012f + d, up?.plus(10f)))
        assertEquals(Air.Way.FALLING, Air.trend(two(-3f), t)!!.way); assertEquals(Air.Way.RISING, Air.trend(two(3f), t)!!.way); assertEquals(Air.Way.STEADY, Air.trend(two(-1.5f), t)!!.way)
        assertNull("a hill", Air.trend(two(-12f, 100f), t)); assertNull("height unknown", Air.trend(two(-3f, null), t)); assertNull("old news", Air.trend(two(-3f), t + h))
        assertEquals("one every ten minutes", 2, Air.add(two(0f), Air.Sample(t + 60_000, 1000f)).size); assertEquals("a day at most", 1, Air.add(two(0f), Air.Sample(t + 30 * h, 1000f)).size)
        assertEquals(two(1f, null), Air.read(Air.write(two(1f, null)))); assertTrue(Air.read("").isEmpty())
    }
}
