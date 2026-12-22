package app.dowidget.wear.naik

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import app.dowidget.data.watch.WatchCodec
import app.dowidget.data.watch.WatchNaik
import app.dowidget.wear.R
import app.dowidget.wear.core.WatchModel
import app.dowidget.wear.ui.MainActivity

/**
 * Mode Naik on the watch. The phone sends the trip once ([WatchNaik]); from then on the watch runs on its
 * own clock, so the buzz still comes if Bluetooth drops on the train:
 *
 * - active: an exact alarm at [WatchNaik.alertAt] (arrival at the stop before the destination), an ongoing
 *   activity "Turun di Sudirman · 3 stasiun lagi", and an inexact alarm a few minutes after arrival that
 *   tidies everything up.
 * - inactive / null / long past: cancel all.
 *
 * At the alarm [NaikReceiver] calls [fire]: 3 long strong pulses and the full-screen [NaikAlertActivity].
 */
object NaikScheduler {
    private const val TAG = "DoWidgetNaik"
    private const val MIN = 60_000L

    const val ACTION_ALERT = "app.dowidget.wear.action.NAIK_ALERT"
    const val ACTION_END = "app.dowidget.wear.action.NAIK_END"
    const val EXTRA_STATION = "app.dowidget.wear.extra.STATION"
    const val EXTRA_DEMO = "app.dowidget.wear.extra.DEMO"
    const val EXTRA_ALERT_AT = "app.dowidget.wear.extra.ALERT_AT"

    internal const val CHANNEL_TRIP = "naik_trip"
    internal const val CHANNEL_ALERT = "naik_alert"
    internal const val ID_TRIP = 4201
    internal const val ID_ALERT = 4202

    private const val REQ_ALERT = 4301
    private const val REQ_END = 4302
    private const val REQ_DEMO = 4303
    private const val REQ_OPEN = 4304
    private const val REQ_FULL = 4305

    private const val PREFS = "dowidget_watch_naik"
    private const val KEY_NAIK = "naik"
    private const val KEY_FIRED = "fired_at"

    /** Demo buzz delay for "Coba getar". */
    const val DEMO_DELAY_MS = 5_000L

    // ------------------------------------------------------------------------------------------ public

    /** Called by W2's PhoneListenerService on every NAIK data change, and by [NaikBootReceiver]. */
    fun apply(context: Context, naik: WatchNaik?) {
        val app = context.applicationContext
        try {
            applyInner(app, naik)
        } catch (t: Throwable) {
            Log.w(TAG, "apply failed", t)
        }
    }

    /** "Coba getar": run the real alert path (alarm -> receiver -> buzz + full screen) in 5 s. */
    fun demo(context: Context, station: String?) {
        val app = context.applicationContext
        try {
            createChannels(app)
            val name = station?.takeIf { it.isNotBlank() } ?: "Sudirman"
            setExact(app, System.currentTimeMillis() + DEMO_DELAY_MS, alertIntent(app, REQ_DEMO, name, demo = true, alertAt = 0L))
        } catch (t: Throwable) {
            Log.w(TAG, "demo failed", t)
        }
    }

    /** Cancel alarms, the ongoing activity and the alert; forget the trip. */
    fun cancel(context: Context) {
        val app = context.applicationContext
        try {
            val am = app.getSystemService(AlarmManager::class.java)
            am?.cancel(alertIntent(app, REQ_ALERT, "", demo = false, alertAt = 0L))
            am?.cancel(endIntent(app))
            NotificationManagerCompat.from(app).cancel(ID_TRIP)
            prefs(app).edit().remove(KEY_NAIK).apply()
        } catch (t: Throwable) {
            Log.w(TAG, "cancel failed", t)
        }
    }

    /** The trip last applied while active (survives reboot; [NaikBootReceiver] re-applies it). */
    fun saved(context: Context): WatchNaik? =
        WatchCodec.decodeNaik(prefs(context.applicationContext).getString(KEY_NAIK, null))

    // ------------------------------------------------------------------------------------------ apply

