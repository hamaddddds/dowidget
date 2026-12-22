package app.dowidget.data

import android.content.Context

/**
 * Service locator. Agent 2 fills in the real implementations behind this object.
 * Usage: DoData.get(context).trains.departures(...)
 */
interface DoDataGraph {
    val stations: StationRepository
    val trains: TrainRepository
    val fares: FareRepository
    val cards: CardReader
    val stores: Stores
    val snapshots: SnapshotSource
}

object DoData {
    @Volatile private var graph: DoDataGraph? = null
    /** Widgets call this to be told when a fresh snapshot is stored. Set by :widgets at app start. */
    @Volatile var onSnapshotUpdated: (suspend (Context) -> Unit)? = null

    fun get(context: Context): DoDataGraph =
        graph ?: synchronized(this) { graph ?: createGraph(context.applicationContext).also { graph = it } }
}

