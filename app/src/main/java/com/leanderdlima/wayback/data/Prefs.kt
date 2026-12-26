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
enum class Feel(val force: Float) { OFF(0f), LIGHT(.35f), MEDIUM(.65f), STRONG(1f) }
/** Which marks you can feel as the dial turns: none, north east south and west, or every number. */
enum class Clicks { OFF, POINTS, ALL }

/** Readings you can put under the distance. */
enum class Extra(val label: String, val about: String) {
    HEIGHT("Height", "Floors up or down, from air pressure"),
    PRESSURE("Pressure", "What the barometer reads"),
    SATELLITES("Satellites", "Used, out of those heard"),
    SIGNAL("Signal", "How loud the satellites are. 35 and up is strong"),
    BEARING("Car", "Compass direction to your car"),
    WALK("Walk", "Minutes at a normal pace, in a straight line"),
    FIELD("Magnetism", "Steel nearby pushes this away from normal"),
    SPEED("Speed", "How fast you're moving"),
    ALTITUDE("Altitude", "From GPS, so only rough. Use Height for floors"),
    SUN("Sun", "Where the sun should be. Checks the compass with no magnet"),
    LIGHT("Light", "How bright it is around you"),
    AGE("Last fix", "How old the GPS position is"),
    DUSK("Sunset", "When the sun next sets or rises where you are");
    companion object { const val MOST = 4 }
}
/** How the dial answers your hand: at once and a little lively, or slower and calmer. */
enum class Response(val cutoff: Float, val beta: Float) { QUICK(4.2f, .5f), BALANCED(2.6f, .35f), STEADY(1.2f, .2f) }
enum class TorchButton { DARK, ALWAYS, NEVER }

/** Advanced. How much the arrow gives as it turns. Usual keeps ceramic firm and lets the others swing. */
enum class Bend { FIRM, USUAL, LOOSE }
/** Advanced. How far the arrow and tile tip as the phone does. */
enum class Tip(val amount: Float) { NONE(0f), USUAL(1f), MORE(1.5f) }
/** Advanced. How tight the glint on metal is. */
enum class Glint(val polish: Float) { SOFT(.25f), USUAL(.55f), SHARP(.85f) }

/** The light on the compass before you park. */
enum class SunLight { WHITE, YELLOW, OFF }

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
    val touchGuide: Boolean = true,
    val finish: Finish = Finish.CERAMIC,
    val shine: Shine = Shine.FULL,
    val sun: SunLight = SunLight.WHITE,
    val detail: Detail = Detail.STANDARD,
    /** A tick as the dial passes north, east, south and west. */
    val clicks: Clicks = Clicks.ALL,
    /** How close counts as arrived, metres. GPS error still widens it. */
    val arriveM: Int = 12,
    /** How long the screen stays on after you last moved, minutes. */
    val awakeMin: Int = 1,
    val feel: Feel = Feel.STRONG,
    val extras: List<Extra> = listOf(Extra.HEIGHT, Extra.PRESSURE, Extra.SATELLITES, Extra.FIELD),
    /** Show the Plus Code on the main screen. Off keeps your position out of screenshots. */
    val showCode: Boolean = true,
    val response: Response = Response.BALANCED,
    val torch: TorchButton = TorchButton.DARK,
    /** Keep showing the distance in a notification after leaving the app on the way back. */
    val guideAway: Boolean = false,
    val bend: Bend = Bend.USUAL,
    val tip: Tip = Tip.USUAL,
    val glint: Glint = Glint.USUAL,
    /** The longest the lock screen goes on guiding. */
    val guideMin: Int = 20,
    /** Written after every price. */
    val currency: String = usualCurrency(),
)

fun usualCurrency(): String = runCatching { java.util.Currency.getInstance(Locale.getDefault()).currencyCode }.getOrNull() ?: ""