    private fun applyInner(app: Context, naik: WatchNaik?) {
        val now = System.currentTimeMillis()
        if (naik == null || !naik.active) {
            cancel(app)
            return
        }
        val end = endOf(naik)
        if (end + 3 * MIN < now) {
            cancel(app)
            return
        }
        val p = prefs(app)
        p.edit().putString(KEY_NAIK, WatchCodec.encode(naik)).apply()
        createChannels(app)

        val station = stationOf(naik)
        val fired = p.getLong(KEY_FIRED, 0L)
        if (naik.alertAt > now) {
            setExact(app, naik.alertAt, alertIntent(app, REQ_ALERT, station, demo = false, alertAt = naik.alertAt))
        } else if (naik.alertAt > 0L && fired != naik.alertAt && end > now) {
            // The phone told us late (the buzz time has passed but the train is not in yet): buzz now.
            fire(app, station, demo = false, alertAt = naik.alertAt)
        }
        setInexact(app, end + 3 * MIN, endIntent(app))
        showOngoing(app, naik, now)
    }

    private fun endOf(naik: WatchNaik): Long = when {
        naik.arriveAt > 0L -> naik.arriveAt
        naik.stops.isNotEmpty() -> naik.stops.last().at
        else -> naik.alertAt + 3 * MIN
    }

    private fun stationOf(naik: WatchNaik): String =
        naik.toName.ifBlank { naik.stops.lastOrNull()?.name.orEmpty() }

    /** "Turun di Sudirman · 3 stasiun lagi" (stops still ahead, the destination included). */
    internal fun tripText(naik: WatchNaik, now: Long, alerted: Boolean): String {
        val to = stationOf(naik).ifBlank { "tujuan" }
        val ahead = naik.stops.count { it.at > now }
        val tail = when {
            alerted || ahead == 1 -> "berikutnya"
            ahead > 1 -> "$ahead stasiun lagi"
            naik.stops.isEmpty() && naik.arriveAt > now -> "tiba ${WatchModel.clock(naik.arriveAt)}"
            else -> "udah sampai"
        }
        return "Turun di $to \u00B7 $tail"
    }

    // ------------------------------------------------------------------------------------------ alert

    /** The buzz: 3 long strong pulses, then the full-screen alert. [demo] leaves the real trip alone. */
    internal fun fire(context: Context, station: String, demo: Boolean, alertAt: Long) {
        val app = context.applicationContext
        val name = station.ifBlank { app.getString(R.string.naik_station_fallback) }
        vibrate(app)
        try {
            createChannels(app)
            val full = alertActivityIntent(app, name, demo)
            val pi = PendingIntent.getActivity(
                app, REQ_FULL, full, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(app, CHANNEL_ALERT)
                .setSmallIcon(R.drawable.naik_exit)
                .setContentTitle(app.getString(R.string.naik_alert_title))
                .setContentText(name)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setFullScreenIntent(pi, true)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setTimeoutAfter(10 * MIN)
                .build()
            notify(app, ID_ALERT, n)
        } catch (t: Throwable) {
            Log.w(TAG, "alert notification failed", t)
        }
        // If the app is on screen (the demo button) the system lets us open the alert directly.
        try {
            app.startActivity(alertActivityIntent(app, name, demo))
        } catch (t: Throwable) {
            Log.i(TAG, "direct alert start not allowed; full-screen intent covers it", t)
        }
        if (!demo) {
            prefs(app).edit().putLong(KEY_FIRED, alertAt).apply()
            saved(app)?.let { trip -> showOngoing(app, trip, System.currentTimeMillis(), alerted = true) }
        }
    }

    /** Stop the buzz and remove the alert notification ("Oke"). */
    internal fun dismissAlert(context: Context) {
        val app = context.applicationContext
        try {
            vibrator(app)?.cancel()
        } catch (t: Throwable) {
            Log.w(TAG, "vibrator cancel failed", t)
        }
        NotificationManagerCompat.from(app).cancel(ID_ALERT)
    }

    private fun alertActivityIntent(app: Context, station: String, demo: Boolean): Intent =
        Intent(app, NaikAlertActivity::class.java)
            .putExtra(EXTRA_STATION, station)
            .putExtra(EXTRA_DEMO, demo)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_USER_ACTION,
            )

