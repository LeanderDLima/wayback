package com.leanderdlima.wayback.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Export and import: a zip with readable JSON and your photos in it. Your records are yours. */
object Archive {
    private const val TEXT = "wayback.json"
    private const val PHOTOS = "photos/"
    private const val TEXT_MAX = 64L shl 20
    private const val PHOTO_MAX = 24L shl 20
    private val PHOTO_NAME = Regex("[A-Za-z0-9-]{1,60}\\.jpg")

    fun pack(to: OutputStream, text: String, photos: List<File>) = ZipOutputStream(to).use { zip ->
        zip.putNextEntry(ZipEntry(TEXT)); zip.write(text.toByteArray()); zip.closeEntry()
        for (f in photos) { zip.putNextEntry(ZipEntry(PHOTOS + f.name)); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry() }
    }

    /** The text of an export, with its photos put in [photos]. Exports up to 2.1 were the bare text, and still work. */
    fun unpack(from: InputStream, photos: File): String {
        val file = from.buffered()
        file.mark(4); val zipped = file.read() == 'P'.code && file.read() == 'K'.code; file.reset()
        if (!zipped) return file.upTo(TEXT_MAX).decodeToString()
        var text: String? = null
        ZipInputStream(file).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name.removePrefix(PHOTOS)
                if (e.name == TEXT) text = zip.upTo(TEXT_MAX).decodeToString()
                // Only plain names, so nothing in a file can choose where it lands.
                else if (e.name.startsWith(PHOTOS) && PHOTO_NAME.matches(name)) File(photos, name).writeBytes(zip.upTo(PHOTO_MAX))
            }
        }
        return requireNotNull(text) { "no records inside" }
    }

    private fun InputStream.upTo(max: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val part = ByteArray(16_384)
        while (true) { val n = read(part); if (n < 0) break; out.write(part, 0, n); require(out.size() <= max) { "too big" } }
        return out.toByteArray()
    }

    fun write(spots: List<Spot>, sites: List<Site> = emptyList(), vehicles: List<Vehicle> = emptyList(), pins: List<Pin> = emptyList(), settings: Map<String, String> = emptyMap()): String = JSONObject()
        .put("app", "WAYBACK").put("format", 1)
        .put("settings", JSONObject(settings))
        .put("records", JSONArray(spots.map { s ->
            JSONObject()
                .put("created", s.created).putOpt("lat", s.lat).putOpt("lon", s.lon)
                .putOpt("accuracy", s.accuracy?.toDouble()).putOpt("altitude", s.altitude)
                .putOpt("fixTime", s.fixTime).put("source", s.source.name).put("mock", s.mock)
                .putOpt("heading", s.heading?.toDouble()).putOpt("foundAt", s.foundAt)
                .putOpt("rate", s.rate).putOpt("plusCode", s.code).put("readings", s.readings)
                .putOpt("garage", s.site).putOpt("vehicle", s.vehicle).putOpt("photo", s.photo)
                .putOpt("name", s.name.ifBlank { null }).putOpt("pass", s.pass).putOpt("passCode", s.passCode).putOpt("passKind", s.passKind)
                .putOpt("sensorLat", s.sensorLat).putOpt("sensorLon", s.sensorLon)
                .put("level", s.garage.level).put("zone", s.garage.zone).put("row", s.garage.row)
                .put("pillar", s.garage.pillar).put("slot", s.garage.slot)
                .put("entrance", s.garage.entrance).put("notes", s.garage.notes)
        }))
        .put("garages", JSONArray(sites.map {
            JSONObject().put("id", it.id).put("name", it.name).put("levels", it.levels).put("entrances", it.doors)
                .putOpt("clearanceCm", it.clearanceCm).put("notes", it.notes).putOpt("lat", it.lat).putOpt("lon", it.lon).putOpt("rate", it.rate).putOpt("freeMin", it.freeMin)
        }))
        .put("places", JSONArray(pins.map { JSONObject().put("name", it.name).put("lat", it.lat).put("lon", it.lon).putOpt("accuracy", it.accuracy?.toDouble()).put("created", it.created) }))
        .put("vehicles", JSONArray(vehicles.map { JSONObject().put("id", it.id).put("name", it.name).put("plate", it.plate).putOpt("heightCm", it.heightCm) }))
        .toString(2)

    /** Ids in here are the file's own. They only say which record belongs to which garage and car. */
    data class Contents(val spots: List<Spot>, val sites: List<Site>, val vehicles: List<Vehicle>, val pins: List<Pin> = emptyList(), val settings: Map<String, String> = emptyMap())

    /** Throws [IllegalArgumentException] if this is not a WAYBACK file. */
    fun read(text: String): Contents {
        val root = runCatching { JSONObject(text) }.getOrElse { throw IllegalArgumentException("not json") }
        require(root.optString("app") == "WAYBACK" && root.optInt("format") == 1) { "not a wayback file" }
        fun each(name: String) = root.optJSONArray(name)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
        return Contents(
            each("records").mapNotNull { it.spot() },
            each("garages").filter { it.optString("name").isNotBlank() }.map {
                val lat = it.num("lat")?.takeIf { v -> v in -90.0..90.0 }
                val lon = it.num("lon")?.takeIf { v -> v in -180.0..180.0 }
                Site(it.optLong("id"), it.optString("name").take(Limits.NAME), it.optString("levels").take(Limits.NOTES), it.optString("entrances").take(Limits.NOTES),
                    it.num("clearanceCm")?.toInt()?.takeIf { h -> h in 100..600 }, it.optString("notes").take(Limits.NOTES),
                    lat.takeIf { lon != null }, lon.takeIf { lat != null }, it.num("rate")?.takeIf { r -> r > 0 && r < 100_000 }, it.num("freeMin")?.toInt()?.takeIf { m -> m in 1..1440 })
            },
            each("vehicles").filter { it.optString("name").isNotBlank() }.map {
                Vehicle(it.optLong("id"), it.optString("name").take(Limits.NAME), it.optString("plate").take(Limits.FIELD), it.num("heightCm")?.toInt()?.takeIf { h -> h in 100..600 })
            },
            each("places").mapNotNull {
                val lat = it.num("lat")?.takeIf { v -> v in -90.0..90.0 } ?: return@mapNotNull null
                val lon = it.num("lon")?.takeIf { v -> v in -180.0..180.0 } ?: return@mapNotNull null
                Pin(0, it.optString("name").take(Limits.NAME), lat, lon, it.num("accuracy")?.toFloat()?.coerceIn(0f, 100_000f), it.optLong("created"))
            },
            root.optJSONObject("settings")?.let { o -> o.keys().asSequence().associateWith { k -> o.optString(k) } }.orEmpty(),
        )
    }

    private fun JSONObject.spot(): Spot? {
        val created = optLong("created", 0)
        if (created <= 0) return null
        val lat = num("lat")?.takeIf { it in -90.0..90.0 }
        val lon = num("lon")?.takeIf { it in -180.0..180.0 }
        val placed = lat != null && lon != null
        val gpsLat = num("sensorLat")?.takeIf { it in -90.0..90.0 }
        val gpsLon = num("sensorLon")?.takeIf { it in -180.0..180.0 }
        val moved = placed && gpsLat != null && gpsLon != null
        fun text(n: String, max: Int = Limits.FIELD) = optString(n).take(max)
        val pass = optString("pass").takeIf(PHOTO_NAME::matches)
        val kind = optString("passKind").takeIf { pass != null && PassCode.known(it) }
        val code = optString("passCode").takeIf { kind != null && it.length in 1..PassCode.MAX }
        return Spot(
            created = created,
            lat = lat.takeIf { placed }, lon = lon.takeIf { placed },
            accuracy = num("accuracy")?.toFloat()?.coerceIn(0f, 100_000f), altitude = num("altitude"),
            fixTime = num("fixTime")?.toLong(),
            source = if (placed) runCatching { Source.valueOf(optString("source")) }.getOrDefault(Source.GPS) else Source.NONE,
            mock = optBoolean("mock"), readings = optInt("readings"),
            sensorLat = gpsLat.takeIf { moved }, sensorLon = gpsLon.takeIf { moved }, heading = num("heading")?.toFloat(), foundAt = num("foundAt")?.toLong(), rate = num("rate")?.takeIf { it > 0 && it < 100_000 },
            site = optLong("garage").takeIf { it > 0 }, vehicle = optLong("vehicle").takeIf { it > 0 }, photo = optString("photo").takeIf(PHOTO_NAME::matches),
            name = text("name").replace('\n', ' '), pass = pass, passCode = code, passKind = kind.takeIf { code != null },
            garage = Garage(
                text("level"), text("zone"), text("row"), text("pillar"), text("slot"),
                text("entrance"), text("notes", Limits.NOTES),
            ),
        )
    }

    private fun JSONObject.num(n: String): Double? = optDouble(n).takeIf { it.isFinite() }
}

object Limits {
    const val FIELD = 16
    const val NOTES = 280
    const val NAME = 28
}
