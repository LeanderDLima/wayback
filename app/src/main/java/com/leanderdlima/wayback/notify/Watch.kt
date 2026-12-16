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
    const val ID_GUIDE = 4
    private const val GUIDE = "guide"
    const val DISMISS = "com.leanderdlima.wayback.DISMISS"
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
        if (spot == null) { nm(c).cancel(ID_REMINDER); nm(c).cancel(ID_GUIDE) }
        ParkWidget.refresh(c)
    }

    private fun channels(c: Context) {
        nm(c).createNotificationChannel(NotificationChannel(PARKED, "While parked", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Level, bay and time parked"
            setShowBadge(false)
        })
        nm(c).createNotificationChannel(NotificationChannel(REMINDER, "Parking running out", NotificationManager.IMPORTANCE_HIGH))
        nm(c).createNotificationChannel(NotificationChannel(GUIDE, "On the way back", NotificationManager.IMPORTANCE_LOW).apply { description = "Distance to the car while the app is closed"; setShowBadge(false) })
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
        val n = base(c, CAR).setAutoCancel(true).setTimeoutAfter(30 * 60_000).setShowWhen(true).setOnlyAlertOnce(true)
        if (active == null) n.setContentTitle("Parked here?").setContentText("${v.name} switched off. Save the spot before you walk away.").setContentIntent(here)
            .addAction(Notification.Action.Builder(null, "Save this spot", here).build())
            .addAction(Notification.Action.Builder(null, "Not now", PendingIntent.getBroadcast(c, 3, Intent(c, WatchReceiver::class.java).setAction(DISMISS), PendingIntent.FLAG_IMMUTABLE)).build())
        else n.setContentTitle("Parked somewhere new?").setContentText("${active.serial} is still open. Open WAYBACK to replace it.")
        nm(c).notify(ID_CAR, n.build())
    }

    fun askFound(c: Context, v: Vehicle, s: Spot) {
        channels(c)
        if (!allowed(c)) return
        nm(c).notify(ID_CAR, base(c, CAR).setAutoCancel(true).setTimeoutAfter(30 * 60_000).setContentTitle("Back in ${v.name}?").setContentText("${s.serial} is still open.")
            .addAction(Notification.Action.Builder(null, "Yes, close it", act(c, MainActivity.FOUND, s.id)).build()).build())
    }

    /**
     * The way back, for the lock screen. [gone] of [whole] metres are behind you. On Android 16 it is drawn as a
     * live progress bar with the car at the end of it.
     */
    fun guiding(c: Context, s: Spot, title: String, detail: String, gone: Int, whole: Int): Notification {
        channels(c)
        val sign = s.garage.entries().filter { it.first != "ENTRANCE" }.joinToString(" ") { it.second }
        val n = base(c, GUIDE).setCategory(Notification.CATEGORY_NAVIGATION).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .setContentTitle(title).setContentText(listOf(sign, detail).filter { it.isNotBlank() }.joinToString("  ·  "))
            .addAction(Notification.Action.Builder(null, "Stop", PendingIntent.getService(c, 5, Intent(c, GuideService::class.java).setAction(GuideService.STOP), PendingIntent.FLAG_IMMUTABLE)).build())
        if (Build.VERSION.SDK_INT >= 36) {
            n.setStyle(Notification.ProgressStyle().setStyledByProgress(true).setProgress(gone.coerceIn(0, whole)).setProgressSegments(listOf(Notification.ProgressStyle.Segment(whole.coerceAtLeast(1)).setColor(Prefs(c).load().accent.argb.toInt()))))
            n.addExtras(android.os.Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
        } else n.setProgress(whole.coerceAtLeast(1), gone.coerceIn(0, whole), false)
        return n.build()
    }

    fun near(c: Context, s: Spot) {
        if (!allowed(c)) return
        nm(c).notify(ID_GUIDE, base(c, REMINDER).setAutoCancel(true).setTimeoutAfter(10 * 60_000).setContentTitle("You're probably at your car").setContentText(summary(s)).build())
    }

    fun show(c: Context, id: Int, n: Notification) { if (allowed(c)) nm(c).notify(id, n) }

    fun forgetCar(c: Context) = nm(c).cancel(ID_CAR)

    fun launch(c: Context, action: String) = act(c, action, 0)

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
            Watch.DISMISS -> Watch.forgetCar(context)
            Watch.REMIND -> if (active?.remindAt != null) Watch.fireReminder(context, active)
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                // The phone may have been off when the reminder was due. Late is better than never.
                if (active?.remindAt != null && active.remindAt < System.currentTimeMillis() && active.remindAt > System.currentTimeMillis() - 6 * 3_600_000L) Watch.fireReminder(context, active)
                Watch.sync(context, active, Prefs(context).load().parkedNotice)
            }
        }
    }
}