    private fun vibrator(app: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) {
            app.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            app.getSystemService(Vibrator::class.java)
        }

    private fun vibrate(app: Context) {
        try {
            val v = vibrator(app) ?: return
            if (!v.hasVibrator()) return
            val timings = longArrayOf(0L, 650L, 250L, 650L, 250L, 650L)
            val effect = if (v.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(timings, intArrayOf(0, 255, 0, 255, 0, 255), -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }
            if (Build.VERSION.SDK_INT >= 33) {
                v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            }
        } catch (t: Throwable) {
            Log.w(TAG, "vibrate failed", t)
        }
    }

    // ------------------------------------------------------------------------------------------ ongoing

    private fun showOngoing(app: Context, naik: WatchNaik, now: Long, alerted: Boolean = false) {
        if (!canNotify(app)) return
        try {
            val text = tripText(naik, now, alerted)
            val open = PendingIntent.getActivity(
                app, REQ_OPEN,
                Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val builder = NotificationCompat.Builder(app, CHANNEL_TRIP)
                .setSmallIcon(R.drawable.naik_exit)
                .setContentTitle(app.getString(R.string.naik_channel_trip))
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
                .setContentIntent(open)
            val status = Status.Builder()
                .addTemplate("#text#")
                .addPart("text", Status.TextPart(text))
                .build()
            OngoingActivity.Builder(app, ID_TRIP, builder)
                .setStaticIcon(R.drawable.naik_exit)
                .setTouchIntent(open)
                .setStatus(status)
                .build()
                .apply(app)
            notify(app, ID_TRIP, builder.build())
        } catch (t: Throwable) {
            Log.w(TAG, "ongoing failed", t)
        }
    }

    // ------------------------------------------------------------------------------------------ plumbing

    private fun prefs(app: Context) = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun canNotify(app: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(app).areNotificationsEnabled()
    }

    private fun notify(app: Context, id: Int, n: android.app.Notification) {
        if (!canNotify(app)) return
        try {
            app.getSystemService(NotificationManager::class.java)?.notify(id, n)
        } catch (e: SecurityException) {
            Log.w(TAG, "notify refused", e)
        }
    }

    private fun createChannels(app: Context) {
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        val trip = NotificationChannel(CHANNEL_TRIP, app.getString(R.string.naik_channel_trip), NotificationManager.IMPORTANCE_LOW).apply {
            description = app.getString(R.string.naik_channel_trip_desc)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        // The buzz itself is ours (3 long pulses); the channel only needs to be loud enough for full screen.
        val alert = NotificationChannel(CHANNEL_ALERT, app.getString(R.string.naik_channel_alert), NotificationManager.IMPORTANCE_HIGH).apply {
            description = app.getString(R.string.naik_channel_alert_desc)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        nm.createNotificationChannels(listOf(trip, alert))
    }

    private fun alertIntent(app: Context, req: Int, station: String, demo: Boolean, alertAt: Long): PendingIntent =
        PendingIntent.getBroadcast(
            app, req,
            Intent(app, NaikReceiver::class.java)
                .setAction(ACTION_ALERT)
                .putExtra(EXTRA_STATION, station)
                .putExtra(EXTRA_DEMO, demo)
                .putExtra(EXTRA_ALERT_AT, alertAt),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun endIntent(app: Context): PendingIntent =
        PendingIntent.getBroadcast(
            app, REQ_END,
            Intent(app, NaikReceiver::class.java).setAction(ACTION_END),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun setExact(app: Context, at: Long, pi: PendingIntent) {
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        var exact = true
        if (Build.VERSION.SDK_INT >= 31) {
            exact = am.canScheduleExactAlarms()
        }
        try {
            if (exact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun setInexact(app: Context, at: Long, pi: PendingIntent) {
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }
}
