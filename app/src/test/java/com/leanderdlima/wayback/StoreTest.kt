package com.leanderdlima.wayback

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.leanderdlima.wayback.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class StoreTest {
    private fun open() = Store(ApplicationProvider.getApplicationContext())
    private val full = Spot(
        created = 1_700_000_000_000, lat = 25.11812, lon = 55.20061, accuracy = 4.5f, altitude = 3.0, fixTime = 1_700_000_000_500,
        source = Source.GPS, readings = 5, sensorLat = 25.1181, sensorLon = 55.2006, site = 1, vehicle = 2, remindAt = 99, heading = 38f, garage = Garage("B2", "C", "14", "C-08", "142", "WEST", "Near the \"blue\" lift; it's broken"),
    )

    @Test fun `records survive closing the app`() {
        val id = open().let { s -> s.insertActive(full).id.also { s.close() } }
        val back = open().all().single()
        assertEquals(full.copy(id = id, active = true), back)
        assertEquals("WB-001", back.serial)
    }

    @Test fun `an older database keeps its records`() {
        val c = ApplicationProvider.getApplicationContext<android.app.Application>()
        open().use { s -> s.insertActive(full); s.writableDatabase.execSQL("CREATE TABLE old AS SELECT * FROM spot") }
        // Put the file back to what 0.1.0 wrote: no photo column, version 1.
        c.openOrCreateDatabase("wayback.db", 0, null).use { db ->
            val cols = db.rawQuery("SELECT * FROM spot LIMIT 0", null).use { q -> q.columnNames.filter { it != "photo" }.joinToString() }
            db.execSQL("DROP TABLE old"); db.execSQL("CREATE TABLE t(id INTEGER PRIMARY KEY AUTOINCREMENT, " + cols.removePrefix("id, ") + ")"); db.execSQL("INSERT INTO t($cols) SELECT $cols FROM spot"); db.execSQL("DROP TABLE spot"); db.execSQL("ALTER TABLE t RENAME TO spot"); db.version = 1
        }
        open().use { s -> val k = s.all().single(); assertEquals(full.lat!!, k.lat!!, 1e-12); assertNull(k.photo); s.update(k.copy(photo = "1.jpg")); assertEquals("1.jpg", s.all().single().photo) }
    }

    @Test fun `one destination at a time`() {
        val s = open()
        val a = s.insertActive(full); val b = s.insertActive(full.copy(created = full.created + 1))
        assertEquals(listOf(b.id), s.all().filter { it.active }.map { it.id })
        s.activate(a.id); assertEquals(listOf(a.id), s.all().filter { it.active }.map { it.id })
        s.clearHistory(); assertEquals("clearing keeps the active car", listOf(a.id), s.all().map { it.id })
        s.eraseEverything(); assertTrue(s.all().isEmpty()); assertEquals("WB-001", s.insertActive(full).serial)
    }

    @Test fun `export comes back the same and only once`() {
        val s = open(); s.insertActive(full); s.insertActive(Spot(created = 5, garage = Garage(level = "G")))
        val text = Archive.write(s.all()); val before = s.all().map { it.copy(id = 0, active = false, site = null, vehicle = null, remindAt = null) }
        assertEquals(0, s.merge(Archive.read(text)))
        s.eraseEverything(); assertEquals(2, s.merge(Archive.read(text)))
        assertEquals(before, s.all().map { it.copy(id = 0) })
    }

    @Test fun `a ticket keeps its name and the car park's code`() {
        val s = open(); val a = s.insertActive(full.copy(name = "Airport", pass = "1-2.jpg", passCode = "PARK*0042", passKind = "QR_CODE"))
        assertEquals("Airport", a.serial); assertEquals("WB-001", a.number); assertEquals("WB-001", a.copy(name = "  ").serial); assertEquals(a, s.all().single())
        val c = Archive.read(Archive.write(s.all())); s.eraseEverything(); s.merge(c) { it }
        s.all().single().let { assertEquals("Airport", it.name); assertEquals("PARK*0042", it.passCode); assertEquals("1-2.jpg", it.pass) }
        s.eraseEverything(); s.merge(c) { null }; s.all().single().let { assertNull(it.pass); assertNull("no picture, no code", it.passCode) }
        assertNull("a kind nobody knows", Archive.read(Archive.write(listOf(full.copy(pass = "1-2.jpg", passCode = "x", passKind = "NONSENSE")))).spots.single().passCode)
    }

    @Test fun `garages and cars come along`() {
        val s = open(); s.save(Site(name = "Mall", levels = "P2, P1, G", clearanceCm = 210, lat = 25.1, lon = 55.2)); s.save(Vehicle(name = "Van", plate = "A 1", heightCm = 205))
        val c = Archive.read(Archive.write(emptyList(), s.sites(), s.vehicles()))
        assertEquals(s.sites(), c.sites); assertEquals(s.vehicles(), c.vehicles); assertEquals(listOf("P2", "P1", "G"), c.sites[0].levelList())
        assertEquals(5, Clearance.check(s.vehicles()[0], s.sites()[0]))
    }

    @Test fun `records find their own garage and car again on another phone`() {
        val s = open(); val mall = s.save(Site(name = "Mall")); val van = s.save(Vehicle(name = "Van")); s.insertActive(full.copy(site = mall, vehicle = van))
        val c = Archive.read(Archive.write(s.all(), s.sites(), s.vehicles()))
        s.eraseEverything(); s.save(Site(name = "Airport")); s.save(Site(name = "Beach")); s.save(Vehicle(name = "Bike")) // the numbers now differ
        assertEquals(1, s.merge(c)); val r = s.all().single()
        assertEquals("Mall", s.sites().single { it.id == r.site }.name); assertEquals("Van", s.vehicles().single { it.id == r.vehicle }.name)
        assertEquals("a second time adds nothing", 0, s.merge(c)); assertEquals(3, s.sites().size); assertEquals(2, s.vehicles().size)
    }

    @Test fun `junk files are refused`() {
        for (junk in listOf("", "hello", "{}", "[]", "{\"app\":\"OTHER\",\"format\":1}"))
            assertThrows(junk, IllegalArgumentException::class.java) { Archive.read(junk) }
        val odd = Archive.read("""{"app":"WAYBACK","format":1,"records":[{"created":9,"lat":999,"lon":55},{"lat":1},7]}""").spots.single()
        assertFalse(odd.hasPosition)
        val half = Archive.read("""{"app":"WAYBACK","format":1,"records":[{"created":9,"lat":25,"lon":55,"sensorLat":25}]}""").spots.single()
        assertTrue(half.hasPosition); assertNull("half a position is none", half.sensorLat)
    }
}
