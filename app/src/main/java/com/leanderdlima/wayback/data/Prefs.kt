package com.leanderdlima.wayback.data

import android.content.Context
import com.leanderdlima.wayback.core.Units
import java.util.Locale

enum class Skin { DARK, DAY, NIGHT }
enum class North { TRUE, MAGNETIC }

/** STILL swaps the turning track and arrow for eight fixed directions and words. */
enum class Movement { SMOOTH, STILL }

data class Settings(
    val skin: Skin = Skin.DARK,
    val units: Units = Units.METRIC,
    val north: North = North.TRUE,
    val movement: Movement = Movement.SMOOTH,
    /** Show a notification for as long as the car is parked. Off until asked for. */
    val parkedNotice: Boolean = false,
)

class Prefs(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private inline fun <reified T : Enum<T>> read(key: String, fallback: T): T =
        p.getString(key, null)?.let { v -> enumValues<T>().firstOrNull { it.name == v } } ?: fallback

    fun load() = Settings(
        skin = read("skin", Skin.DARK),
        units = read("units", usualUnits()),
        north = read("north", North.TRUE),
        movement = read("movement", Movement.SMOOTH),
        parkedNotice = p.getBoolean("parked_notice", false),
    )

    /** Plenty of phones outside America are set to US English, so the time zone has to agree before we use feet. */
    private fun usualUnits(): Units {
        val zone = java.util.TimeZone.getDefault().id
        val american = zone.startsWith("America/") || zone.startsWith("US/") || zone == "Pacific/Honolulu"
        return if (Locale.getDefault().country == "US" && american) Units.IMPERIAL else Units.METRIC
    }

    fun save(s: Settings) = p.edit()
        .putString("skin", s.skin.name).putString("units", s.units.name).putString("north", s.north.name)
        .putString("movement", s.movement.name).putBoolean("parked_notice", s.parkedNotice)
        .apply()

    /** Whether the system permission dialog has been shown, so we know when it will not show again. */
    var askedLocation: Boolean
        get() = p.getBoolean("asked_location", false)
        set(v) = p.edit().putBoolean("asked_location", v).apply()

    var lastVehicle: Long
        get() = p.getLong("last_vehicle", 0)
        set(v) = p.edit().putLong("last_vehicle", v).apply()

    fun erase() = p.edit().clear().apply()
}
