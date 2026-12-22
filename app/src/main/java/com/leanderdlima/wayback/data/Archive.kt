package com.leanderdlima.wayback.data

import org.json.JSONArray
import org.json.JSONObject

/** Export and import as readable JSON. Your records are yours. */
object Archive {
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
                .putOpt("sensorLat", s.sensorLat).putOpt("sensorLon", s.sensorLon)
                .put("level", s.garage.level).put("zone", s.garage.zone).put("row", s.garage.row)
                .put("pillar", s.garage.pillar).put("slot", s.garage.slot)
                .put("entrance", s.garage.entrance).put("notes", s.garage.notes)
        }))
        .put("garages", JSONArray(sites.map {
            JSONObject().put("name", it.name).put("levels", it.levels).put("entrances", it.doors)
                .putOpt("clearanceCm", it.clearanceCm).put("notes", it.notes).putOpt("lat", it.lat).putOpt("lon", it.lon).putOpt("rate", it.rate).putOpt("freeMin", it.freeMin)
        }))
        .put("places", JSONArray(pins.map { JSONObject().put("name", it.name).put("lat", it.lat).put("lon", it.lon).putOpt("accuracy", it.accuracy?.toDouble()).put("created", it.created) }))
        .put("vehicles", JSONArray(vehicles.map { JSONObject().put("name", it.name).put("plate", it.plate).putOpt("heightCm", it.heightCm) }))
        .toString(2)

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
                Site(0, it.optString("name").take(Limits.NAME), it.optString("levels").take(Limits.NOTES), it.optString("entrances").take(Limits.NOTES),
                    it.num("clearanceCm")?.toInt()?.takeIf { h -> h in 100..600 }, it.optString("notes").take(Limits.NOTES),
                    lat.takeIf { lon != null }, lon.takeIf { lat != null }, it.num("rate")?.takeIf { r -> r > 0 && r < 100_000 }, it.num("freeMin")?.toInt()?.takeIf { m -> m in 1..1440 })
            },
            each("vehicles").filter { it.optString("name").isNotBlank() }.map {
                Vehicle(0, it.optString("name").take(Limits.NAME), it.optString("plate").take(Limits.FIELD), it.num("heightCm")?.toInt()?.takeIf { h -> h in 100..600 })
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
        fun text(n: String, max: Int = Limits.FIELD) = optString(n).take(max)
        return Spot(
            created = created,
            lat = lat.takeIf { placed }, lon = lon.takeIf { placed },
            accuracy = num("accuracy")?.toFloat()?.coerceIn(0f, 100_000f), altitude = num("altitude"),
            fixTime = num("fixTime")?.toLong(),
            source = if (placed) runCatching { Source.valueOf(optString("source")) }.getOrDefault(Source.GPS) else Source.NONE,
            mock = optBoolean("mock"), readings = optInt("readings"),
            sensorLat = num("sensorLat"), sensorLon = num("sensorLon"), heading = num("heading")?.toFloat(), foundAt = num("foundAt")?.toLong(), rate = num("rate")?.takeIf { it > 0 && it < 100_000 },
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
