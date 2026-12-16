package com.leanderdlima.wayback.core

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

/**
 * Plus Codes (Google's Open Location Code), worked out on the phone. No network, no API.
 * Checked against Google's own published test data.
 */
object PlusCode {
    private const val DIGITS = "23456789CFGHJMPQRVWX"
    private const val SEP = 8
    private const val MAX = 15
    const val FULL_PRECISION = 12
    private const val LAT_UNITS = 25_000_000L // 8000 * 5^5
    private const val LON_UNITS = 8_192_000L  // 8000 * 4^5

    data class Area(val south: Double, val west: Double, val north: Double, val east: Double, val length: Int) {
        val lat get() = (south + north) / 2
        val lon get() = (west + east) / 2
    }

    fun encode(lat: Double, lon: Double, length: Int = FULL_PRECISION): String {
        // The nudge undoes binary rounding: 40.6 must land on its line, not one unit below it.
        val y = (floor(lat * LAT_UNITS + 1e-6).toLong() + 90 * LAT_UNITS).coerceIn(0, 180 * LAT_UNITS - 1)
        val x = Math.floorMod(floor(lon * LON_UNITS + 1e-6).toLong() + 180 * LON_UNITS, 360 * LON_UNITS)
        return encodeUnits(y, x, length)
    }

    internal fun encodeUnits(latUnits: Long, lonUnits: Long, length: Int): String {
        require(length >= 2 && (length >= 10 || length % 2 == 0)) { "bad length" }
        val n = length.coerceAtMost(MAX)
        var y = latUnits
        var x = lonUnits
        val out = CharArray(MAX)
        for (i in MAX - 1 downTo 10) {
            out[i] = DIGITS[((y % 5) * 4 + x % 4).toInt()]
            y /= 5; x /= 4
        }
        for (i in 8 downTo 0 step 2) {
            out[i + 1] = DIGITS[(x % 20).toInt()]
            out[i] = DIGITS[(y % 20).toInt()]
            y /= 20; x /= 20
        }
        val s = String(out, 0, n)
        return if (n < SEP) s.padEnd(SEP, '0') + "+" else s.substring(0, SEP) + "+" + s.substring(SEP)
    }

    /** Tidies what people type or paste: spaces, lower case, a trailing town name. */
    fun clean(text: String): String = text.trim().uppercase().split(Regex("[\\s,]+")).firstOrNull { '+' in it } ?: text.trim().uppercase()

    fun isValid(code: String): Boolean {
        val c = code.uppercase()
        val sep = c.indexOf('+')
        if (sep < 0 || sep != c.lastIndexOf('+') || sep > SEP || sep % 2 != 0) return false
        if (c.length == 1) return false
        val pad = c.indexOf('0')
        if (pad >= 0) {
            if (sep < SEP || pad == 0 || pad % 2 != 0) return false
            val end = c.lastIndexOf('0') + 1
            if ((end - pad) % 2 != 0 || c.substring(pad, end).any { it != '0' } || end != sep || c.length > sep + 1) return false
        }
        if (c.length - sep - 1 == 1) return false
        return c.all { it == '+' || it == '0' || it in DIGITS }
    }

    fun isShort(code: String) = isValid(code) && code.indexOf('+') < SEP

    fun isFull(code: String): Boolean {
        if (!isValid(code) || isShort(code)) return false
        val c = code.uppercase()
        return DIGITS.indexOf(c[0]) * 20 < 180 && (c.length < 2 || DIGITS.indexOf(c[1]) * 20 < 360)
    }

    fun decode(code: String): Area {
        require(isFull(code)) { "not a full code" }
        val d = code.uppercase().filter { it != '+' && it != '0' }.take(MAX)
        var y = -90 * LAT_UNITS
        var x = -180 * LON_UNITS
        var dy = LAT_UNITS * 400
        var dx = LON_UNITS * 400
        for (i in 0 until minOf(10, d.length) step 2) {
            dy /= 20; dx /= 20
            y += DIGITS.indexOf(d[i]) * dy
            x += DIGITS.indexOf(d[i + 1]) * dx
        }
        for (i in 10 until d.length) {
            dy /= 5; dx /= 4
            val k = DIGITS.indexOf(d[i])
            y += (k / 4) * dy
            x += (k % 4) * dx
        }
        val la = LAT_UNITS.toDouble()
        val lo = LON_UNITS.toDouble()
        return Area(y / la, x / lo, (y + dy) / la, (x + dx) / lo, d.length)
    }

    /** "6C28+3F" near a known place becomes the full code nearest to that place. */
    fun recover(short: String, lat: Double, lon: Double): String {
        if (isFull(short)) return short.uppercase()
        require(isShort(short)) { "not a short code" }
        val missing = SEP - short.indexOf('+')
        val size = Math.pow(20.0, 2.0 - missing / 2)
        val area = decode(encode(lat, lon, 10).substring(0, missing) + short.uppercase())
        var y = area.lat
        var x = area.lon
        val half = size / 2
        if (lat + half < y && y - size >= -90) y -= size else if (lat - half > y && y + size <= 90) y += size
        if (lon + half < x) x -= size else if (lon - half > x) x += size
        return encode(y, x, area.length)
    }

    fun shorten(code: String, lat: Double, lon: Double): String {
        require(isFull(code) && '0' !in code)
        val a = decode(code)
        val range = max(abs(a.lat - lat), abs(a.lon - lon))
        for (i in 4 downTo 1) {
            val size = Math.pow(20.0, 2.0 - i)
            if (range < size * 0.3) return code.uppercase().substring(i * 2)
        }
        return code.uppercase()
    }

    /** Height in metres of the box the first [digits] digits describe. */
    fun cellMetres(digits: Int): Double {
        val degrees = if (digits <= 10) Math.pow(20.0, 2.0 - (digits + 1) / 2) else Math.pow(20.0, -3.0) / Math.pow(5.0, digits - 10.0)
        return degrees * 111_195
    }

    /** How many digits a reading with this error can honestly vouch for. The rest is decoration. */
    fun trusted(accuracy: Float?, digits: Int = FULL_PRECISION): Int =
        if (accuracy == null) digits else (digits downTo 1).firstOrNull { cellMetres(it) >= accuracy } ?: 0
}
