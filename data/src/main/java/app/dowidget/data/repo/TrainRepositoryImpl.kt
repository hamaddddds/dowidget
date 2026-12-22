package app.dowidget.data.repo

import app.dowidget.data.Departure
import app.dowidget.data.Route
import app.dowidget.data.TrainRepository
import app.dowidget.data.TripStop
import app.dowidget.data.api.CommuteApi
import app.dowidget.data.api.FareResultDto
import app.dowidget.data.api.Match
import app.dowidget.data.api.TimetableMath
import app.dowidget.data.api.TtEntry
import app.dowidget.data.internal.DiskCache
import app.dowidget.data.internal.Jakarta
import kotlinx.serialization.builtins.ListSerializer
import java.time.LocalDate

/**
 * Departures from the grouped timetables of origin and destination (cached per station and day type, refreshed daily).
 * Only trips that also stop at the destination later the same service day are kept.
 * For a route with a transfer (e.g. Kranji -> MRT Blok M) the train part ends at the first leg's end station.
 */
internal class TrainRepositoryImpl(
    private val api: CommuteApi,
    private val cache: DiskCache,
    private val lines: LineDirectory,
    private val fares: FareRepositoryImpl,
    private val clock: () -> Long,
) : TrainRepository {

    private val ser = ListSerializer(TtEntry.serializer())

    internal suspend fun timetable(stationId: String, day: String, allowNetwork: Boolean): List<TtEntry>? {
        val name = "tt_${stationId}_$day"
        val cached = cache.read(name, ser)
        val fresh = cached != null && Jakarta.dateIso(cached.savedAt) == Jakarta.dateIso(clock())
        if (allowNetwork && !fresh) {
            try {
                val list = api.timetableGrouped(stationId, day)
                cache.write(name, ser, list, clock())
                return list
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // stale is better than nothing
            }
        }
        return cached?.data
    }

    /** Station id where the train part of the route ends (first ride leg's end when the fare has transfers). */
    private fun trainEnd(route: Route, fare: FareResultDto?): String {
        val firstRide = fare?.legs?.firstOrNull { it.type.equals("RIDE", true) }
        val end = firstRide?.to?.id
        return if (fare != null && fare.transferCount > 0 && !end.isNullOrBlank()) end else route.to.id
    }

    private suspend fun matches(route: Route, serviceDate: LocalDate, fromMin: Int, allowNetwork: Boolean): List<Match> {
        val day = Jakarta.dayType(serviceDate)
        val fare = fares.result(route, allowNetwork)
        val origin = timetable(route.from.id, day, allowNetwork) ?: return emptyList()
        val dest = timetable(trainEnd(route, fare), day, allowNetwork) ?: return emptyList()
        return TimetableMath.match(origin, dest, fromMin)
    }

    private fun toDeparture(m: Match, serviceDate: LocalDate): Departure {
        val info = lines.get(m.origin.line)
        return Departure(
            tripNumber = m.origin.trip,
            line = info.name,
            lineColor = info.color,
            headsign = m.origin.boundFor,
            departAtMillis = Jakarta.millisAt(serviceDate, m.departMin),
            arriveAtMillis = Jakarta.millisAt(serviceDate, m.arriveMin),
            platform = m.origin.platform,
        )
    }

    internal suspend fun departuresInternal(route: Route, nowMillis: Long, count: Int, allowNetwork: Boolean): List<Departure> {
        lines.load(allowNetwork)
        val sd = Jakarta.serviceDate(nowMillis)
        val nowMin = Jakarta.serviceMinute(nowMillis)
        val today = matches(route, sd, nowMin, allowNetwork).map { toDeparture(it, sd) }
        if (today.size >= count) return today.take(count)
        // Past the last train: continue with the next service day's first trains.
        val next = sd.plusDays(1)
        val tomorrow = matches(route, next, 0, allowNetwork).map { toDeparture(it, next) }
        return (today + tomorrow).take(count)
    }

    internal suspend fun lastTrainInternal(route: Route, nowMillis: Long, allowNetwork: Boolean): Departure? {
        val sd = Jakarta.serviceDate(nowMillis)
        val last = matches(route, sd, 0, allowNetwork).lastOrNull()
        if (last != null) {
            val d = toDeparture(last, sd)
            if (d.departAtMillis >= nowMillis) return d
        }
        val next = sd.plusDays(1)
        return matches(route, next, 0, allowNetwork).lastOrNull()?.let { toDeparture(it, next) }
    }

    internal suspend fun tripStopsInternal(departure: Departure, route: Route, allowNetwork: Boolean): List<TripStop> {
        val fare = fares.result(route, allowNetwork)
        val endId = trainEnd(route, fare)
        val ride = fare?.legs?.firstOrNull { it.type.equals("RIDE", true) }
        val stops = ride?.stops?.takeIf { it.size >= 2 }
        if (stops == null) {
            return listOf(
                TripStop(route.from.name, departure.departAtMillis),
                TripStop(if (endId == route.to.id) route.to.name else ride?.to?.name ?: route.to.name, departure.arriveAtMillis),
            )
        }
        val sd = Jakarta.serviceDate(departure.departAtMillis)
        val day = Jakarta.dayType(sd)
        val depMin = Jakarta.serviceMinute(departure.departAtMillis)
        val arrMin = depMin + ((departure.arriveAtMillis - departure.departAtMillis) / 60_000L).toInt()
        val known = arrayOfNulls<Int>(stops.size)
        known[0] = depMin
        known[stops.size - 1] = arrMin
        for (i in 1 until stops.size - 1) {
            val tt = timetable(stops[i].id, day, allowNetwork) ?: continue
            known[i] = TimetableMath.minuteAt(tt, departure.tripNumber, depMin, arrMin)
        }
        val mins = interpolate(known)
        return stops.mapIndexed { i, s -> TripStop(s.name, Jakarta.millisAt(sd, mins[i])) }
    }

    /** Fills unknown stop times linearly between known neighbors (first and last are always known). */
    private fun interpolate(known: Array<Int?>): IntArray {
        val out = IntArray(known.size)
        var lastIdx = 0
        out[0] = known[0] ?: 0
        for (i in 1 until known.size) {
            val k = known[i] ?: continue
            val a = out[lastIdx]
            val span = i - lastIdx
            for (j in 1 until span) out[lastIdx + j] = a + (k - a) * j / span
            out[i] = k
            lastIdx = i
        }
        return out
    }

    /** Download the timetables a route needs (origin, train end, intermediate stops) for today's and tomorrow's day type. */
    internal suspend fun prefetch(route: Route, nowMillis: Long, withStops: Boolean) {
        val fare = fares.result(route, allowNetwork = true)
        val ids = linkedSetOf(route.from.id, trainEnd(route, fare))
        if (withStops) fare?.legs?.firstOrNull { it.type.equals("RIDE", true) }?.stops?.forEach { ids += it.id }
        val sd = Jakarta.serviceDate(nowMillis)
        val days = linkedSetOf(Jakarta.dayType(sd), Jakarta.dayType(sd.plusDays(1)))
        for (day in days) for (id in ids) timetable(id, day, allowNetwork = true)
    }

    override suspend fun departures(route: Route, nowMillis: Long, count: Int): List<Departure> =
        departuresInternal(route, nowMillis, count, allowNetwork = true)

    override suspend fun lastTrain(route: Route, nowMillis: Long): Departure? =
        lastTrainInternal(route, nowMillis, allowNetwork = true)

    override suspend fun tripStops(departure: Departure, route: Route): List<TripStop> =
        tripStopsInternal(departure, route, allowNetwork = true)
}
