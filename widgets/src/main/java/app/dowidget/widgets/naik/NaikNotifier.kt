package app.dowidget.widgets.naik

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.dowidget.data.Departure
import app.dowidget.data.TripStop
import app.dowidget.data.watch.WatchHooks
import app.dowidget.widgets.R
import app.dowidget.widgets.krl.KrlFmt
import app.dowidget.widgets.krl.openAppIntent
import app.dowidget.design.R as DR

/**
 * Mode Naik: an ongoing notification that follows a KRL trip stop by stop.
 *
 * - Android 16+: a promoted Live Update. ProgressStyle with one segment in the line color, a point per
 *   station in between, a train as the tracker, and the minutes left as the status-bar chip text.
 * - Below 16: a plain ongoing notification with a progress bar and a countdown chronometer.
 * - Updates come from inexact alarms (setAndAllowWhileIdle at each station, a non-wakeup tick each minute
 *   for the chip). No location, no foreground service: the timetable drives everything.
 * - One stop before the destination a separate "Siap-siap turun" heads-up pops once (its own high channel,
 *   vibration, no sound), because the trip channel itself is quiet.
 */
object NaikNotifier {
    const val CHANNEL = "naik"
    const val CHANNEL_ALERT = "naik_turun"

    internal const val ACTION_TICK = "app.dowidget.widgets.action.NAIK_TICK"
    internal const val ACTION_STOP = "app.dowidget.widgets.action.NAIK_STOP"

    private const val ID_TRIP = 7101
    private const val ID_ALERT = 7102
    private const val REQ_TICK = 7201
    private const val REQ_STOP = 7202
    private const val REQ_OPEN = 7203
    private const val PREFS = "dowidget_naik"
    private const val DEMO_STEP_MS = 10_000L
    private const val DEMO_FRAME_MS = 2_000L

    private val handler: Handler by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var demoFrame: Runnable? = null

