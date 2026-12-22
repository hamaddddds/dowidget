package app.dowidget.wear.complication

import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import app.dowidget.data.watch.WatchSamples
import app.dowidget.wear.data.WatchStore

/** KMT balance from the phone's last scan. Updated on push (WatchUpdates), no polling (UPDATE_PERIOD 0). */
class KmtComplicationService : SuspendingComplicationDataSourceService() {

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val now = System.currentTimeMillis()
        return ComplicationBuild.kmt(this, KmtFaces.at(WatchSamples.state(now, card = 27_500), now), type)
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val now = System.currentTimeMillis()
        val state = WatchStore.get(this).current()
        return ComplicationBuild.kmt(this, KmtFaces.at(state, now), request.complicationType)
    }
}
