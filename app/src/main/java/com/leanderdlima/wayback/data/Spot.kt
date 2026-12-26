package com.leanderdlima.wayback.data

import com.leanderdlima.wayback.core.CapturePolicy
import com.leanderdlima.wayback.core.Geo
import com.leanderdlima.wayback.core.PlusCode

/** What the driver typed. Every field is optional. */
data class Garage(
    val level: String = "",
    val zone: String = "",
    val row: String = "",
    val pillar: String = "",
    val slot: String = "",
    val entrance: String = "",
    val notes: String = "",
) {
    val isEmpty get() = this == EMPTY

    /** Label and value for everything filled in, notes excluded. */
    fun entries(): List<Pair<String, String>> = listOf(
        "LEVEL" to level, "ZONE" to zone, "ROW" to row,
        "PILLAR" to pillar, "SLOT" to slot, "ENTRANCE" to entrance,
    ).filter { it.second.isNotBlank() }

    /** What to look for on the wall, shortest first: "B2 C 14". */
    fun wall(): String = entries().filter { it.first != "ENTRANCE" }.joinToString(" ") { it.second }

    fun short(): String = entries().filter { it.first != "ENTRANCE" }.joinToString(" · ") { it.second }

    companion object { val EMPTY = Garage() }
}

enum class Source { NONE, GPS, LAST_KNOWN, CODE }

/** One parking record. */
data class Spot(
    val id: Long = 0,
    val created: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val accuracy: Float? = null,
    val altitude: Double? = null,
    val fixTime: Long? = null,
    val source: Source = Source.NONE,
    val mock: Boolean = false,
    /** How many readings the position was made from. */
    val readings: Int = 0,
    /** What GPS said, kept for good when the point was moved by hand. */
    val sensorLat: Double? = null,
    val sensorLon: Double? = null,
    val site: Long? = null,
    val vehicle: Long? = null,
    val remindAt: Long? = null,
    /** File name of the picture of the pillar. */
    val photo: String? = null,
    /** Degrees from true north at the moment of saving. */
    val heading: Float? = null,
    val garage: Garage = Garage.EMPTY,
    val foundAt: Long? = null,
    val active: Boolean = false,
    /** Price of an hour, when it belongs to no saved garage. */
    val rate: Double? = null,
    /** What you call this ticket. Empty means it goes by its number. */
    val name: String = "",
    /** File name of the picture of the car park's own ticket, and the code that was on it. */
    val pass: String? = null,
    val passCode: String? = null,
    val passKind: String? = null,
) {
    /** The number it was printed with. It never changes. */
    val number get() = "WB-" + id.toString().padStart(3, '0')
    /** What the ticket says: your name for it, or its number. */
    val serial get() = name.trim().ifEmpty { number }
    val pictures get() = listOfNotNull(photo, pass)
    val hasPosition get() = lat != null && lon != null

    val code get() = if (lat != null && lon != null) PlusCode.encode(lat, lon) else null
    val refined get() = sensorLat != null

    /** How old the position already was when it was saved. */
    val fixAgeMs get() = if (source == Source.LAST_KNOWN && fixTime != null) (created - fixTime).coerceAtLeast(0) else 0L

    /** Possible error of the stored point in metres. */
    val error get() = CapturePolicy.storedError(accuracy ?: 0f, fixAgeMs)
}

/** A garage you use often. Everything in it was typed by you. */
data class Site(
    val id: Long = 0,
    val name: String,
    /** Level names as painted there, in lift order. */
    val levels: String = "",
    val doors: String = "",
    val clearanceCm: Int? = null,
    val notes: String = "",
    val lat: Double? = null,
    val lon: Double? = null,
    /** What an hour costs, and how many minutes are free. */
    val rate: Double? = null,
    val freeMin: Int? = null,
) {
    fun levelList() = split(levels)
    fun doorList() = split(doors)
    private fun split(s: String) = s.split(',', '/', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        const val NEAR_M = 400.0
        fun near(sites: List<Site>, lat: Double?, lon: Double?): Site? {
            if (lat == null || lon == null) return null
            return sites.filter { it.lat != null && it.lon != null }
                .map { it to Geo.distance(lat, lon, it.lat!!, it.lon!!) }
                .filter { it.second <= NEAR_M }.minByOrNull { it.second }?.first
        }
    }
}

data class Vehicle(
    val id: Long = 0, val name: String, val plate: String = "", val heightCm: Int? = null,
    /** The car's own Bluetooth, when linked. Never exported. */
    val bluetooth: String? = null, val bluetoothName: String? = null,
)

object Clearance {
    /** Null when either height is unknown. Never a guess. */
    fun check(v: Vehicle?, s: Site?): Int? = if (v?.heightCm == null || s?.clearanceCm == null) null else s.clearanceCm - v.heightCm
    fun metres(cm: Int) = String.format(java.util.Locale.US, "%.2f M", cm / 100.0)

    /** "2.1", "2,10", "210" and "2.10 m" all mean the same sign. */
    fun parse(text: String): Int? {
        val n = text.lowercase().replace(',', '.').removeSuffix("m").trim().toDoubleOrNull() ?: return null
        val cm = if (n < 10) Math.round(n * 100) else Math.round(n)
        return cm.toInt().takeIf { it in 100..600 }
    }
}

/** Where you parked before, at this garage or within a short walk of it. */
fun List<Spot>.before(s: Spot): List<Spot> = filter {
    it.id != s.id && it.created < s.created && it.source != Source.CODE &&
        (s.site != null && it.site == s.site || it.hasPosition && s.hasPosition && Geo.distance(it.lat!!, it.lon!!, s.lat!!, s.lon!!) < 250)
}

/** Offers earlier garage entries back, so the usual mall takes one tap. */
object GarageMemory {
    const val NEAR_M = 400.0

    data class Offer(val garage: Garage, val from: Spot, val near: Boolean)

    /**
     * Level, zone and entrance repeat between visits. Row, pillar and slot almost never do, and
     * a wrong slot is worse than a blank one, so those are not offered.
     */
    fun offers(history: List<Spot>, lat: Double?, lon: Double?, excludeId: Long, max: Int = 3): List<Offer> =
        history.asSequence()
            .filter { it.id != excludeId }
            .map { s ->
                val near = lat != null && lon != null && s.lat != null && s.lon != null &&
                    Geo.distance(lat, lon, s.lat, s.lon) <= NEAR_M
                Offer(Garage(level = s.garage.level, zone = s.garage.zone, entrance = s.garage.entrance), s, near)
            }
            .filter { !it.garage.isEmpty }
            .sortedWith(compareByDescending<Offer> { it.near }.thenByDescending { it.from.created })
            .distinctBy { it.garage }
            .take(max)
            .toList()
}
