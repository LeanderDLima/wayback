package com.leanderdlima.wayback.data

import android.content.Context
import com.leanderdlima.wayback.core.Units
import java.util.Locale

enum class North { TRUE, MAGNETIC }

/** The one colour besides black and white. It always means the car. */
enum class Accent(val argb: Long) {
    RED(0xFFFF2D2A), ORANGE(0xFFFF7A1A), YELLOW(0xFFFFD21F), GREEN(0xFF2FE072), CYAN(0xFF35D0FF),
    BLUE(0xFF3F7DFF), VIOLET(0xFFA35CFF), PINK(0xFFFF3E8A), WHITE(0xFFFFFFFF)
}

/** STILL swaps the turning dial and arrow for eight fixed directions and words. */
enum class Movement { SMOOTH, STILL, CALM }

/** How hard the phone taps back. */
enum class Feel { OFF, LIGHT, FULL }
/** How the dial answers your hand: at once and a little lively, or slower and calmer. */
enum class Response(val cutoff: Float, val beta: Float) { QUICK(4.2f, .5f), BALANCED(2.6f, .35f), STEADY(1.2f, .2f) }
enum class TorchButton { DARK, ALWAYS, NEVER }

/** What the arrow is made of. */
enum class Finish { CERAMIC, METAL, COLOUR }
enum class Shine(val amount: Float) { OFF(0f), SOFT(.55f), FULL(1f) }
/** How much is written on the instrument. */
enum class Detail { MINIMAL, STANDARD, FULL }

data class Settings(
    val accent: Accent = Accent.RED,
    val units: Units = Units.METRIC,
    val north: North = North.TRUE,
    val movement: Movement = Movement.SMOOTH,
    /** Ticks that quicken as you turn towards the car, for walking without looking. */
    val touchGuide: Boolean = false,
    /** Show a notification for as long as the car is parked. Off until asked for. */
    val parkedNotice: Boolean = false,
    val finish: Finish = Finish.CERAMIC,
    val shine: Shine = Shine.FULL,
    val detail: Detail = Detail.STANDARD,
    /** A tick as the dial passes north, east, south and west. */
    val clicks: Boolean = true,
    /** How close counts as arrived, metres. GPS error still widens it. */
    val arriveM: Int = 12,
    /** How long the screen stays on after you last moved, minutes. */
    val awakeMin: Int = 1,
    val feel: Feel = Feel.FULL,
    val response: Response = Response.BALANCED,
    val torch: TorchButton = TorchButton.DARK,
    /** Keep showing the distance in a notification after leaving the app on the way back. */
    val guideAway: Boolean = false,
)

class Prefs(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private inline fun <reified T : Enum<T>> read(key: String, fallback: T): T =
        p.getString(key, null)?.let { v -> enumValues<T>().firstOrNull { it.name == v } } ?: fallback

    fun load() = Settings(
        accent = read("accent", Accent.RED),
        units = read("units", usualUnits()),
        north = read("north", North.TRUE),
        movement = read("movement", Movement.SMOOTH),
        touchGuide = p.getBoolean("touch_guide", false),
        parkedNotice = p.getBoolean("parked_notice", false),
        finish = read("finish", Finish.CERAMIC), shine = read("shine", Shine.FULL), detail = read("detail", Detail.STANDARD),
        clicks = p.getBoolean("clicks", true), arriveM = p.getInt("arrive_m", 12), awakeMin = p.getInt("awake_min", 1),
        feel = read("feel", Feel.FULL), response = read("response", Response.BALANCED), torch = read("torch", TorchButton.DARK), guideAway = p.getBoolean("guide_away", false),
    )

    /** Plenty of phones outside America are set to US English, so the time zone has to agree before we use feet. */
    private fun usualUnits(): Units {
        val zone = java.util.TimeZone.getDefault().id
        val american = zone.startsWith("America/") || zone.startsWith("US/") || zone == "Pacific/Honolulu"
        return if (Locale.getDefault().country == "US" && american) Units.IMPERIAL else Units.METRIC
    }

    fun save(s: Settings) = p.edit()
        .putString("accent", s.accent.name)
        .putString("units", s.units.name).putString("north", s.north.name)
        .putString("movement", s.movement.name).putBoolean("parked_notice", s.parkedNotice).putBoolean("touch_guide", s.touchGuide)
        .putString("finish", s.finish.name).putString("shine", s.shine.name).putString("detail", s.detail.name)
        .putBoolean("clicks", s.clicks).putInt("arrive_m", s.arriveM).putInt("awake_min", s.awakeMin)
        .putString("feel", s.feel.name).putString("response", s.response.name).putString("torch", s.torch.name).putBoolean("guide_away", s.guideAway)
        .apply()

    /** Whether the system permission dialog has been shown, so we know when it will not show again. */
    var askedLocation: Boolean
        get() = p.getBoolean("asked_location", false)
        set(v) = p.edit().putBoolean("asked_location", v).apply()

    /** When the car's Bluetooth last went away. */
    var leftCarAt: Long
        get() = p.getLong("left_car_at", 0)
        set(v) = p.edit().putLong("left_car_at", v).apply()

    /** When it came back, so a dropout of a few seconds asks nothing. */
    var backInCarAt: Long
        get() = p.getLong("back_in_car_at", 0)
        set(v) = p.edit().putLong("back_in_car_at", v).apply()

    var lastVehicle: Long
        get() = p.getLong("last_vehicle", 0)
        set(v) = p.edit().putLong("last_vehicle", v).apply()

    /** Air pressure at the car, and which record it belongs to. */
    var ground: Ground?
        get() = p.getLong("ground_spot", 0).takeIf { it > 0 }?.let { Ground(it, p.getFloat("ground_hpa", 0f), p.getLong("ground_at", 0)) }
        set(v) = p.edit().putLong("ground_spot", v?.spot ?: 0).putFloat("ground_hpa", v?.hpa ?: 0f).putLong("ground_at", v?.at ?: 0).apply()

    data class Ground(val spot: Long, val hpa: Float, val at: Long)

    fun erase() = p.edit().clear().apply()
}
