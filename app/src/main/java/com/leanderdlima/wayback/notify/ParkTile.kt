package com.leanderdlima.wayback.notify

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.leanderdlima.wayback.MainActivity
import com.leanderdlima.wayback.R
import com.leanderdlima.wayback.data.Store

/** A Quick Settings tile. Pull down, tap, parked. With a car on record it becomes the way back to it. */
class ParkTile : TileService() {
    private fun active() = runCatching { Store(this).use { s -> s.all().firstOrNull { it.active } } }.getOrNull()

    override fun onStartListening() {
        val car = active()
        qsTile?.apply {
            state = if (car != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = if (car != null) "Way back" else "Park here"
            if (Build.VERSION.SDK_INT >= 29) subtitle = car?.garage?.level?.takeIf { it.isNotBlank() }?.let { "Level $it" } ?: "WAYBACK"
            updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val i = Intent(this, MainActivity::class.java).setAction(if (active() != null) MainActivity.RETURN else MainActivity.PARK).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 1, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        else @Suppress("DEPRECATION") startActivityAndCollapse(i)
    }
}

/** Long-press the app icon. */
object Shortcuts {
    fun publish(c: Context) {
        fun make(id: String, name: String, action: String) = ShortcutInfo.Builder(c, id).setShortLabel(name)
            .setIcon(Icon.createWithResource(c, R.drawable.ic_shortcut)).setIntent(Intent(c, MainActivity::class.java).setAction(action)).build()
        runCatching { c.getSystemService(ShortcutManager::class.java).dynamicShortcuts = listOf(make("park", "Park here", MainActivity.PARK), make("back", "Find my car", MainActivity.RETURN), make("log", "Parking log", MainActivity.LOG)) }
    }
}
