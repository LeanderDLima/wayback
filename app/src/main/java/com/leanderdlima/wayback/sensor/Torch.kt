package com.leanderdlima.wayback.sensor

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The phone's torch, for dark garages. Android lets any app switch it, without access to the camera. */
class Torch(context: Context) {
    private val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val id: String? by lazy {
        runCatching { cm?.cameraIdList?.firstOrNull { cm.getCameraCharacteristics(it)[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true && cm.getCameraCharacteristics(it)[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_BACK } }.getOrNull()
    }
    val fitted get() = id != null
    var on by mutableStateOf(false); private set
    private var mine = false

    // The torch can also be switched from Quick Settings, so listen instead of assuming.
    private val watch = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(camera: String, enabled: Boolean) { if (camera == id) { on = enabled; if (!enabled) mine = false } }
    }

    fun start() { if (fitted) runCatching { cm?.registerTorchCallback(watch, Handler(Looper.getMainLooper())) } }
    fun toggle() { val k = id ?: return; val next = !on; runCatching { cm?.setTorchMode(k, next); on = next; mine = next } }

    /** Leaving the app puts out only a torch this app lit. */
    fun stop() { if (mine) { runCatching { cm?.setTorchMode(id!!, false) }; mine = false; on = false }; if (fitted) runCatching { cm?.unregisterTorchCallback(watch) } }
}
