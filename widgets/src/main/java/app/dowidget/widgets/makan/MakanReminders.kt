package app.dowidget.widgets.makan

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import app.dowidget.data.DoData
import app.dowidget.data.Profile
import app.dowidget.data.Settings
import app.dowidget.design.R
import app.dowidget.widgets.payung.kit.Meals
import app.dowidget.widgets.payung.kit.W5Colors
import app.dowidget.widgets.payung.kit.W5Fmt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar

/**
 * Meal reminder notifications (channel "makan").
 * schedule() sets one inexact, windowed alarm per meal time (AlarmManager.setWindow, 10 min window, no exact-alarm
 * permission); each alarm re-arms itself for the next day when it fires. schedule(context, emptyList()) cancels all.
 * Notification actions: "Udah" (ticks the meal, redraws the widget) and "Ingetin 15 mnt" (snooze).
 */
object MakanReminders {
    const val CHANNEL = "makan"

    internal const val ACTION_ALARM = "app.dowidget.makan.ALARM"     // daily alarm: notify, then re-arm for tomorrow
    internal const val ACTION_REMIND = "app.dowidget.makan.REMIND"   // snoozed: notify once
    internal const val ACTION_DONE = "app.dowidget.makan.DONE"
    internal const val ACTION_SNOOZE = "app.dowidget.makan.SNOOZE"
    internal const val EXTRA_INDEX = "meal_index"
    internal const val EXTRA_MINUTES = "meal_minutes"

    private const val MAX_SLOTS = 6
    private const val NOTIF_BASE = 4100
    private const val REQ_ALARM = 4200
    private const val REQ_REMIND = 4300
    private const val REQ_DONE = 4400
    private const val REQ_SNOOZE = 4500
    private const val REQ_OPEN = 4600
    private const val WINDOW_MS = 10 * 60_000L
    private const val SNOOZE_MS = 15 * 60_000L

