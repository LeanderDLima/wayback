package com.leanderdlima.wayback.notify

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import com.leanderdlima.wayback.MainActivity
import com.leanderdlima.wayback.R
import com.leanderdlima.wayback.data.Prefs
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.data.Store
import com.leanderdlima.wayback.data.Vehicle

/**
 * The parked notification and the expiry reminder. Both are optional, and neither keeps anything
 * running: Android draws the clock and holds the alarm, so the app can be fully closed.
 */
object Watch {
    private const val PARKED = "parked"
    private const val REMINDER = "reminder"
    private const val CAR = "car"
    const val ID_CAR = 3
    const val ID_PARKED = 1
    const val ID_REMINDER = 2
    const val REMIND = "com.leanderdlima.wayback.REMIND"

    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)

    fun allowed(c: Context) = nm(c).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PERMISSION_GRANTED)

    /** Makes the notification and the alarm match the current record. Safe to call at any time. */
    fun sync(c: Context, spot: Spot?, notice: Boolean) {
        channels(c)
        if (spot != null && notice && allowed(c)) nm(c).notify(ID_PARKED, parked(c, spot)) else nm(c).cancel(ID_PARKED)
        val alarms = c.getSystemService(AlarmManager::class.java)
        val intent = alarm(c)
        val at = spot?.remindAt
        if (at != null && at > System.currentTimeMillis()) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        else alarms.cancel(intent)
        if (spot == null) nm(c).cancel(ID_REMINDER)
    }

    private fun channels(c: Context) {
        nm(c).createNotificationChannel(NotificationChannel(PARKED, "While parked", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Level, bay and time parked"
            setShowBadge(false)
        })
        nm(c).createNotificationChannel(NotificationChannel(REMINDER, "Parking running out", NotificationManager.IMPORTANCE_HIGH))
        nm(c).createNotificationChannel(NotificationChannel(CAR, "Parked here?", NotificationManager.IMPORTANCE_HIGH).apply { description = "Asked when a linked car's Bluetooth disconnects" })
    }

    private fun summary(s: Spot) = s.garage.entries().joinToString("  ·  ") { (n, v) -> "${n.lowercase().replaceFirstChar { it.uppercase() }} $v" }
        .ifEmpty { s.code ?: "Open to add garage details" }

    private fun base(c: Context, channel: String) = Notification.Builder(c, channel)
        .setSmallIcon(R.drawable.ic_bay)
        .setColor(Prefs(c).load().accent.argb.toInt())
        .setContentIntent(open(c))
        .setCategory(if (channel == REMINDER) Notification.CATEGORY_REMINDER else Notification.CATEGORY_STATUS)

    private fun parked(c: Context, s: Spot) = base(c, PARKED)
        .setContentTitle("Parked · ${s.serial}")
        .setContentText(summary(s))
        .setOngoing(true).setOnlyAlertOnce(true)
        .setShowWhen(true).setWhen(s.created).setUsesChronometer(true)
        .addAction(Notification.Action.Builder(null, "Way back", open(c)).build())
        .build()

    fun fireReminder(c: Context, s: Spot) {
        channels(c)
        if (!allowed(c)) return
        nm(c).notify(ID_REMINDER, base(c, REMINDER).setContentTitle("Your parking is running out").setContentText(summary(s)).setAutoCancel(true).build())
    }

    /** Never replaces a car that is still on record. Then it only reminds you that it is. */
    fun askParked(c: Context, v: Vehicle, active: Spot?) {
        channels(c)
        if (!allowed(c)) return
        val here = act(c, MainActivity.PARKED_HERE, v.id)
        val n = base(c, CAR).setAutoCancel(true).setTimeoutAfter(30 * 60_000).setShowWhen(true)
        if (active == null) n.setContentTitle("Parked here?").setContentText("${v.name} switched off. Save the spot before you walk away.").setContentIntent(here)
            .addAction(Notification.Action.Builder(null, "Save this spot", here).build())
        else n.setContentTitle("Parked somewhere new?").setContentText("${active.serial} is still open. Open WAYBACK to replace it.")
        nm(c).notify(ID_CAR, n.build())
    }

    fun askFound(c: Context, v: Vehicle, s: Spot) {
        channels(c)
        if (!allowed(c)) return
        nm(c).notify(ID_CAR, base(c, CAR).setAutoCancel(true).setTimeoutAfter(30 * 60_000).setContentTitle("Back in ${v.name}?").setContentText("${s.serial} is still open.")
            .addAction(Notification.Action.Builder(null, "Yes, close it", act(c, MainActivity.FOUND, s.id)).build()).build())
    }

    fun forgetCar(c: Context) = nm(c).cancel(ID_CAR)

    private fun act(c: Context, action: String, id: Long) = PendingIntent.getActivity(
        c, 7, Intent(c, MainActivity::class.java).setAction(action).putExtra("id", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun open(c: Context) = PendingIntent.getActivity(
        c, 0, Intent(c, MainActivity::class.java).setAction(MainActivity.RETURN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun alarm(c: Context) = PendingIntent.getBroadcast(c, 0, Intent(c, WatchReceiver::class.java).setAction(REMIND), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

/** Fires the reminder, and puts both back after a restart or an update. */
class WatchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val active = Store(context).use { s -> s.all().firstOrNull { it.active } }
        when (intent.action) {
            Watch.REMIND -> if (active?.remindAt != null) Watch.fireReminder(context, active)
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                // The phone may have been off when the reminder was due. Late is better than never.
                if (active?.remindAt != null && active.remindAt < System.currentTimeMillis() && active.remindAt > System.currentTimeMillis() - 6 * 3_600_000L) Watch.fireReminder(context, active)
                Watch.sync(context, active, Prefs(context).load().parkedNotice)
            }
        }
    }
}
