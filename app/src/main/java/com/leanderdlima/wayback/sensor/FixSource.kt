package com.leanderdlima.wayback.sensor

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.leanderdlima.wayback.core.Fix
import com.leanderdlima.wayback.core.FixPolicy
import com.leanderdlima.wayback.core.GpsState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Positions straight from Android's LocationManager. No Google Play Services library.
 * Runs only while a screen that needs it is open.
 */
@SuppressLint("MissingPermission") // every call is behind fine()
class FixSource(private val context: Context) : Positions {
    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val main = Handler(Looper.getMainLooper())

    private val _fix = MutableStateFlow<Fix?>(null)
    override val fix: StateFlow<Fix?> = _fix

    /** Satellites used to total heard, or null when GPS has not reported yet. */
    private val _sats = MutableStateFlow<Pair<Int, Int>?>(null)
    override val sats: StateFlow<Pair<Int, Int>?> = _sats

    private val _sky = MutableStateFlow<Sky?>(null)
    override val sky: StateFlow<Sky?> = _sky

    /** Called for every raw fix, before the better-of-two choice. */
    override var onRaw: ((Fix) -> Unit)? = null

    private var interval = 0L

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val f = location.toFix() ?: return
            _fix.value = FixPolicy.better(_fix.value, f)
            onRaw?.invoke(f)
        }
        // These have no default body before Android 11, and leaving them out crashes there.
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
        @Deprecated("Deprecated in Java")
        @Suppress("OVERRIDE_DEPRECATION")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    private val gnss = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(s: GnssStatus) {
            _sats.value = (0 until s.satelliteCount).count { s.usedInFix(it) } to s.satelliteCount
            val used = (0 until s.satelliteCount).filter { s.usedInFix(it) }
            _sky.value = if (used.isEmpty()) null else Sky(
                used.map { s.getCn0DbHz(it) }.sortedDescending().take(4).average().toInt(),
                used.any { s.hasCarrierFrequencyHz(it) && s.getCarrierFrequencyHz(it) < 1.3e9f },
            )
        }
        override fun onStopped() { _sats.value = null; _sky.value = null }
    }

    private fun granted(p: String) = context.checkSelfPermission(p) == PERMISSION_GRANTED
    private fun fine() = granted(ACCESS_FINE_LOCATION)
    private fun coarse() = granted(ACCESS_COARSE_LOCATION)

    override fun precise() = fine()

    /** Why there can be no position right now, or null when everything is in order. */
    override fun blocker(): GpsState? = when {
        providers().isEmpty() -> GpsState.ABSENT
        !fine() && !coarse() -> GpsState.NO_PERMISSION
        !fine() -> GpsState.APPROXIMATE
        !enabled() -> GpsState.OFF
        else -> null
    }

    override val hasGps get() = LocationManager.GPS_PROVIDER in lm.allProviders

    private fun enabled(): Boolean =
        if (Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled
        else lm.isProviderEnabled(LocationManager.GPS_PROVIDER)

    private fun providers(): List<String> {
        val all = lm.allProviders
        return buildList {
            if (LocationManager.GPS_PROVIDER in all) add(LocationManager.GPS_PROVIDER)
            if (Build.VERSION.SDK_INT >= 31 && LocationManager.FUSED_PROVIDER in all) add(LocationManager.FUSED_PROVIDER)
        }
    }

    /** Safe to call repeatedly. Restarts only when the interval changes. */
    override fun listen(intervalMs: Long) {
        if (interval == intervalMs) return
        stop()
        if (blocker() != null) return
        interval = intervalMs
        for (p in providers()) runCatching { lm.requestLocationUpdates(p, intervalMs, 0f, listener, Looper.getMainLooper()) }
        runCatching { lm.registerGnssStatusCallback(gnss, main) }
    }

    override fun stop() {
        if (interval == 0L) return
        interval = 0
        lm.removeUpdates(listener)
        lm.unregisterGnssStatusCallback(gnss)
        _sats.value = null
        _sky.value = null
    }

    /** Forget the current fix, for when permission is taken away or data is erased. */
    override fun clear() { _fix.value = null }

    /** The phone's most recent position from before WAYBACK opened. May be minutes old. */
    override fun lastKnown(): Fix? {
        if (!fine()) return null
        return providers().mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull()?.toFix() }
            .maxByOrNull { it.elapsed }
    }

    private fun Location.toFix(): Fix? {
        if (!hasAccuracy() || accuracy <= 0f || latitude.isNaN() || longitude.isNaN()) return null
        val fake = if (Build.VERSION.SDK_INT >= 31) isMock else @Suppress("DEPRECATION") isFromMockProvider
        return Fix(
            lat = latitude, lon = longitude, accuracy = accuracy, time = time,
            elapsed = elapsedRealtimeNanos.let { if (it > 0) it / 1_000_000 else SystemClock.elapsedRealtime() },
            altitude = if (hasAltitude()) altitude else null,
            speed = if (hasSpeed()) speed else null,
            course = if (hasBearing()) bearing else null,
            mock = fake,
        )
    }
}
