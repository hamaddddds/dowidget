package app.dowidget.data

import android.content.Context
import app.dowidget.data.api.CommuteApi
import app.dowidget.data.api.createHttpClient
import app.dowidget.data.extras.ExtrasApi
import app.dowidget.data.extras.ExtrasRepository
import app.dowidget.data.internal.DiskCache
import app.dowidget.data.nfc.CardReaderImpl
import app.dowidget.data.repo.FareRepositoryImpl
import app.dowidget.data.repo.LineDirectory
import app.dowidget.data.repo.SnapshotSourceImpl
import app.dowidget.data.repo.StationRepositoryImpl
import app.dowidget.data.repo.TrainRepositoryImpl
import app.dowidget.data.store.StoresImpl
import app.dowidget.data.store.doPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

internal fun createGraph(context: Context): DoDataGraph = DataGraphImpl(context.applicationContext)

internal class DataGraphImpl(private val context: Context) : DoDataGraph {
    private val clock: () -> Long = { System.currentTimeMillis() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val http by lazy { createHttpClient() }
    private val commute by lazy { CommuteApi(http) }
    private val cache by lazy { DiskCache(context) }
    private val lines by lazy { LineDirectory(commute, cache, clock) }

    val tripLog: TripLog by lazy { TripLog(context.doPrefs(), clock) }

    private val stationsImpl by lazy { StationRepositoryImpl(commute, cache, clock) }
    private val faresImpl by lazy { FareRepositoryImpl(commute, cache, lines, clock) }
    private val trainsImpl by lazy { TrainRepositoryImpl(commute, cache, lines, faresImpl, clock) }
    private val extras by lazy { ExtrasRepository(commute, ExtrasApi(http), cache, clock) }

    private val storesImpl by lazy {
        StoresImpl(
            context = context,
            tripLog = tripLog,
            clock = clock,
            onChanged = { notifyWidgets() },
            onRouteChanged = { DoSync.refreshNow(context) },
        )
    }

    private fun notifyWidgets() {
        scope.launch {
            try {
                DoData.onSnapshotUpdated?.invoke(context)
            } catch (e: Exception) {
                // widgets refresh on their next update
            }
        }
    }

    override val stations: StationRepository get() = stationsImpl
    override val trains: TrainRepository get() = trainsImpl
    override val fares: FareRepository get() = faresImpl
    override val cards: CardReader by lazy { CardReaderImpl(clock) }
    override val stores: Stores get() = storesImpl
    override val snapshots: SnapshotSource by lazy {
        SnapshotSourceImpl(context, storesImpl, tripLog, stationsImpl, trainsImpl, faresImpl, lines, extras, cache, clock)
    }
}

/** Ride log behind the "Ongkos" numbers ("Catat naik" logs a route ride here). */
fun DoDataGraph.tripLog(): TripLog = (this as DataGraphImpl).tripLog

/** Attribution lines to show in the app and on the site. */
object DataCredits {
    const val COMMUTE = "Data: Commute oleh shiorilabs (ODbL)"
    const val WEATHER = "Cuaca & udara: Open-Meteo (CC BY 4.0)"
    const val QUAKE = "Gempa: BMKG"
    const val HOLIDAYS = "Libur: SKB 3 Menteri 2026 & 2027"
    const val CARD_READER = "Pembaca kartu: berdasarkan osp-kue-reader (Apache 2.0)"
    val all: List<String> = listOf(COMMUTE, WEATHER, QUAKE, HOLIDAYS, CARD_READER)
}

/** Honesty flags: say these in the UI next to the numbers. */
object DataHonesty {
    /** WidgetSnapshot.densityLevel is the API's schedule-based estimate, not live crowding. */
    const val DENSITY_IS_ESTIMATE = true
    const val DENSITY_LABEL = "Perkiraan"

    /** TransJakarta fare is not from any API: the app adds the flat tariff itself. */
    const val TJ_FARE_IS_APP_COMPUTED = true
    const val TJ_FARE_LABEL = "Tarif TJ dihitung aplikasi"

    /** Flat TransJakarta tariff: Rp2.000 from 05:00 to 07:00, Rp3.500 otherwise. */
    fun tjFareRupiah(atMillis: Long): Int {
        val z = app.dowidget.data.internal.Jakarta.zoned(atMillis)
        val m = z.hour * 60 + z.minute
        return if (m in 300 until 420) 2000 else 3500
    }

    /** Train fare plus TransJakarta when the user continues by TJ (app-computed). */
    fun fareWithTj(fare: Fare?, atMillis: Long): Int? = fare?.let { it.totalRupiah + tjFareRupiah(atMillis) }
}

/** Card history convention: amountRupiah < 0 = paid ride, > 0 = top-up. */
val CardTrip.isTopUp: Boolean get() = amountRupiah > 0