    fun createChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(CHANNEL, "Pengingat makan", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Jam makan dari widget Pengingat Makan"
        }
        nm.createNotificationChannel(ch)
    }

    /** Arms one daily reminder per "HH:mm" time (index = meal index). Replaces earlier alarms; empty list cancels all. */
    fun schedule(context: Context, times: List<String>) {
        val app = context.applicationContext
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        for (i in 0 until MAX_SLOTS) {
            am.cancel(alarmIntent(app, ACTION_ALARM, i, 0, REQ_ALARM))
        }
        times.take(MAX_SLOTS).forEachIndexed { i, t ->
            val minutes = W5Fmt.minutesOf(t) ?: return@forEachIndexed
            arm(app, am, i, minutes)
        }
    }

    /** Posts one reminder now (Setelan "Tes notifikasi"), for the next meal. */
    fun showTest(context: Context) {
        val app = context.applicationContext
        createChannel(app)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val settings = readSettings(app) ?: Settings()
            val profile = readProfile(app) ?: Profile()
            val slots = Meals.slots(settings.mealTimes)
            val state = Meals.state(settings.mealTimes, listOf(), System.currentTimeMillis())
            val slot = state.next ?: slots.first()
            post(app, slot.index, slot.minutes, profile.nickname)
        }
    }

    /** Removes a shown reminder (used when the meal is ticked from the widget). */
    fun dismiss(context: Context, index: Int) {
        NotificationManagerCompat.from(context).cancel(NOTIF_BASE + index)
    }

    // ------------------------------------------------------------------ internals

    internal fun arm(context: Context, am: AlarmManager, index: Int, minutes: Int) {
        val now = System.currentTimeMillis()
        val c = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, minutes / 60)
            set(Calendar.MINUTE, minutes % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (c.timeInMillis <= now + 30_000L) c.add(Calendar.DAY_OF_YEAR, 1)
        am.setWindow(AlarmManager.RTC_WAKEUP, c.timeInMillis, WINDOW_MS, alarmIntent(context, ACTION_ALARM, index, minutes, REQ_ALARM))
    }

    internal fun snooze(context: Context, index: Int, minutes: Int) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val at = System.currentTimeMillis() + SNOOZE_MS
        am.setWindow(AlarmManager.RTC_WAKEUP, at, WINDOW_MS, alarmIntent(context, ACTION_REMIND, index, minutes, REQ_REMIND))
    }

    private fun alarmIntent(context: Context, action: String, index: Int, minutes: Int, base: Int): PendingIntent {
        val i = Intent(context, MakanAlarmReceiver::class.java)
            .setAction(action)
            .putExtra(EXTRA_INDEX, index)
            .putExtra(EXTRA_MINUTES, minutes)
        return PendingIntent.getBroadcast(context, base + index, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    internal suspend fun readSettings(context: Context): Settings? =
        try { withTimeoutOrNull(3_000) { DoData.get(context).stores.settings.first() } } catch (e: Exception) { null }

    internal suspend fun readProfile(context: Context): Profile? =
        try { withTimeoutOrNull(3_000) { DoData.get(context).stores.profile.first() } } catch (e: Exception) { null }

    internal suspend fun mealDone(context: Context, index: Int): Boolean =
        try {
            withTimeoutOrNull(3_000) { DoData.get(context).snapshots.current().mealsDoneToday.getOrNull(index) } ?: false
        } catch (e: Exception) { false }

    private fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, "android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Builds and posts the reminder. Skips silently without notification permission. */
    @SuppressLint("MissingPermission")
    internal fun post(context: Context, index: Int, minutes: Int, nickname: String) {
        if (!canNotify(context)) return
        val nick = nickname.ifBlank { "kamu" }
        val meal = Meals.name(minutes).lowercase()
        val title = "$nick, $meal dulu"
        val text = "Udah jam ${W5Fmt.hm(minutes)}. Jangan di-skip ya."

        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("dowidget.open", "makan")
        }
        val openPi = open?.let {
            PendingIntent.getActivity(context, REQ_OPEN + index, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val donePi = PendingIntent.getBroadcast(
            context, REQ_DONE + index,
            Intent(context, MakanAlarmReceiver::class.java).setAction(ACTION_DONE).putExtra(EXTRA_INDEX, index).putExtra(EXTRA_MINUTES, minutes),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val snoozePi = PendingIntent.getBroadcast(
            context, REQ_SNOOZE + index,
            Intent(context, MakanAlarmReceiver::class.java).setAction(ACTION_SNOOZE).putExtra(EXTRA_INDEX, index).putExtra(EXTRA_MINUTES, minutes),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ph_bowl_food)
            .setColor(W5Colors.Makan.accent.toArgb())
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .addAction(R.drawable.ph_check, "Udah", donePi)
            .addAction(R.drawable.ph_clock, "Ingetin 15 mnt", snoozePi)
        if (openPi != null) n.setContentIntent(openPi)
        try {
            NotificationManagerCompat.from(context).notify(NOTIF_BASE + index, n.build())
        } catch (e: SecurityException) {
            // permission revoked between the check and the post: skip silently
        }
    }
}

/** Alarm, snooze and notification-action handler. Not exported: only our own PendingIntents reach it. */
class MakanAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val index = intent.getIntExtra(MakanReminders.EXTRA_INDEX, -1)
        if (index < 0) return
        val minutes = intent.getIntExtra(MakanReminders.EXTRA_MINUTES, -1)
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    MakanReminders.ACTION_ALARM -> onAlarm(app, index, minutes, rearm = true)
                    MakanReminders.ACTION_REMIND -> onAlarm(app, index, minutes, rearm = false)
                    MakanReminders.ACTION_DONE -> {
                        MakanReminders.dismiss(app, index)
                        try { DoData.get(app).stores.markMeal(index, true) } catch (e: Exception) { }
                        try { MakanWidget().updateAll(app) } catch (e: Exception) { }
                    }
                    MakanReminders.ACTION_SNOOZE -> {
                        MakanReminders.dismiss(app, index)
                        if (minutes >= 0) MakanReminders.snooze(app, index, minutes)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun onAlarm(context: Context, index: Int, minutesExtra: Int, rearm: Boolean) {
        val settings = MakanReminders.readSettings(context)
        if (settings != null && !settings.notifyMeals) return          // turned off: no notification, no re-arm
        val minutes = settings?.mealTimes?.getOrNull(index)?.let { W5Fmt.minutesOf(it) } ?: minutesExtra
        if (minutes < 0) return
        if (rearm) {
            val am = context.getSystemService(AlarmManager::class.java)
            if (am != null) MakanReminders.arm(context, am, index, minutes)
        }
        if (MakanReminders.mealDone(context, index)) return            // already ticked today
        val nick = MakanReminders.readProfile(context)?.nickname ?: "kamu"
        MakanReminders.createChannel(context)
        MakanReminders.post(context, index, minutes, nick)
    }
}

/** Re-arms the reminders after a reboot, an app update or a clock / time zone change. */
class MakanBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> Unit
            else -> return
        }
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val settings = MakanReminders.readSettings(app) ?: Settings()
                MakanReminders.schedule(app, if (settings.notifyMeals) settings.mealTimes else emptyList())
            } finally {
                pending.finish()
            }
        }
    }
}
