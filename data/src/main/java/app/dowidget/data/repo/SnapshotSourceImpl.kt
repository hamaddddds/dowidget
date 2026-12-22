package app.dowidget.data.repo

import android.content.Context
import app.dowidget.data.Defaults
import app.dowidget.data.DoData
import app.dowidget.data.Samples
import app.dowidget.data.SnapshotSource
import app.dowidget.data.TripLog
import app.dowidget.data.WidgetSnapshot
import app.dowidget.data.extras.ExtrasRepository
import app.dowidget.data.internal.DiskCache
import app.dowidget.data.internal.Holidays
import app.dowidget.data.internal.Jakarta
import app.dowidget.data.internal.attempt
import app.dowidget.data.internal.orNull
import app.dowidget.data.store.StoresImpl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Builds the WidgetSnapshot. [refresh] is the only path that touches the network (sync worker / pull to refresh).
 * [current] never does: it recomputes departures from cached timetables at "now", reads cached extras, and falls
 * back to the last stored snapshot, then to the demo [Samples.snapshot] before the first sync.
 */
internal class SnapshotSourceImpl(
    private val context: Context,
    private val stores: StoresImpl,
    private val tripLog: TripLog,
    private val stations: StationRepositoryImpl,
    private val trains: TrainRepositoryImpl,
    private val fares: FareRepositoryImpl,
    private val lines: LineDirectory,
    private val extras: ExtrasRepository,
    private val cache: DiskCache,
    private val clock: () -> Long,
) : SnapshotSource {

    private val refreshMutex = Mutex()
    private val version = MutableStateFlow(0L)

    private val minuteTicker: Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            val now = clock()
            delay(60_000L - now % 60_000L + 50L)
        }
    }

    override val snapshot: Flow<WidgetSnapshot> = merge(
        minuteTicker,
        version.map { },
        stores.profile.map { },
        stores.settings.map { },
        stores.route.map { },
        stores.lastCard.map { },
        stores.mealsRaw.map { },
        tripLog.entries.map { },
    ).conflate().map { current() }.distinctUntilChanged().flowOn(Dispatchers.Default)

    override suspend fun current(): WidgetSnapshot = try {
        build(clock(), allowNetwork = false)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Samples.snapshot(clock())
    }

    override suspend fun refresh() = refresh(force = false)

    /** [force] = the daily big sync: also refreshes intermediate stop timetables. */
    internal suspend fun refresh(force: Boolean) {
        refreshMutex.withLock {
            val now = clock()
            val route = stores.route.first()
            val settings = stores.settings.first()
            lines.load(allowNetwork = true)
            attempt { stations.rows(allowNetwork = true) }
            attempt { fares.result(route, allowNetwork = true) }
            attempt { trains.prefetch(route, now, withStops = true) }
            if (force || settings.autoRefresh) {
                val o = stations.coordinates(route.from)
                val d = stations.coordinates(route.to)
                attempt { extras.refresh(route, o, d, now) }
            }
            val snap = build(now, allowNetwork = false)
            if (snap.departures.isNotEmpty() || snap.fare != null) {
                cache.write(STORED, WidgetSnapshot.serializer(), snap.copy(updatedAtMillis = now), now)
            }
            version.value = version.value + 1
        }
        DoData.onSnapshotUpdated?.invoke(context)
    }

    private suspend fun build(now: Long, allowNetwork: Boolean): WidgetSnapshot {
        val route = stores.route.first()
        val profile = stores.profile.first()
        val card = stores.lastCard.first()
        val meals = stores.mealsDone(now)
        val week = tripLog.week(now)
        val stored = cache.read(STORED, WidgetSnapshot.serializer())?.takeIf { it.data.route == route }

        var departures = (orNull { trains.departuresInternal(route, now, 4, allowNetwork) } ?: emptyList())
        val haveTimetable = departures.isNotEmpty()
        if (!haveTimetable && stored != null) {
            departures = stored.data.departures.filter { it.departAtMillis >= now }
        }
        val fare = orNull { fares.fareInternal(route, allowNetwork) } ?: stored?.data?.fare

        if (!haveTimetable && stored == null && fare == null) {
            // Never synced for this route: demo data, but with the user's own profile, card and meals.
            val demo = Samples.snapshot(now)
            return if (route == Defaults.route) {
                demo.copy(profile = profile, mealsDoneToday = meals, card = card ?: demo.card)
            } else {
                demo.copy(
                    route = route, departures = emptyList(), lastTrain = null, fare = null, tripStops = emptyList(),
                    densityLevel = null, tj = null, profile = profile, mealsDoneToday = meals, card = card,
                    weekFareRupiah = week.fareRupiah, weekTrips = week.trips, rain = null, air = null,
                )
            }
        }

        val lastTrain = if (haveTimetable) {
            orNull { trains.lastTrainInternal(route, now, allowNetwork) }
        } else {
            stored?.data?.lastTrain?.takeIf { it.departAtMillis >= now }
        }
        val first = departures.firstOrNull()
        val tripStops = if (first != null) {
            (orNull { trains.tripStopsInternal(first, route, allowNetwork) } ?: emptyList())
        } else {
            emptyList()
        }
        val o = stations.coordinates(route.from)
        val d = stations.coordinates(route.to)

        return WidgetSnapshot(
            route = route,
            departures = departures,
            lastTrain = lastTrain,
            fare = fare,
            tripStops = tripStops,
            densityLevel = orNull { extras.density(route.from.id, now) },
            rain = orNull { extras.rain(o, d, now) },
            air = orNull { extras.air(now) },
            nextHoliday = Holidays.next(Jakarta.dateIso(now)),
            quake = orNull { extras.quake() },
            tj = orNull { extras.tj(route.to.id, now) },
            card = card,
            weekFareRupiah = week.fareRupiah,
            weekTrips = week.trips,
            mealsDoneToday = meals,
            profile = profile,
            updatedAtMillis = stored?.savedAt ?: now,
        )
    }

    private companion object {
        const val STORED = "snapshot"
    }
}
