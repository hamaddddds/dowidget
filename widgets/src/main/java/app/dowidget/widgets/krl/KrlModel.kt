package app.dowidget.widgets.krl

import android.content.Context
import android.content.Intent
import app.dowidget.data.Departure
import app.dowidget.data.DoData
import app.dowidget.data.Samples
import app.dowidget.data.Settings
import app.dowidget.data.WidgetSnapshot
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.flow.firstOrNull
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.roundToInt

/** Formatting shared by the KRL widget, its preview, Tumpuk and Mode Naik. KRL runs on Jakarta time. */
internal object KrlFmt {
    val Zone: TimeZone = TimeZone.getTimeZone("Asia/Jakarta")
    val Id: Locale = Locale.forLanguageTag("id-ID")

    /** "06.12" (Indonesian clock style). */
    fun clock(millis: Long): String {
        val f = SimpleDateFormat("HH.mm", Id)
        f.timeZone = Zone
        return f.format(Date(millis))
    }

    fun hour(millis: Long): Int {
        val c = Calendar.getInstance(Zone)
        c.timeInMillis = millis
        return c.get(Calendar.HOUR_OF_DAY)
    }

    fun sameDay(a: Long, b: Long): Boolean {
        val ca = Calendar.getInstance(Zone).apply { timeInMillis = a }
        val cb = Calendar.getInstance(Zone).apply { timeInMillis = b }
        return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) && ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
    }

    /** "Rp27.500". */
    fun rupiah(n: Int): String = "Rp" + String.format(Id, "%,d", n)

    /** "Pagi, ham" by Jakarta hour; no name when the nickname is blank. */
    fun greeting(now: Long, nickname: String): String {
        val h = hour(now)
        val word = when {
            h < 4 -> "Malam"
            h < 11 -> "Pagi"
            h < 15 -> "Siang"
            h < 18 -> "Sore"
            else -> "Malam"
        }
        val nick = nickname.trim()
        return if (nick.isEmpty()) word else "$word, $nick"
    }

    fun densityWord(level: Int): String = when (level.coerceIn(0, 3)) {
        0 -> "Sepi"
        1 -> "Lega"
        2 -> "Ramai"
        else -> "Padat"
    }

    /** Whole minutes left, rounded up so a train never reads "0" while it is still there. */
    fun minutesLeft(ms: Long): Int = if (ms <= 0) 0 else ((ms + 59_999L) / 60_000L).toInt()

    /** Short minutes for rows: "6m", "1j+" past 99. */
    fun minutesShort(ms: Long): String {
        val m = minutesLeft(ms)
        return if (m < 100) "${m}m" else "1j+"
    }

    /** Same text a countdown Chronometer shows: "05:32", "1:05:32", "−00:05". */
    fun chrono(ms: Long): String {
        val neg = ms < 0
        val total = abs(ms) / 1000L
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        val body = if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%02d:%02d", m, s)
        return if (neg) "\u2212$body" else body
    }

    /** "Pintu B" -> "B". */
    fun door(exitHint: String?): String? {
        val t = exitHint?.trim().orEmpty()
        if (t.isEmpty()) return null
        return t.removePrefix("Pintu").removePrefix("pintu").trim().ifEmpty { t }
    }
}

internal enum class KrlMode { Countdown, Later, Done, NoData }

internal class KrlNode(val name: String, val atMillis: Long)

/** Everything the KRL layouts show, computed once from a snapshot and "now". Shared by Glance and the Compose preview. */
internal class KrlUi(
    val fromName: String,
    val toName: String,
    val toCode: String,
    val mode: KrlMode,
    val next: Departure?,
    /** Up to 3 departures after [next]. */
    val later: List<Departure>,
    val msLeft: Long,
    /** 0..1, how far the wait for [next] has gone. */
    val fill: Float,
    val time: String,
    val platform: String?,
    val car: Int?,
    val door: String?,
    val fare: Int?,
    val balance: Int?,
    val tripsLeft: Int?,
    val density: Int?,
    val lastTrain: String?,
    val nodes: List<KrlNode>,
    /** Train position in node-index space, 0 = at the first node. */
    val trainPos: Float,
    val greeting: String,
    val nickname: String,
    /** "Besok"/"Nanti" for a train more than three hours away. */
    val laterDayWord: String,
    /**
     * The snapshot ran out of trains while the service still runs today (or the day rolled over with nothing
     * upcoming). [mode] is [KrlMode.NoData] then and [caption] says "Jadwal lama"; the ticker has asked for a refresh.
     */
    val stale: Boolean = false,
    /**
     * No departure left on today's service day (03:00..03:00 Jakarta). [mode] is [KrlMode.Done] then
     * ([next] null, [later] empty), even when tomorrow's first train is known: see [firstTomorrow].
     */
    val noMoreToday: Boolean = false,
    /** First train of the next service day, when the data has it (only set with [noMoreToday]). */
    val firstTomorrow: Departure? = null,
    /** [firstTomorrow] as "05.12". */
    val firstTomorrowTime: String? = null,
    /** The ticker should ask DoSync for fresh data (stale, day rolled over, or departures running low). Layouts ignore it. */
    val needsRefresh: Boolean = false,
) {
    /** Text for the hero slot when it is not a live countdown. */
    val heroText: String
        get() = when (mode) {
            KrlMode.Countdown -> KrlFmt.chrono(msLeft)
            KrlMode.Later -> time
            KrlMode.Done -> "Habis"
            KrlMode.NoData -> "\u2013"
        }

    val platformShort: String get() = platform?.let { "P$it" } ?: ""
    val platformLong: String get() = platform?.let { "Peron $it" } ?: "Peron \u2013"

    /** "06.12 · P2" under the hero in small sizes. */
    val caption: String
        get() = when (mode) {
            KrlMode.Countdown -> if (platform != null) "$time \u00B7 P$platform" else time
            KrlMode.Later -> if (platform != null) "$laterDayWord \u00B7 P$platform" else laterDayWord
            KrlMode.Done -> firstTomorrowTime?.let { "Besok $it" } ?: "Besok lagi"
            KrlMode.NoData -> if (stale) "Jadwal lama" else "Buka DoWidget"
        }

    val carText: String
        get() = when {
            car != null && door != null -> "Gerbong $car \u00B7 $door"
            car != null -> "Gerbong $car"
            else -> "Gerbong \u2013"
        }

    val carShort: String
        get() = when {
            car != null && door != null -> "$car \u00B7 $door"
            car != null -> "$car"
            else -> "\u2013"
        }
}

