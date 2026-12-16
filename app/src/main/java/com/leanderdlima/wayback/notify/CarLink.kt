package com.leanderdlima.wayback.notify

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import com.leanderdlima.wayback.data.Prefs
import com.leanderdlima.wayback.data.Store
import com.leanderdlima.wayback.data.Vehicle

/**
 * Switching the car off drops its Bluetooth, and that is the moment worth asking about. Android wakes the app for
 * a second to hear it, so nothing runs meanwhile. It only ever asks. The position is taken when you answer, with
 * the app open, so location is still never used in the background.
 */
object CarLink {
    data class Device(val address: String, val name: String, val car: Boolean)

    /** After this long you are probably not beside the car any more. */
    const val FRESH_MS = 90_000L

    fun allowed(c: Context) = Build.VERSION.SDK_INT < 31 || c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PERMISSION_GRANTED

    /** Devices this phone is already paired with, car audio first. */
    @SuppressLint("MissingPermission")
    fun paired(c: Context): List<Device> = if (!allowed(c)) emptyList() else runCatching {
        c.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty().map {
            val k = it.bluetoothClass?.deviceClass
            Device(it.address, it.name ?: it.address, k == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO || k == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE)
        }.sortedWith(compareByDescending<Device> { it.car }.thenBy { it.name.lowercase() })
    }.getOrDefault(emptyList())

    fun left(c: Context, v: Vehicle, at: Long = System.currentTimeMillis()) {
        Prefs(c).leftCarAt = at
        Watch.askParked(c, v, Store(c).use { s -> s.all().firstOrNull { it.active } })
    }

    /** Only a car going quiet counts. Switching Bluetooth off, or a dropout that heals itself, does not. */
    fun meant(c: Context, at: Long): Boolean = Prefs(c).backInCarAt < at &&
        runCatching { c.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled }.getOrNull() != false

    fun back(c: Context, v: Vehicle) {
        Prefs(c).backInCarAt = System.currentTimeMillis()
        Watch.forgetCar(c)
        val s = Store(c).use { s -> s.all().firstOrNull { it.active } } ?: return
        // Started the engine again a minute after parking, or this is another car: no question.
        if (System.currentTimeMillis() - s.created > 2 * 60_000 && (s.vehicle == null || s.vehicle == v.id)) Watch.askFound(c, v, s)
    }
}

/** Both messages can only be sent by Android itself. */
class CarReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_DISCONNECTED && intent.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
        @Suppress("DEPRECATION")
        val device = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) else intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)) ?: return
        val car = Store(context).use { it.vehicles() }.firstOrNull { it.bluetooth == device.address } ?: return
        if (intent.action == BluetoothDevice.ACTION_ACL_CONNECTED) return CarLink.back(context, car)
        val at = System.currentTimeMillis()
        val app = context.applicationContext
        val hold = goAsync()
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ try { if (CarLink.meant(app, at)) CarLink.left(app, car, at) } finally { hold?.finish() } }, 7_000)
    }
}
