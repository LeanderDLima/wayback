package com.leanderdlima.wayback.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Plain SQLite. It survives restarts, dead batteries and being ignored for a year. */
class Store(context: Context, name: String? = "wayback.db") : SQLiteOpenHelper(context, name, null, 5) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE spot(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                created INTEGER NOT NULL,
                lat REAL, lon REAL, accuracy REAL, altitude REAL, fix_time INTEGER,
                source TEXT NOT NULL, mock INTEGER NOT NULL, heading REAL,
                readings INTEGER NOT NULL, sensor_lat REAL, sensor_lon REAL,
                site INTEGER, vehicle INTEGER, remind_at INTEGER, photo TEXT,
                level TEXT NOT NULL, zone TEXT NOT NULL, bay_row TEXT NOT NULL, pillar TEXT NOT NULL,
                slot TEXT NOT NULL, entrance TEXT NOT NULL, notes TEXT NOT NULL,
                found_at INTEGER, active INTEGER NOT NULL, rate REAL,
                name TEXT, pass TEXT, pass_code TEXT, pass_kind TEXT)"""
        )
        db.execSQL("CREATE TABLE site(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, levels TEXT NOT NULL, doors TEXT NOT NULL, clearance INTEGER, notes TEXT NOT NULL, lat REAL, lon REAL, rate REAL, free INTEGER)")
        db.execSQL(PINS)
        db.execSQL("CREATE TABLE vehicle(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, plate TEXT NOT NULL, height INTEGER, bt TEXT, bt_name TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        fun add(table: String, column: String, type: String = "TEXT") {
            val there = db.rawQuery("SELECT * FROM $table LIMIT 0", null).use { column in it.columnNames }
            if (!there) db.execSQL("ALTER TABLE $table ADD COLUMN $column $type")
        }
        if (old < 2) add("spot", "photo")
        if (old < 3) { add("vehicle", "bt"); add("vehicle", "bt_name") }
        if (old < 4) { add("spot", "rate", "REAL"); add("site", "rate", "REAL"); add("site", "free", "INTEGER"); db.execSQL(PINS) }
        if (old < 5) for (c in listOf("name", "pass", "pass_code", "pass_kind")) add("spot", c)
    }

    fun all(): List<Spot> =
        readableDatabase.rawQuery("SELECT * FROM spot ORDER BY created DESC, id DESC", null).use { c ->
            buildList { while (c.moveToNext()) add(c.spot()) }
        }

    /** Saves a new record as the one active destination. Returns it with its serial number. */
    fun insertActive(s: Spot): Spot = tx { db ->
        db.execSQL("UPDATE spot SET active = 0")
        s.copy(id = db.insertOrThrow("spot", null, s.copy(active = true).values()), active = true)
    }

    fun update(s: Spot) {
        writableDatabase.update("spot", s.values(), "id = ?", arrayOf(s.id.toString()))
    }

    /** Makes [id] the destination, or clears the destination when null. */
    fun activate(id: Long?) = tx { db ->
        db.execSQL("UPDATE spot SET active = 0")
        if (id != null) db.execSQL("UPDATE spot SET active = 1, found_at = NULL WHERE id = ?", arrayOf<Any>(id))
    }

    fun delete(id: Long) {
        writableDatabase.delete("spot", "id = ?", arrayOf(id.toString()))
    }

    /** Clears history but never the car you are still looking for. */
    fun clearHistory() {
        writableDatabase.delete("spot", "active = 0", null)
    }

    fun eraseEverything() = tx { db ->
        for (t in listOf("spot", "site", "vehicle", "pin")) db.delete(t, null, null)
        db.execSQL("DELETE FROM sqlite_sequence")
    }

    /**
     * Adds what is not here yet, all of it or nothing. Returns how many records were new. Garages and cars have other
     * numbers on this phone than in the file, so every record is tied to them again. [photo] turns a picture's name in
     * the file into its name here, and is only asked about records that are new.
     */
    fun merge(c: Archive.Contents, photo: (String) -> String? = { null }): Int = tx { db ->
        val here = sites().associate { it.name to it.id }
        val garages = c.sites.associate { it.id to (here[it.name] ?: save(it.copy(id = 0))) }
        val mine = vehicles().associate { (it.name to it.plate) to it.id }
        val cars = c.vehicles.associate { it.id to (mine[it.name to it.plate] ?: save(it.copy(id = 0))) }
        val places = pins().map { Triple(it.name, it.lat, it.lon) }.toSet()
        c.pins.filter { Triple(it.name, it.lat, it.lon) !in places }.forEach { save(it) }
        val known = all().map { Triple(it.created, it.lat, it.lon) }.toHashSet()
        c.spots.sortedBy { it.created }.count { s ->
            known.add(Triple(s.created, s.lat, s.lon)).also { fresh ->
                if (fresh) db.insertOrThrow("spot", null, s.copy(active = false, site = s.site?.let(garages::get), vehicle = s.vehicle?.let(cars::get), photo = s.photo?.let(photo), pass = s.pass?.let(photo)).let { if (it.pass == null) it.copy(passCode = null, passKind = null) else it }.values())
            }
        }
    }

    /** Just records, with no garages or cars of their own. */
    fun merge(spots: List<Spot>): Int = merge(Archive.Contents(spots, emptyList(), emptyList()))

    // ---- garages and vehicles ----

    fun sites(): List<Site> = readableDatabase.rawQuery("SELECT * FROM site ORDER BY name COLLATE NOCASE", null).use { c ->
        buildList {
            while (c.moveToNext()) add(
                Site(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), if (c.isNull(4)) null else c.getInt(4), c.getString(5),
                    if (c.isNull(6)) null else c.getDouble(6), if (c.isNull(7)) null else c.getDouble(7), if (c.isNull(8)) null else c.getDouble(8), if (c.isNull(9)) null else c.getInt(9))
            )
        }
    }

    fun save(s: Site): Long = put("site", s.id, ContentValues().also {
        it.put("name", s.name); it.put("levels", s.levels); it.put("doors", s.doors); it.put("clearance", s.clearanceCm)
        it.put("notes", s.notes); it.put("lat", s.lat); it.put("lon", s.lon); it.put("rate", s.rate); it.put("free", s.freeMin)
    })

    fun deleteSite(id: Long) { writableDatabase.delete("site", "id = ?", arrayOf(id.toString())) }

    fun pins(): List<Pin> = readableDatabase.rawQuery("SELECT id, name, lat, lon, accuracy, created FROM pin ORDER BY created DESC, id DESC", null).use { c ->
        buildList { while (c.moveToNext()) add(Pin(c.getLong(0), c.getString(1), c.getDouble(2), c.getDouble(3), if (c.isNull(4)) null else c.getFloat(4), c.getLong(5))) }
    }

    fun save(p: Pin): Long = put("pin", p.id, ContentValues().also { it.put("name", p.name); it.put("lat", p.lat); it.put("lon", p.lon); it.put("accuracy", p.accuracy); it.put("created", p.created) })
    fun deletePin(id: Long) { writableDatabase.delete("pin", "id = ?", arrayOf(id.toString())) }

    fun vehicles(): List<Vehicle> = readableDatabase.rawQuery("SELECT * FROM vehicle ORDER BY id", null).use { c ->
        buildList { while (c.moveToNext()) add(Vehicle(c.getLong(0), c.getString(1), c.getString(2), if (c.isNull(3)) null else c.getInt(3), c.getString(4), c.getString(5))) }
    }

    fun save(v: Vehicle): Long = put("vehicle", v.id, ContentValues().also {
        it.put("name", v.name); it.put("plate", v.plate); it.put("height", v.heightCm); it.put("bt", v.bluetooth); it.put("bt_name", v.bluetoothName)
    })

    fun deleteVehicle(id: Long) { writableDatabase.delete("vehicle", "id = ?", arrayOf(id.toString())) }

    private fun put(table: String, id: Long, v: ContentValues): Long =
        if (id == 0L) writableDatabase.insertOrThrow(table, null, v)
        else id.also { writableDatabase.update(table, v, "id = ?", arrayOf(id.toString())) }

    private inline fun <T> tx(block: (SQLiteDatabase) -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        try {
            return block(db).also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    private fun Spot.values() = ContentValues().also {
        it.put("created", created)
        it.put("lat", lat); it.put("lon", lon); it.put("accuracy", accuracy); it.put("altitude", altitude)
        it.put("fix_time", fixTime); it.put("source", source.name); it.put("mock", if (mock) 1 else 0)
        it.put("heading", heading); it.put("readings", readings)
        it.put("sensor_lat", sensorLat); it.put("sensor_lon", sensorLon)
        it.put("site", site); it.put("vehicle", vehicle); it.put("remind_at", remindAt); it.put("photo", photo)
        it.put("level", garage.level); it.put("zone", garage.zone); it.put("bay_row", garage.row)
        it.put("pillar", garage.pillar); it.put("slot", garage.slot); it.put("entrance", garage.entrance)
        it.put("notes", garage.notes)
        it.put("found_at", foundAt); it.put("active", if (active) 1 else 0); it.put("rate", rate)
        it.put("name", name); it.put("pass", pass); it.put("pass_code", passCode); it.put("pass_kind", passKind)
    }

    private fun Cursor.spot(): Spot {
        fun i(n: String) = getColumnIndexOrThrow(n)
        fun dbl(n: String) = i(n).let { if (isNull(it)) null else getDouble(it) }
        fun lng(n: String) = i(n).let { if (isNull(it)) null else getLong(it) }
        fun str(n: String) = getString(i(n)).orEmpty()
        return Spot(
            id = getLong(i("id")), created = getLong(i("created")),
            lat = dbl("lat"), lon = dbl("lon"), accuracy = dbl("accuracy")?.toFloat(), altitude = dbl("altitude"),
            fixTime = lng("fix_time"),
            source = runCatching { Source.valueOf(str("source")) }.getOrDefault(Source.NONE),
            mock = getInt(i("mock")) == 1, heading = dbl("heading")?.toFloat(),
            readings = getInt(i("readings")), sensorLat = dbl("sensor_lat"), sensorLon = dbl("sensor_lon"),
            site = lng("site"), vehicle = lng("vehicle"), remindAt = lng("remind_at"), photo = str("photo").ifEmpty { null },
            garage = Garage(str("level"), str("zone"), str("bay_row"), str("pillar"), str("slot"), str("entrance"), str("notes")),
            foundAt = lng("found_at"), active = getInt(i("active")) == 1, rate = dbl("rate"),
            name = str("name"), pass = str("pass").ifEmpty { null }, passCode = str("pass_code").ifEmpty { null }, passKind = str("pass_kind").ifEmpty { null },
        )
    }

    private companion object {
        const val PINS = "CREATE TABLE IF NOT EXISTS pin(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL, accuracy REAL, created INTEGER NOT NULL)"
    }
}
