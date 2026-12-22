package app.dowidget.wear.data

import android.content.Context
import android.net.Uri
import android.util.Log
import app.dowidget.data.watch.WatchCodec
import app.dowidget.data.watch.WatchNaik
import app.dowidget.data.watch.WatchPaths
import app.dowidget.data.watch.WatchState
import app.dowidget.wear.core.WatchModel
import app.dowidget.wear.naik.NaikScheduler
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** Applies what the phone wrote to the Data Layer (from the listener, or pulled at app start). */
internal object PhoneSync {
    private const val TAG = "DoWidgetWear"

    suspend fun applyState(context: Context, incoming: WatchState) {
        val saved = WatchStore.get(context).update { cur -> WatchFetch.mergeIncoming(incoming, cur) }
        WatchUpdates.requestAll(context)
        // Phone sent old departures (it could not refresh): let the watch try itself.
        if (WatchModel.isStale(saved, System.currentTimeMillis())) WatchRefresh.refreshIfDue(context)
    }

    suspend fun applyNaik(context: Context, naik: WatchNaik?) {
        WatchStore.get(context).saveNaik(naik)
        try {
            NaikScheduler.apply(context, naik)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "NaikScheduler failed", e)
        }
        WatchUpdates.requestAll(context)
    }

    /** One change from the Data Layer. [json] null with [deleted] false = unreadable item (ignored). */
    suspend fun handle(context: Context, path: String, json: String?, deleted: Boolean) {
        when (path) {
            WatchPaths.STATE -> if (!deleted) WatchCodec.decodeState(json)?.let { applyState(context, it) }
            WatchPaths.NAIK ->
                if (deleted) applyNaik(context, null)
                else WatchCodec.decodeNaik(json)?.let { applyNaik(context, it) }
        }
    }

    /** Reads the current items once (covers changes made while the watch app was not installed or running). */
    suspend fun pull(context: Context) {
        for (path in listOf(WatchPaths.STATE, WatchPaths.NAIK)) {
            try {
                val json = withTimeoutOrNull(10_000L) { readJson(context, path) } ?: continue
                val cur = WatchStore.get(context)
                when (path) {
                    WatchPaths.STATE -> {
                        val s = WatchCodec.decodeState(json) ?: continue
                        val have = cur.current()
                        if (have == null || s.sentAt > have.sentAt) applyState(context, s)
                    }
                    WatchPaths.NAIK -> {
                        val n = WatchCodec.decodeNaik(json) ?: continue
                        val have = cur.currentNaik()
                        if (have == null || n.sentAt > have.sentAt) applyNaik(context, n)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "pull $path failed", e)
            }
        }
    }

    /** Newest JSON under [path] across all connected nodes, or null. */
    private suspend fun readJson(context: Context, path: String): String? {
        val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(path).build()
        val buffer = Wearable.getDataClient(context.applicationContext).getDataItems(uri).await()
        try {
            var best: String? = null
            for (item in buffer) {
                val json = DataMapItem.fromDataItem(item).dataMap.getString(WatchPaths.KEY_JSON) ?: continue
                best = json
            }
            return best
        } finally {
            buffer.release()
        }
    }
}