private const val LIVE_WINDOW_MS = 3 * 60 * 60 * 1000L

/** A KRL service day runs 03:00 to 03:00 Jakarta: a train at 00:20 still belongs to the day before. */
private const val SERVICE_DAY_SHIFT_MS = 3 * 60 * 60 * 1000L

/**
 * Fewer upcoming trains today than this, the list not reaching the last train, and data older than
 * [LOW_DATA_AGE_MS]: ask for fresh data (the stored fallback snapshot only holds a few departures).
 */
private const val LOW_DATA_COUNT = 3
private const val LOW_DATA_AGE_MS = 10 * 60_000L

/** A sortable key (year * 400 + day of year) of the Jakarta service day [millis] falls in. Pure JVM, no Android. */
internal fun krlServiceDay(millis: Long): Long {
    val c = Calendar.getInstance(KrlFmt.Zone)
    c.timeInMillis = millis - SERVICE_DAY_SHIFT_MS
    val y = c.get(Calendar.YEAR)
    val d = c.get(Calendar.DAY_OF_YEAR)
    // Year * 400 + day keeps the order and never collides (a year has at most 366 days).
    return y * 400L + d
}

/**
 * The freshness facts of a snapshot at [now], shared by [krlUi] and [KrlTicker].
 * [upcoming] holds every departure strictly after [now] (a train is gone the moment it departs), soonest first.
 */
internal class KrlFreshness(
    val upcoming: List<Departure>,
    /** Upcoming departures on today's service day. */
    val today: List<Departure>,
    val stale: Boolean,
    val noMoreToday: Boolean,
    val firstTomorrow: Departure?,
    val needsRefresh: Boolean,
)

internal fun krlFreshness(snap: WidgetSnapshot, now: Long): KrlFreshness {
    val upcoming = snap.departures.filter { it.departAtMillis > now }.sortedBy { it.departAtMillis }
    val todayKey = krlServiceDay(now)
    val today = upcoming.filter { krlServiceDay(it.departAtMillis) == todayKey }
    val last = snap.lastTrain
    // The service is known to be over for today: the last train has left, or the snapshot's "last train" is
    // already tomorrow's (the data layer moves it to the next day once today's has gone).
    val serviceOver = last != null && (last.departAtMillis <= now || krlServiceDay(last.departAtMillis) > todayKey)
    val hadData = snap.departures.isNotEmpty() || last != null
    val dayRolled = snap.updatedAtMillis > 0L && krlServiceDay(snap.updatedAtMillis) < todayKey
    val stale = today.isEmpty() && hadData && !serviceOver && upcoming.isEmpty()
    val noMoreToday = today.isEmpty() && !stale && (serviceOver || upcoming.isNotEmpty())
    val firstTomorrow = if (noMoreToday) upcoming.firstOrNull { krlServiceDay(it.departAtMillis) > todayKey } else null
    // Late evening the list is short because the day ends, not because data is missing: no refresh then.
    val reachesLastTrain = last != null && today.isNotEmpty() && today.last().departAtMillis >= last.departAtMillis
    val low = !noMoreToday && !reachesLastTrain && today.size < LOW_DATA_COUNT &&
        now - snap.updatedAtMillis > LOW_DATA_AGE_MS
    // Never synced (no trains, no last train) also asks: the demo or empty snapshot should be replaced by real data.
    val needsRefresh = stale || low || dayRolled || !hadData
    return KrlFreshness(upcoming, today, stale, noMoreToday, firstTomorrow, needsRefresh)
}

