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
import com.leanderdlima.wayback.data.Cost
import com.leanderdlima.wayback.data.Prefs
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.data.Store
import com.leanderdlima.wayback.data.Vehicle
import com.leanderdlima.wayback.ui.headline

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
    const val REDRAW = "com.leanderdlima.wayback.REDRAW"
    const val REMIND = "com.leanderdlima.wayback.REMIND"

    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)

    fun allowed(c: Context) = nm(c).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PERMISSION_GRANTED)

    /** Notifications are on, but this one kind can still be switched off by itself. */
    fun parkedAllowed(c: Context) = allowed(c) && nm(c).getNotificationChannel(PARKED)?.importance != NotificationManager.IMPORTANCE_NONE

    /** What Android made of the parked notification: null if it is not up, true if it is a Live Update, false if an ordinary one. */
    fun standing(c: Context): Boolean? = runCatching { nm(c).activeNotifications.firstOrNull { it.id == ID_PARKED } }.getOrNull()
        ?.let { Build.VERSION.SDK_INT >= 36 && it.notification.flags and Notification.FLAG_PROMOTED_ONGOING != 0 }

    /** Makes the notification and the alarm match the current record. Safe to call at any time. */
    fun sync(c: Context, spot: Spot?, notice: Boolean) {
        channels(c)
        if (spot != null && notice && allowed(c)) nm(c).notify(ID_PARKED, parked(c, spot)) else nm(c).cancel(ID_PARKED)
        val alarms = c.getSystemService(AlarmManager::class.java)
        val intent = alarm(c)
        val now = System.currentTimeMillis()
        // Twice: while there is still time to walk back, and when it ends.
        val at = spot?.remindAt?.let { end -> (end - lead(c, spot)).takeIf { it > now } ?: end }
        if (at != null && at > now) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        else alarms.cancel(intent)
        // The bar and the price move on by themselves. This kind of alarm never wakes a sleeping phone.
        val turn = if (spot != null && notice) freshAt(c, spot, now) else null
        if (turn != null) alarms.set(AlarmManager.RTC, turn, redraw(c)) else alarms.cancel(redraw(c))
        if (spot == null) { nm(c).cancel(ID_REMINDER); nm(c).cancel(ID_GUIDE) }
        ParkWidget.refresh(c)
    }

    /** Minutes on foot from where the app last saw you. Streets and stairs are longer than a straight line. */
    fun walk(c: Context, s: Spot): Int? = Prefs(c).away?.takeIf { it.first == s.id && it.second in 60..8_000 }?.let { kotlin.math.ceil(it.second / 60.0).toInt() } // 1.3 m a second, along a way 1.3 times as long

    /** How long before the end to speak up: ten minutes, or the walk and a bit. Never more than half of what was paid for. */
    fun lead(c: Context, s: Spot): Long = maxOf(10L, (walk(c, s) ?: 0) + 5L).coerceAtMost(60) * 60_000L

    private fun rate(c: Context, s: Spot): Pair<Double?, Int?> = runCatching { Store(c).use { st -> st.sites().firstOrNull { it.id == s.site } } }.getOrNull()?.takeIf { it.rate != null }?.let { it.rate to it.freeMin } ?: (s.rate to null)

    private fun freshAt(c: Context, s: Spot, now: Long): Long? {
        val bar = s.remindAt?.takeIf { it > now }?.let { now + ((it - s.created) / 12).coerceIn(3 * 60_000L, 15 * 60_000L) }
        val price = rate(c, s).let { (r, free) -> if (r == null) null else Cost.next(s.created, free, now) }
        return listOfNotNull(bar, price).minOrNull()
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

    /**
     * While parked. On Android 16 it is a Live Update, which Samsung shows in the Now Bar and the status bar: your
     * level, or the time left once you have set one, with a bar running down to it.
     */
    fun parked(c: Context, s: Spot): Notification {
        val now = System.currentTimeMillis(); val set = Prefs(c).load()
        val wall = s.garage.wall()
        val end = s.remindAt?.takeIf { it > now }
        val (price, free) = rate(c, s)
        val cost = Cost.now(now - s.created, price, free)?.let { if (it == 0.0) "Free so far" else "About ${Cost.text(it, set.currency)} so far" }
        val n = base(c, PARKED).setContentTitle(if (wall.isEmpty()) "Parked" else "Parked at $wall")
            .setContentText(listOfNotNull(s.remindAt?.let { "Ends at ${android.text.format.DateFormat.getTimeFormat(c).format(java.util.Date(it))}" }, cost, s.garage.notes.takeIf { it.isNotBlank() }, s.serial).take(2).joinToString("  ·  "))
            .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(true).setUsesChronometer(true)
            .setWhen(end ?: s.created).setChronometerCountDown(end != null)
            .setLargeIcon(Pictures.tile(c, s.garage.headline()?.second))
            .addAction(Notification.Action.Builder(null, "Way back", open(c)).build())
        if (Build.VERSION.SDK_INT >= 36) {
            if (end != null) {
                val whole = ((end - s.created) / 1000).toInt().coerceAtLeast(1); val gone = ((now - s.created) / 1000).toInt().coerceIn(0, whole)
                val late = (whole - (lead(c, s) / 1000).toInt()).coerceIn(1, whole)
                n.setStyle(bar(c, gone, late, whole - late))
            }
            // Without an end there is nothing to count down, and the level is what you want at a glance.
            else s.garage.headline()?.second?.takeIf { it.length <= 7 }?.let { n.setShortCriticalText(it) }
            live(n)
        } else if (end != null) n.setProgress(1000, ((now - s.created) * 1000 / (end - s.created).coerceAtLeast(1)).toInt().coerceIn(0, 1000), false)
        return n.build()
    }

    /** The app's arrow running along a line to the car. The last stretch is the time to walk back in. */
    @androidx.annotation.RequiresApi(36)
    private fun bar(c: Context, gone: Int, first: Int, last: Int): Notification.ProgressStyle {
        val red = Prefs(c).load().accent.argb.toInt()
        val parts = listOfNotNull(if (first > 0) Notification.ProgressStyle.Segment(first).setColor(0xFFB9B9C0.toInt()) else null, if (last > 0) Notification.ProgressStyle.Segment(last).setColor(red) else null)
        return Notification.ProgressStyle().setStyledByProgress(true).setProgress(gone).setProgressSegments(parts)
            .setProgressTrackerIcon(Pictures.arrow(c)).setProgressEndIcon(Pictures.car(c))
    }

    private fun live(n: Notification.Builder) = n.addExtras(android.os.Bundle().apply { putBoolean("android.requestPromotedOngoing", true)
        // One UI may ignore the request above from apps it has not listed. Other developers report this key gets past that.
        putBoolean("android.ongoingActivityNoti.automation", true) })

    fun fireReminder(c: Context, s: Spot) {
        channels(c)
        if (!allowed(c)) return
        val left = ((s.remindAt ?: 0) - System.currentTimeMillis() + 30_000) / 60_000
        val foot = walk(c, s)
        nm(c).notify(ID_REMINDER, base(c, REMINDER).setAutoCancel(true)
            .setContentTitle(if (left < 1) "Your parking has run out" else if (foot != null) "Leave now. Parking ends in $left min" else "Parking ends in $left min")
            .setContentText(listOfNotNull(foot?.let { "You were about $it min from the car" }, summary(s)).joinToString("  ·  ")).build())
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
            val w = whole.coerceAtLeast(1)
            n.setStyle(bar(c, gone.coerceIn(0, w), 0, w)).setLargeIcon(Pictures.tile(c, s.garage.headline()?.second))
            Regex("^[<~]?[0-9.,]+ ?k?(m|ft|mi)").find(title)?.value?.takeIf { it.length <= 7 }?.let { n.setShortCriticalText(it) }
            live(n)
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

    private fun redraw(c: Context) = PendingIntent.getBroadcast(c, 8, Intent(c, WatchReceiver::class.java).setAction(REDRAW), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun alarm(c: Context) = PendingIntent.getBroadcast(c, 0, Intent(c, WatchReceiver::class.java).setAction(REMIND), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

/** Fires the reminder, and puts both back after a restart or an update. */
class WatchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val active = Store(context).use { s -> s.all().firstOrNull { it.active } }
        when (intent.action) {
            Watch.DISMISS -> Watch.forgetCar(context)
            Watch.REMIND -> if (active?.remindAt != null) { Watch.fireReminder(context, active); Watch.sync(context, active, Prefs(context).load().parkedNotice) }
            Watch.REDRAW -> Watch.sync(context, active, Prefs(context).load().parkedNotice)
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                // The phone may have been off when the reminder was due. Late is better than never.
                if (active?.remindAt != null && active.remindAt < System.currentTimeMillis() && active.remindAt > System.currentTimeMillis() - 6 * 3_600_000L) Watch.fireReminder(context, active)
                Watch.sync(context, active, Prefs(context).load().parkedNotice)
            }
        }
    }
}