class Prefs(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private inline fun <reified T : Enum<T>> read(key: String, fallback: T): T =
        p.getString(key, null)?.let { v -> enumValues<T>().firstOrNull { it.name == v } } ?: fallback

    fun load() = Settings(
        accent = read("accent", Accent.RED),
        units = read("units", usualUnits()),
        north = read("north", North.TRUE),
        movement = read("movement", Movement.SMOOTH),
        touchGuide = p.getBoolean("by_touch", true), // was "touch_guide", saved as off for everyone who never chose
        finish = read("finish", Finish.CERAMIC), shine = read("shine", Shine.FULL), sun = read("sun", SunLight.WHITE), detail = read("detail", Detail.STANDARD),
        clicks = read("dial_clicks", if (p.getBoolean("clicks", true)) Clicks.ALL else Clicks.OFF), arriveM = p.getInt("arrive_m", 12), awakeMin = p.getInt("awake_min", 1),
        feel = read("feel", Feel.STRONG) /* FULL, the old name for the top, lands here too */, response = read("response", Response.BALANCED), torch = read("torch", TorchButton.DARK), guideAway = p.getBoolean("guide_away", false),
        extras = p.getString("extras", null)?.split(',')?.mapNotNull { n -> Extra.entries.firstOrNull { it.name == n } }?.take(Extra.MOST) ?: Settings().extras,
        showCode = p.getBoolean("show_code", true), bend = read("bend", Bend.USUAL), tip = read("tip", Tip.USUAL), glint = read("glint", Glint.USUAL), guideMin = p.getInt("guide_min", 20), currency = p.getString("currency", null) ?: usualCurrency(),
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
        .putString("movement", s.movement.name).putBoolean("by_touch", s.touchGuide)
        .putString("finish", s.finish.name).putString("shine", s.shine.name).putString("sun", s.sun.name).putString("detail", s.detail.name)
        .putString("dial_clicks", s.clicks.name).putString("extras", s.extras.joinToString(",") { it.name }).putBoolean("show_code", s.showCode).putInt("arrive_m", s.arriveM).putInt("awake_min", s.awakeMin)
        .putString("feel", s.feel.name).putString("response", s.response.name).putString("torch", s.torch.name).putBoolean("guide_away", s.guideAway).putString("currency", s.currency)
        .putString("bend", s.bend.name).putString("tip", s.tip.name).putString("glint", s.glint.name).putInt("guide_min", s.guideMin)
        .apply()

    /** What goes into an export. The one that needs Android's permission stays behind, and so does everything about you. */
    fun pack(): Map<String, String> = p.all.filterKeys { it in PACKED }.mapValues { it.value.toString() }

    /** Settings from an export. A value this version does not know falls back to the usual one when it is read. */
    fun unpack(from: Map<String, String>) = p.edit().also { e ->
        for ((k, v) in from) if (k in PACKED) when (k) {
            "by_touch", "show_code" -> v.toBooleanStrictOrNull()?.let { e.putBoolean(k, it) }
            "arrive_m" -> v.toIntOrNull()?.takeIf { it in listOf(8, 12, 20) }?.let { e.putInt(k, it) }
            "awake_min" -> v.toIntOrNull()?.takeIf { it in listOf(0, 1, 5, 15) }?.let { e.putInt(k, it) }
            "guide_min" -> v.toIntOrNull()?.takeIf { it in listOf(20, 40, 60) }?.let { e.putInt(k, it) }
            else -> e.putString(k, v.take(200))
        }
    }.apply()

    private companion object {
        val PACKED = setOf("accent", "units", "north", "movement", "by_touch", "finish", "shine", "sun", "detail", "dial_clicks", "extras", "show_code", "arrive_m", "awake_min", "feel", "response", "torch", "currency", "bend", "tip", "glint", "guide_min")
    }

    /** Whether the system permission dialog has been shown, so we know when it will not show again. */
    var askedLocation: Boolean
        get() = p.getBoolean("asked_location", false)
        set(v) = p.edit().putBoolean("asked_location", v).apply()

    /** The first-time card about location has been answered, either way. */
    var welcomed: Boolean
        get() = p.getBoolean("welcomed", false)
        set(v) = p.edit().putBoolean("welcomed", v).apply()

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

    /** The record you are still standing next to, and when that was last known to be so. Null once you have walked off. */
    var staying: Pair<Long, Long>?
        get() = p.getLong("stay_spot", 0).takeIf { it > 0 }?.let { it to p.getLong("stay_at", 0) }
        set(v) = p.edit().putLong("stay_spot", v?.first ?: 0).putLong("stay_at", v?.second ?: 0).apply()

    /** Air pressure at the car, and which record it belongs to. */
    var ground: Ground?
        get() = p.getLong("ground_spot", 0).takeIf { it > 0 }?.let { Ground(it, p.getFloat("ground_hpa", 0f), p.getLong("ground_at", 0)) }
        set(v) = p.edit().putLong("ground_spot", v?.spot ?: 0).putFloat("ground_hpa", v?.hpa ?: 0f).putLong("ground_at", v?.at ?: 0).apply()

    /** Air pressure over the last day. */
    var air: List<com.leanderdlima.wayback.core.Air.Sample>
        get() = com.leanderdlima.wayback.core.Air.read(p.getString("air", "").orEmpty())
        set(v) = p.edit().putString("air", com.leanderdlima.wayback.core.Air.write(v)).apply()

    /** How far from the car the app last saw you, in metres, for "about 6 min away". */
    var away: Pair<Long, Int>?
        get() = p.getLong("away_spot", 0).takeIf { it > 0 }?.let { it to p.getInt("away_m", 0) }
        set(v) = p.edit().putLong("away_spot", v?.first ?: 0).putInt("away_m", v?.second ?: 0).apply()

    /** Which "parking ends" button was pressed: the end it set, and its minutes. So it can stay lit. */
    var endPick: Pair<Long, Int>?
        get() = p.getLong("end_at", 0).takeIf { it > 0 }?.let { it to p.getInt("end_min", 0) }
        set(v) = p.edit().putLong("end_at", v?.first ?: 0).putInt("end_min", v?.second ?: 0).apply()

    /** The parking end you have been told about already, so the early warning comes once. */
    var warned: Long
        get() = p.getLong("warned_end", 0)
        set(v) = p.edit().putLong("warned_end", v).apply()

    data class Ground(val spot: Long, val hpa: Float, val at: Long)

    fun erase() = p.edit().clear().apply()
}
