package app.dowidget.data.watch

import android.content.Context
import app.dowidget.data.Departure
import app.dowidget.data.TripStop
import app.dowidget.data.WidgetSnapshot
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Phone <-> watch contract (Wear Data Layer). Both APKs use applicationId "app.dowidget" and the same key,
 * which the Data Layer needs to pair them. The phone writes; the watch reads.
 *
 * - [WatchPaths.STATE]: a DataItem holding [WatchState] as JSON under [WatchPaths.KEY_JSON]. Replaced on
 *   every fresh phone snapshot, KMT scan or profile change.
 * - [WatchPaths.NAIK]: a DataItem holding [WatchNaik]. Written when Mode Naik starts or stops on the phone.
 *   The watch schedules its own alarm from it (no Bluetooth round trip at the moment that matters).
 *
 * Nothing private beyond what the widgets already show: no card ID or card number ever goes here.
 */
object WatchPaths {
    const val STATE = "/dowidget/state"
    const val NAIK = "/dowidget/naik"
    const val KEY_JSON = "json"
    /** Declared in the watch's res/values/wear.xml (android_wear_capabilities). */
    const val CAPABILITY_WATCH = "dowidget_watch"
    /** Declared in the phone's res/values/wear.xml. */
    const val CAPABILITY_PHONE = "dowidget_phone"
}

@Serializable
data class WatchTrain(
    val departAt: Long,
    val arriveAt: Long,
    val platform: String? = null,
    val headsign: String = "",
    val line: String = "",
    val lineColor: Long = 0xFF0B78BD,
)

@Serializable
data class WatchStop(val name: String, val at: Long)

@Serializable
data class WatchState(
    val fromCode: String,
    val fromName: String,
    val toCode: String,
    val toName: String,
    /** Next trains from the phone's snapshot, first = next catchable, up to 8. */
    val trains: List<WatchTrain>,
    val lastTrainAt: Long? = null,
    val fareRupiah: Int? = null,
    /** Best car for the exit (1-based) and the exit name, from the fare's first leg. */
    val car: Int? = null,
    val exitHint: String? = null,
    /** Stops of trains[0], origin first. */
    val stops: List<WatchStop> = emptyList(),
    /** Last KMT scan on the phone. null = never scanned. */
    val cardBalance: Int? = null,
    val cardAt: Long? = null,
    val nickname: String = "ham",
    /** When the phone's snapshot was fetched. */
    val updatedAt: Long,
    /** When the phone wrote this item (forces a DataItem change even with equal content). */
    val sentAt: Long,
)

@Serializable
data class WatchNaik(
    val active: Boolean,
    val toName: String = "",
    /** All stops of the trip, origin first; the last one is where they get off. */
    val stops: List<WatchStop> = emptyList(),
    /** Planned arrival at the stop before the destination: the watch buzzes then. */
    val alertAt: Long = 0L,
    val arriveAt: Long = 0L,
    val sentAt: Long,
)

object WatchCodec {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

    fun encode(s: WatchState): String = json.encodeToString(WatchState.serializer(), s)
    fun decodeState(raw: String?): WatchState? =
        raw?.let { runCatching { json.decodeFromString(WatchState.serializer(), it) }.getOrNull() }

    fun encode(n: WatchNaik): String = json.encodeToString(WatchNaik.serializer(), n)
    fun decodeNaik(raw: String?): WatchNaik? =
        raw?.let { runCatching { json.decodeFromString(WatchNaik.serializer(), it) }.getOrNull() }
}

fun Departure.toWatch(): WatchTrain = WatchTrain(departAtMillis, arriveAtMillis, platform, headsign, line, lineColor)

fun WidgetSnapshot.toWatchState(sentAt: Long): WatchState {
    val leg = fare?.legs?.firstOrNull { !it.isTransfer }
    return WatchState(
        fromCode = route.from.code,
        fromName = route.from.name,
        toCode = route.to.code,
        toName = route.to.name,
        trains = departures.take(8).map { it.toWatch() },
        lastTrainAt = lastTrain?.departAtMillis,
        fareRupiah = fare?.totalRupiah?.takeIf { it > 0 },
        car = leg?.carPosition,
        exitHint = leg?.exitHint,
        stops = tripStops.map { WatchStop(it.stationName, it.atMillis) },
        cardBalance = card?.balanceRupiah,
        cardAt = card?.atMillis,
        nickname = profile.nickname.ifBlank { "ham" },
        updatedAt = updatedAtMillis,
        sentAt = sentAt,
    )
}

/** Mode Naik trip for the watch: buzz on arrival at the stop before the last one. */
fun naikFor(departure: Departure, stops: List<TripStop>, toName: String, sentAt: Long): WatchNaik {
    val ws = stops.map { WatchStop(it.stationName, it.atMillis) }
    val alert = if (ws.size >= 2) ws[ws.size - 2].at else departure.arriveAtMillis - 3 * 60_000L
    return WatchNaik(true, toName, ws, alert, departure.arriveAtMillis, sentAt)
}

/**
 * Phone-only hooks so :widgets (Mode Naik) can reach the watch without depending on Play services.
 * :app sets them at start (WearSync); they stay null on the watch.
 */
object WatchHooks {
    @Volatile var onNaikStart: ((Context, Departure, List<TripStop>) -> Unit)? = null
    @Volatile var onNaikStop: ((Context) -> Unit)? = null
}
