package app.dowidget.wear.data

import android.util.Log
import app.dowidget.data.watch.WatchPaths
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** Phone -> watch: WatchPaths.STATE and WatchPaths.NAIK DataItems (manifest filters on /dowidget). */
class PhoneListenerService : WearableListenerService() {

    private class Change(val path: String, val json: String?, val deleted: Boolean)

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        // The buffer is only valid during this call: copy what we need first.
        val changes = ArrayList<Change>()
        for (event in dataEvents) {
            val item = event.dataItem
            val path = item.uri.path ?: continue
            if (path != WatchPaths.STATE && path != WatchPaths.NAIK) continue
            when (event.type) {
                DataEvent.TYPE_CHANGED -> {
                    val json = try {
                        DataMapItem.fromDataItem(item).dataMap.getString(WatchPaths.KEY_JSON)
                    } catch (e: Exception) {
                        null
                    }
                    changes += Change(path, json, deleted = false)
                }
                DataEvent.TYPE_DELETED -> changes += Change(path, null, deleted = true)
            }
        }
        if (changes.isEmpty()) return
        // onDataChanged runs on a background thread; finish before returning so the service is not killed mid-save.
        runBlocking {
            withTimeoutOrNull(15_000L) {
                for (c in changes) {
                    try {
                        PhoneSync.handle(applicationContext, c.path, c.json, c.deleted)
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        Log.w("DoWidgetWear", "phone data ${c.path} failed", e)
                    }
                }
            }
        }
    }
}
