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
 * The expiry reminder, and what else WAYBACK may say. All of it is optional, and none of it keeps anything
 * running: Android draws the clock and holds the alarm, so the app can be fully closed.
 */
object Watch {
    private const val REMINDER = "reminder"
    private const val CAR = "car"
    const val ID_CAR = 3
    const val ID_GUIDE = 4
    private const val GUIDE = "guide"
    const val DISMISS = "com.leanderdlima.wayback.DISMISS"
    const val ID_REMINDER = 2
    const val REMIND = "com.leanderdlima.wayback.REMIND"
    const val EXTEND = "com.leanderdlima.wayback.EXTEND"

    /** Set while the app is alive, so a change made in a notification shows there at once. */
    var onChange: (() -> Unit)? = null

    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)

    fun allowed(c: Context) = nm(c).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PERMISSION_GRANTED)

    /** Makes the alarm and the widget match the current record. Safe to call at any time. */
    fun sync(c: Context, spot: Spot?) {
        channels(c)
        val alarms = c.getSystemService(AlarmManager::class.java)
        val intent = alarm(c)
        val now = System.currentTimeMillis()
        val told = Prefs(c).warned
        // Twice: while there is still time to walk back, and when it ends. If you are already too far for the first, it comes now.
        val at = spot?.remindAt?.let { end -> if (end <= now) null else if (told == end || end - now < 90_000) end else maxOf(end - lead(c, spot), now + 2_000) }
        if (at != null) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        else alarms.cancel(intent)
        // What it said about another end is old news.
        if (spot?.remindAt != told) nm(c).cancel(ID_REMINDER)
        if (spot == null) nm(c).cancel(ID_GUIDE)
        ParkWidget.refresh(c)
    }

    /** Minutes on foot from where the app last saw you. Streets and stairs are longer than a straight line. */
    fun walk(c: Context, s: Spot): Int? = Prefs(c).away?.takeIf { it.first == s.id && it.second in 60..8_000 }?.let { kotlin.math.ceil(it.second / 60.0).toInt() } // 1.3 m a second, along a way 1.3 times as long

    /** How long before the end to speak up: ten minutes, or the walk and a bit. Never more than an hour. */
    fun lead(c: Context, s: Spot): Long = maxOf(10L, (walk(c, s) ?: 0) + 5L).coerceAtMost(60) * 60_000L

    private fun channels(c: Context) {
        // Versions up to 2.1 had a notification for as long as you were parked. This takes it down, and its switch in Android with it.
        nm(c).deleteNotificationChannel("parked")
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

    fun fireReminder(c: Context, s: Spot) {
        channels(c)
        s.remindAt?.let { Prefs(c).warned = it }
        if (!allowed(c)) return
        val left = ((s.remindAt ?: 0) - System.currentTimeMillis() + 30_000) / 60_000
        val foot = walk(c, s)
        nm(c).notify(ID_REMINDER, base(c, REMINDER).setAutoCancel(true)
            .setContentTitle(if (left < 1) "Your parking has run out" else if (foot != null) "Leave now. Parking ends in $left min" else "Parking ends in $left min")
            .setContentText(listOfNotNull(foot?.let { "You were about $it min from the car" }, summary(s)).joinToString("  ·  "))
            // Said as something you did, because WAYBACK cannot pay for anything.
            .addAction(Notification.Action.Builder(null, "I added 30 min", PendingIntent.getBroadcast(c, 4, Intent(c, WatchReceiver::class.java).setAction(EXTEND), PendingIntent.FLAG_IMMUTABLE)).build()).build())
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
     * The way back, for the lock screen. [gone] of [whole] metres are behind you.
     */
    fun guiding(c: Context, s: Spot, title: String, detail: String, gone: Int, whole: Int): Notification {
        channels(c)
        val sign = s.garage.entries().filter { it.first != "ENTRANCE" }.joinToString(" ") { it.second }
        val n = base(c, GUIDE).setCategory(Notification.CATEGORY_NAVIGATION).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .setContentTitle(title).setContentText(listOf(sign, detail).filter { it.isNotBlank() }.joinToString("  ·  "))
            .addAction(Notification.Action.Builder(null, "Stop", PendingIntent.getService(c, 5, Intent(c, GuideService::class.java).setAction(GuideService.STOP), PendingIntent.FLAG_IMMUTABLE)).build())
        n.setProgress(whole.coerceAtLeast(1), gone.coerceIn(0, whole.coerceAtLeast(1)), false)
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

/** Fires the reminder, and puts it back after a restart or an update. */
class WatchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val active = Store(context).use { s -> s.all().firstOrNull { it.active } }
        when (intent.action) {
            Watch.DISMISS -> Watch.forgetCar(context)
            Watch.EXTEND -> if (active?.remindAt != null) {
                val longer = active.copy(remindAt = maxOf(active.remindAt, System.currentTimeMillis()) + 30 * 60_000L)
                Store(context).use { it.update(longer) }
                Watch.sync(context, longer)
                Watch.onChange?.invoke()
            }
            Watch.REMIND -> if (active?.remindAt != null) { Watch.fireReminder(context, active); Watch.sync(context, active) }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                // The phone may have been off when the reminder was due. Late is better than never.
                if (active?.remindAt != null && active.remindAt < System.currentTimeMillis() && active.remindAt > System.currentTimeMillis() - 6 * 3_600_000L) Watch.fireReminder(context, active)
                Watch.sync(context, active)
            }
        }
    }
}
