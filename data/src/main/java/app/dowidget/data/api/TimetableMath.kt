package app.dowidget.data.api

import app.dowidget.data.internal.Jakarta

/** A trip that leaves the origin and reaches the destination later on the same service day. */
internal data class Match(val origin: TtEntry, val departMin: Int, val arriveMin: Int)

internal object TimetableMath {
    /** Longest believable ride between two stations of one trip; guards against a trip number reused later in the day. */
    private const val MAX_RIDE_MIN = 240

    /**
     * Keeps only origin departures whose trip number also stops at the destination later the same service day.
     * This drops e.g. Kranji trains to Kampung Bandan via Pasar Senen when going to Sudirman, and trains heading
     * the other way (they pass the destination before the origin).
     * Minutes are service minutes (before 03:00 counts as the end of the previous day). [fromMin] filters departures.
     */
    fun match(origin: List<TtEntry>, dest: List<TtEntry>, fromMin: Int = 0): List<Match> {
        val destByTrip = HashMap<String, MutableList<Int>>()
        for (d in dest) destByTrip.getOrPut(d.trip) { ArrayList() } += Jakarta.normalizeTimetableMinute(d.min)
        val out = ArrayList<Match>()
        for (o in origin) {
            val dep = Jakarta.normalizeTimetableMinute(o.min)
            if (dep < fromMin) continue
            val arrive = destByTrip[o.trip]
                ?.filter { it > dep && it - dep <= MAX_RIDE_MIN }
                ?.minOrNull() ?: continue
            out += Match(o, dep, arrive)
        }
        return out.sortedWith(compareBy({ it.departMin }, { it.arriveMin })).distinctBy { it.origin.trip to it.departMin }
    }

    /** Service minute at which [trip] stops at a station, if it does after [afterMin]. */
    fun minuteAt(entries: List<TtEntry>, trip: String, afterMin: Int, beforeMin: Int): Int? =
        entries.asSequence()
            .filter { it.trip == trip }
            .map { Jakarta.normalizeTimetableMinute(it.min) }
            .filter { it in afterMin..beforeMin }
            .minOrNull()
}
