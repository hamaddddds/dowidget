package app.dowidget.wear.tile

import android.util.Log
import androidx.concurrent.futures.SuspendToFutureAdapter
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import app.dowidget.data.watch.WatchState
import app.dowidget.wear.data.WatchStore
import com.google.common.util.concurrent.ListenableFuture

/**
 * KRL tile (W1). Reads the last state from [WatchStore] (W2) and hands the platform a timeline that counts down
 * minute by minute and rolls over to the next train by itself. Tap anywhere opens ui.MainActivity.
 * W2's WatchUpdates.requestAll() asks for a new tile whenever the phone sends fresh data.
 */
class KrlTileService : TileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        SuspendToFutureAdapter.launchFuture {
            val state = loadState()
            val now = System.currentTimeMillis()
            TileBuilders.Tile.Builder()
                .setResourcesVersion(KrlTileLayout.RESOURCES_VERSION)
                .setFreshnessIntervalMillis(KrlTileTimeline.FRESHNESS_MS)
                .setTileTimeline(
                    KrlTileTimeline.build(this@KrlTileService, requestParams.deviceConfiguration, state, now)
                )
                .build()
        }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> =
        SuspendToFutureAdapter.launchFuture { KrlTileLayout.resources(this@KrlTileService) }

    private suspend fun loadState(): WatchState? =
        try {
            WatchStore.get(applicationContext).current()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "WatchStore read failed; showing no-data tile", e)
            null
        }

    private companion object { const val TAG = "KrlTile" }
}
