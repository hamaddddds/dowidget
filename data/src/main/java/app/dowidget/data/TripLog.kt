package app.dowidget.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import app.dowidget.data.internal.DoJson
import app.dowidget.data.internal.Jakarta
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.IOException

@Serializable
enum class TripSource { CARD, ROUTE, MANUAL }

/** One paid ride. CARD rides come from a KMT/e-money scan and only have day precision. */
@Serializable
data class TripEntry(
    val atMillis: Long,
    val fareRupiah: Int,
    val source: TripSource,
    val fromName: String? = null,
    val toName: String? = null,
)

data class WeekTotal(val fareRupiah: Int, val trips: Int)

/**
 * Ride log for "Ongkos" (this Mon-Sun week, Jakarta time). Get it with `DoData.get(context).tripLog()`.
 * Card scans and logged route trips can describe the same ride, so per day card rides win over logged ones.
 */
class TripLog internal constructor(
    private val store: DataStore<Preferences>,
    private val clock: () -> Long,
) {
    private val key = stringPreferencesKey("trips")
    private val ser = ListSerializer(TripEntry.serializer())

    val entries: Flow<List<TripEntry>> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { decode(it[key]) }
        .distinctUntilChanged()

    private fun decode(text: String?): List<TripEntry> =
        if (text == null) emptyList() else try { DoJson.decodeFromString(ser, text) } catch (e: Exception) { emptyList() }

    private suspend fun mutate(f: (List<TripEntry>) -> List<TripEntry>) {
        store.edit { p ->
            val keepFrom = clock() - KEEP_MILLIS
            p[key] = DoJson.encodeToString(ser, f(decode(p[key])).filter { it.atMillis >= keepFrom }.sortedBy { it.atMillis })
        }
    }

    /** "Catat naik": log a ride on the chosen route, e.g. from Mode Naik or a widget button. */
    suspend fun logRouteTrip(route: Route, fareRupiah: Int, atMillis: Long = clock()) =
        mutate { it + TripEntry(atMillis, fareRupiah, TripSource.ROUTE, route.from.name, route.to.name) }

    suspend fun logManual(fareRupiah: Int, atMillis: Long = clock()) =
        mutate { it + TripEntry(atMillis, fareRupiah, TripSource.MANUAL) }

    suspend fun clear() = mutate { emptyList() }

    /** Replaces card rides from the scan's oldest day onwards with the scan's paid rides (idempotent per scan). */
    internal suspend fun recordCard(scan: CardScan) {
        val paid = TripMath.cardRides(scan)
        if (paid.isEmpty()) return
        val from = Jakarta.startOfDayMillis(Jakarta.date(paid.minOf { it.atMillis }))
        mutate { old -> old.filterNot { it.source == TripSource.CARD && it.atMillis >= from } + paid }
    }

    suspend fun week(nowMillis: Long = clock()): WeekTotal = TripMath.week(entries.first(), nowMillis)

    suspend fun weekFareRupiah(nowMillis: Long = clock()): Int = week(nowMillis).fareRupiah
    suspend fun weekTrips(nowMillis: Long = clock()): Int = week(nowMillis).trips

    private companion object {
        const val KEEP_MILLIS = 120L * 86_400_000L
    }
}

internal object TripMath {
    /** Card history: negative amount = paid ride, positive = top-up. */
    fun cardRides(scan: CardScan): List<TripEntry> =
        scan.history.filter { it.amountRupiah < 0 }.map { TripEntry(it.atMillis, -it.amountRupiah, TripSource.CARD, it.place) }

    fun week(entries: List<TripEntry>, now: Long): WeekTotal {
        val start = Jakarta.weekStartMillis(now)
        val end = start + 7L * 86_400_000L
        val inWeek = entries.filter { it.atMillis in start until end }
        val byDay = inWeek.groupBy { Jakarta.dateIso(it.atMillis) }
        var fare = 0
        var trips = 0
        for ((_, list) in byDay) {
            val card = list.filter { it.source == TripSource.CARD }
            val use = if (card.isNotEmpty()) card else list
            fare += use.sumOf { it.fareRupiah }
            trips += use.size
        }
        return WeekTotal(fare, trips)
    }
}
