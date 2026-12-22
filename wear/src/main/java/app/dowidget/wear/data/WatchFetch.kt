package app.dowidget.wear.data

import android.content.Context
import app.dowidget.data.Defaults
import app.dowidget.data.DoData
import app.dowidget.data.DoDataGraph
import app.dowidget.data.Route
import app.dowidget.data.Station
import app.dowidget.data.watch.WatchState
import app.dowidget.data.watch.WatchStop
import app.dowidget.data.watch.toWatch
import kotlinx.coroutines.CancellationException

/** The watch's own schedule fetch (same repositories as the phone, from :data). */
internal object WatchFetch {

    private inline fun <T> safe(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /**
     * Station for a code from the phone's state. The phone builds ids as "<operator>-<code>" ("KCI-KRI");
     * WatchState only carries code and name, so look it up (cache first, network if needed) and fall back to KCI.
     */
    suspend fun station(graph: DoDataGraph, code: String, name: String): Station {
        listOf(Defaults.kranji, Defaults.sudirman).firstOrNull { it.code.equals(code, true) }?.let { return it }
        val all = safe { graph.stations.all() }.orEmpty()
        return all.firstOrNull { it.code.equals(code, true) && it.name.equals(name, true) }
            ?: all.firstOrNull { it.code.equals(code, true) }
            ?: Station("KCI-" + code.uppercase(), code.uppercase(), name, "KCI")
    }

    suspend fun route(graph: DoDataGraph, base: WatchState?): Route {
        base ?: return Defaults.route
        return Route(station(graph, base.fromCode, base.fromName), station(graph, base.toCode, base.toName))
    }

    /** Fresh departures for the last known route (Kranji -> Sudirman when nothing came yet). Null on failure. */
    suspend fun fetch(context: Context, base: WatchState?, now: Long): WatchState? {
        val graph = DoData.get(context)
        val route = route(graph, base)
        val deps = safe { graph.trains.departures(route, now, 8) }.orEmpty()
        if (deps.isEmpty()) return null
        val last = safe { graph.trains.lastTrain(route, now) }
        val stops = safe { graph.trains.tripStops(deps.first(), route) }.orEmpty()
        val fare = if (base?.fareRupiah == null) safe { graph.fares.fare(route) } else null
        val leg = fare?.legs?.firstOrNull { !it.isTransfer }
        return WatchState(
            fromCode = base?.fromCode ?: route.from.code,
            fromName = base?.fromName ?: route.from.name,
            toCode = base?.toCode ?: route.to.code,
            toName = base?.toName ?: route.to.name,
            trains = deps.take(8).map { it.toWatch() },
            lastTrainAt = last?.departAtMillis ?: base?.lastTrainAt,
            fareRupiah = base?.fareRupiah ?: fare?.totalRupiah?.takeIf { it > 0 },
            car = base?.car ?: leg?.carPosition,
            exitHint = base?.exitHint ?: leg?.exitHint,
            stops = stops.map { WatchStop(it.stationName, it.atMillis) },
            cardBalance = base?.cardBalance,
            cardAt = base?.cardAt,
            nickname = base?.nickname ?: "ham",
            updatedAt = now,
            sentAt = base?.sentAt ?: now,
        )
    }

    /**
     * Stores a fetched state without losing what the phone sent meanwhile: if the phone switched route while we
     * fetched, keep the phone's; card, profile and fare details always come from the phone's latest.
     */
    fun mergeFetched(fresh: WatchState, cur: WatchState?): WatchState? {
        cur ?: return fresh
        val sameRoute = cur.fromCode == fresh.fromCode && cur.toCode == fresh.toCode
        if (!sameRoute) return null
        if (cur.updatedAt >= fresh.updatedAt) return null
        return fresh.copy(
            fareRupiah = cur.fareRupiah ?: fresh.fareRupiah,
            car = cur.car ?: fresh.car,
            exitHint = cur.exitHint ?: fresh.exitHint,
            cardBalance = cur.cardBalance,
            cardAt = cur.cardAt,
            nickname = cur.nickname,
            fromName = cur.fromName,
            toName = cur.toName,
            sentAt = cur.sentAt,
        )
    }

    /**
     * A phone state arriving: take it, but if the watch fetched newer departures for the same route, keep those
     * (the phone's card and profile still win).
     */
    fun mergeIncoming(incoming: WatchState, cur: WatchState?): WatchState {
        cur ?: return incoming
        val sameRoute = cur.fromCode == incoming.fromCode && cur.toCode == incoming.toCode
        return if (sameRoute && cur.updatedAt > incoming.updatedAt) {
            incoming.copy(trains = cur.trains, lastTrainAt = cur.lastTrainAt, stops = cur.stops, updatedAt = cur.updatedAt)
        } else {
            incoming
        }
    }
}