    fun createChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val trip = NotificationChannel(CHANNEL, context.getString(R.string.naik_channel_name), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = context.getString(R.string.naik_channel_desc)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        val alert = NotificationChannel(CHANNEL_ALERT, context.getString(R.string.naik_alert_channel_name), NotificationManager.IMPORTANCE_HIGH).apply {
            description = context.getString(R.string.naik_alert_channel_desc)
            setSound(null, null)
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 180L, 120L, 180L)
            setShowBadge(false)
        }
        nm.createNotificationChannels(listOf(trip, alert))
    }

    /** Follow [departure] along [stops] (origin first, destination last, times from the timetable). */
    fun start(context: Context, departure: Departure, stops: List<TripStop>) {
        val app = context.applicationContext
        if (stops.size < 2) return
        stopDemoFrames()
        save(app, Trip(departure.line, departure.lineColor, departure.platform, stops, demo = false, alerted = false))
        createChannel(app)
        render(app)
        WatchHooks.onNaikStart?.invoke(app, departure, stops)
    }

    /** A fast fake trip Kranji to Sudirman, 10 s per station, to try Mode Naik from Setelan. */
    fun startDemo(context: Context) {
        val app = context.applicationContext
        val t0 = System.currentTimeMillis() + 5_000L
        val names = listOf("Kranji", "Cakung", "Jatinegara", "Manggarai", "Sudirman")
        val stops = names.mapIndexed { i, n -> TripStop(n, t0 + i * DEMO_STEP_MS) }
        save(app, Trip("Cikarang Line", 0xFF25B8EBL, "2", stops, demo = true, alerted = false))
        createChannel(app)
        cancelAlarm(app)
        render(app)
    }

    fun stop(context: Context) {
        val app = context.applicationContext
        stopDemoFrames()
        cancelAlarm(app)
        app.getSystemService(NotificationManager::class.java)?.let {
            it.cancel(ID_TRIP)
            it.cancel(ID_ALERT)
        }
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        WatchHooks.onNaikStop?.invoke(app)
    }

    // ------------------------------------------------------------ render

    /** Draw the trip as it stands now and schedule the next update. Safe to call any time. */
    internal fun render(context: Context) {
        val trip = load(context) ?: return
        val now = System.currentTimeMillis()
        val stops = trip.stops
        val n = stops.size
        val origin = stops.first()
        val dest = stops.last()

        if (now >= dest.atMillis) {
            arrived(context, trip)
            return
        }

        val passed = stops.indexOfLast { it.atMillis <= now } // -1 = still waiting at the origin
        val waiting = passed < 0
        val nextIdx = (passed + 1).coerceAtMost(n - 1)
        val totalSec = ((dest.atMillis - origin.atMillis) / 1000L).toInt().coerceAtLeast(1)
        val progressSec = ((now - origin.atMillis) / 1000L).toInt().coerceIn(0, totalSec)
        val target = if (waiting) origin.atMillis else dest.atMillis
        val minutes = KrlFmt.minutesLeft(target - now)
        val chip = "$minutes mnt"
        val title = "Ke ${dest.stationName}"
        val text = when {
            waiting -> "Berangkat ${KrlFmt.clock(origin.atMillis)}" + (trip.platform?.let { " \u00B7 Peron $it" } ?: "")
            nextIdx == n - 1 -> "Berikut ${dest.stationName}, siap-siap turun"
            else -> "Berikut ${stops[nextIdx].stationName} \u00B7 ${n - 1 - passed} stasiun lagi"
        }

        val notification = if (Build.VERSION.SDK_INT >= 36) {
            buildLive(context, trip, title, text, chip, totalSec, progressSec, target)
        } else {
            buildCompat(context, trip, title, text, totalSec, progressSec, target)
        }
        post(context, ID_TRIP, notification)

        if (!waiting && passed >= n - 2 && !trip.alerted) {
            post(context, ID_ALERT, buildAlert(context, trip))
            save(context, trip.copy(alerted = true))
        }

        scheduleNext(context, trip, now)
    }

    @RequiresApi(36)
    private fun buildLive(
        context: Context, trip: Trip, title: String, text: String, chip: String,
        totalSec: Int, progressSec: Int, target: Long,
    ): Notification {
        val color = trip.lineColor.toInt()
        val t0 = trip.stops.first().atMillis
        val pointColor = darker(color)
        val points = trip.stops.drop(1).dropLast(1).map { s ->
            val at = ((s.atMillis - t0) / 1000L).toInt().coerceIn(1, (totalSec - 1).coerceAtLeast(1))
            Notification.ProgressStyle.Point(at).setColor(pointColor)
        }
        val style = Notification.ProgressStyle()
            .setProgressSegments(listOf(Notification.ProgressStyle.Segment(totalSec).setColor(color)))
            .setProgressPoints(points)
            .setProgress(progressSec)
            .setProgressTrackerIcon(Icon.createWithResource(context, R.drawable.naik_tracker))
        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(context, DR.drawable.ph_x), "Berhenti", stopIntent(context),
        ).build()
        return Notification.Builder(context, CHANNEL)
            .setSmallIcon(DR.drawable.ph_train)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(trip.line)
            .setColor(color)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setContentIntent(openIntent(context))
            .setWhen(target)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setStyle(style)
            .setShortCriticalText(chip)
            .addAction(stopAction)
            // Notification.EXTRA_REQUEST_PROMOTED_ONGOING: ask the system to show this as a Live Update.
            .addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
            .build()
    }

    private fun buildCompat(
        context: Context, trip: Trip, title: String, text: String,
        totalSec: Int, progressSec: Int, target: Long,
    ): Notification =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(DR.drawable.ph_train)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(trip.line)
            .setColor(trip.lineColor.toInt())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(openIntent(context))
            .setProgress(totalSec, progressSec, false)
            .setWhen(target)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .addAction(DR.drawable.ph_x, "Berhenti", stopIntent(context))
            .build()

    private fun buildAlert(context: Context, trip: Trip): Notification {
        val dest = trip.stops.last().stationName
        return NotificationCompat.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(DR.drawable.ph_bell_ringing)
            .setContentTitle("Siap-siap turun")
            .setContentText("Berikut $dest. Cek barang, ke pintu.")
            .setColor(trip.lineColor.toInt())
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setTimeoutAfter(3 * 60_000L)
            .setContentIntent(openIntent(context))
            .build()
    }

    private fun arrived(context: Context, trip: Trip) {
        stopDemoFrames()
        cancelAlarm(context)
        val nm = context.getSystemService(NotificationManager::class.java)
        nm?.cancel(ID_ALERT)
        val done = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(DR.drawable.ph_check_circle)
            .setContentTitle("Sampai di ${trip.stops.last().stationName}")
            .setContentText("Hati-hati di jalan")
            .setColor(trip.lineColor.toInt())
            .setSilent(true)
            .setAutoCancel(true)
            .setTimeoutAfter(60_000L)
            .setContentIntent(openIntent(context))
            .build()
        post(context, ID_TRIP, done)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    // ------------------------------------------------------------ scheduling

    private fun scheduleNext(context: Context, trip: Trip, now: Long) {
        if (trip.demo) {
            val frame = demoFrame ?: Runnable { render(context.applicationContext) }.also { demoFrame = it }
            handler.removeCallbacks(frame)
            handler.postDelayed(frame, DEMO_FRAME_MS)
            return
        }
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val nextStop = trip.stops.asSequence().map { it.atMillis }.filter { it > now }.minOrNull() ?: return
        val minuteTick = now + 60_000L
        try {
            if (nextStop <= minuteTick) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextStop + 500L, tickIntent(context))
            } else {
                // The chip minutes only matter while the screen is on: a non-wakeup tick is enough.
                am.set(AlarmManager.RTC, minuteTick, tickIntent(context))
            }
        } catch (e: Exception) {
            // Alarm quota reached: the countdown chronometer in the notification keeps running anyway.
        }
    }

    private fun cancelAlarm(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(tickIntent(context))
    }

    private fun stopDemoFrames() {
        demoFrame?.let { handler.removeCallbacks(it) }
    }

    private fun tickIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, REQ_TICK,
            Intent(context, NaikReceiver::class.java).setAction(ACTION_TICK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun stopIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, REQ_STOP,
            Intent(context, NaikReceiver::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun openIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, REQ_OPEN, openAppIntent(context, "naik"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    // ------------------------------------------------------------ posting

    private fun post(context: Context, id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, "android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
        ) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        context.getSystemService(NotificationManager::class.java)?.notify(id, notification)
    }

    private fun darker(color: Int): Int {
        val a = color ushr 24 and 0xFF
        val r = ((color shr 16 and 0xFF) * 0.6f).toInt()
        val g = ((color shr 8 and 0xFF) * 0.6f).toInt()
        val b = ((color and 0xFF) * 0.6f).toInt()
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    // ------------------------------------------------------------ state

    private data class Trip(
        val line: String,
        val lineColor: Long,
        val platform: String?,
        val stops: List<TripStop>,
        val demo: Boolean,
        val alerted: Boolean,
    )

    private fun save(context: Context, trip: Trip) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("line", trip.line)
            .putLong("color", trip.lineColor)
            .putString("platform", trip.platform)
            .putString("names", trip.stops.joinToString("\n") { it.stationName.replace('\n', ' ') })
            .putString("times", trip.stops.joinToString(",") { it.atMillis.toString() })
            .putBoolean("demo", trip.demo)
            .putBoolean("alerted", trip.alerted)
            .apply()
    }

    private fun load(context: Context): Trip? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val names = p.getString("names", null)?.split("\n") ?: return null
        val times = p.getString("times", null)?.split(",")?.mapNotNull { it.toLongOrNull() } ?: return null
        if (names.size != times.size || names.size < 2) return null
        return Trip(
            line = p.getString("line", null) ?: "KRL",
            lineColor = p.getLong("color", 0xFF0B78BDL),
            platform = p.getString("platform", null),
            stops = names.zip(times) { n, t -> TripStop(n, t) },
            demo = p.getBoolean("demo", false),
            alerted = p.getBoolean("alerted", false),
        )
    }
}

/** Alarm and "Berhenti" target for Mode Naik. Not exported. */
class NaikReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            NaikNotifier.ACTION_STOP -> NaikNotifier.stop(context)
            else -> NaikNotifier.render(context.applicationContext)
        }
    }
}