internal fun krlUi(snap: WidgetSnapshot, now: Long): KrlUi {
    val route = snap.route
    val fresh = krlFreshness(snap, now)
    // "Next" always comes from now and from today's service day; past the last train the widget says so (Done).
    val next = fresh.today.firstOrNull()
    val later = if (next == null) emptyList() else fresh.today.drop(1).take(3)
    val mode = when {
        next != null && next.departAtMillis - now > LIVE_WINDOW_MS -> KrlMode.Later
        next != null -> KrlMode.Countdown
        fresh.noMoreToday -> KrlMode.Done
        else -> KrlMode.NoData
    }
    val msLeft = if (next == null) 0L else (next.departAtMillis - now).coerceAtLeast(0L)
    val window = (later.firstOrNull()?.let { it.departAtMillis - (next?.departAtMillis ?: 0L) } ?: 15 * 60_000L)
        .coerceIn(8 * 60_000L, 30 * 60_000L)
    val fill = (1f - msLeft.toFloat() / window.toFloat()).coerceIn(0.05f, 1f)

    val fare = snap.fare
    val ride = fare?.legs?.firstOrNull { !it.isTransfer }
    val shownTrain = next ?: fresh.firstTomorrow
    val platform = shownTrain?.platform?.takeIf { it.isNotBlank() } ?: ride?.platform?.takeIf { it.isNotBlank() }
    val balance = snap.card?.balanceRupiah
    val fareRp = fare?.totalRupiah?.takeIf { it > 0 }
    val trips = if (balance != null && fareRp != null) balance / fareRp else null

    val nodes = sampleNodes(snap, route.from.name, route.to.name)
    val pos = trainPosition(nodes, now)

    return KrlUi(
        fromName = route.from.name,
        toName = route.to.name,
        toCode = route.to.code.ifBlank { route.to.name.take(3).uppercase() },
        mode = mode,
        next = next,
        later = later,
        msLeft = msLeft,
        fill = fill,
        time = next?.let { KrlFmt.clock(it.departAtMillis) } ?: "",
        platform = platform,
        car = ride?.carPosition,
        door = KrlFmt.door(ride?.exitHint),
        fare = fareRp,
        balance = balance,
        tripsLeft = trips,
        density = snap.densityLevel,
        lastTrain = snap.lastTrain?.let { KrlFmt.clock(it.departAtMillis) },
        nodes = nodes,
        trainPos = pos,
        greeting = KrlFmt.greeting(now, snap.profile.nickname),
        nickname = snap.profile.nickname,
        laterDayWord = if (next == null || KrlFmt.sameDay(now, next.departAtMillis)) "Nanti" else "Besok",
        stale = fresh.stale,
        noMoreToday = fresh.noMoreToday,
        firstTomorrow = fresh.firstTomorrow,
        firstTomorrowTime = fresh.firstTomorrow?.let { KrlFmt.clock(it.departAtMillis) },
        needsRefresh = fresh.needsRefresh,
    )
}

/** At most 5 stops (first, last, evenly spaced between) so the line diagram never gets crowded. */
private fun sampleNodes(snap: WidgetSnapshot, from: String, to: String): List<KrlNode> {
    val stops = snap.tripStops
    if (stops.size < 2) return listOf(KrlNode(from, 0L), KrlNode(to, 0L))
    if (stops.size <= 5) return stops.map { KrlNode(it.stationName, it.atMillis) }
    val n = stops.size
    val idx = (0 until 5).map { i -> (i * (n - 1) / 4.0).roundToInt() }.distinct()
    return idx.map { KrlNode(stops[it].stationName, stops[it].atMillis) }
}

/**
 * Where the train of [nodes] is by the timetable. Before it leaves the first stop, or once it has
 * arrived (stale stops), it sits at the first stop, waiting for the next run.
 */
private fun trainPosition(nodes: List<KrlNode>, now: Long): Float {
    if (nodes.size < 2) return 0f
    val first = nodes.first().atMillis
    val last = nodes.last().atMillis
    if (first <= 0L || last <= first || now <= first || now >= last) return 0f
    for (i in 0 until nodes.size - 1) {
        val a = nodes[i].atMillis
        val b = nodes[i + 1].atMillis
        if (now in a until b) {
            val f = if (b > a) (now - a).toFloat() / (b - a).toFloat() else 0f
            return i + f
        }
    }
    return 0f
}

/** Reads the stored snapshot; falls back to the demo snapshot if data is not ready (never touches the network). */
internal suspend fun loadSnapshot(context: Context): WidgetSnapshot =
    try {
        DoData.get(context).snapshots.current()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Samples.snapshot(System.currentTimeMillis())
    }

internal suspend fun loadSettings(context: Context): Settings =
    try {
        DoData.get(context).stores.settings.firstOrNull() ?: Settings()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Settings()
    }

/** Intent that opens the app (the widgets module cannot name MainActivity). */
internal fun openAppIntent(context: Context, from: String): Intent {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?: Intent(Intent.ACTION_MAIN).setPackage(context.packageName)
    return launch
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        .putExtra("app.dowidget.extra.FROM_WIDGET", from)
}
