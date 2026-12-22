package app.dowidget.wear.data

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import app.dowidget.wear.complication.KmtComplicationService
import app.dowidget.wear.complication.NextTrainComplicationService
import app.dowidget.wear.tile.KrlTileService

/** Asks the tile and both complications to fetch fresh data from [WatchStore]. Never throws. */
object WatchUpdates {
    private const val TAG = "DoWidgetWear"

    fun requestAll(context: Context) {
        val app = context.applicationContext
        try {
            TileService.getUpdater(app).requestUpdate(KrlTileService::class.java)
        } catch (e: Exception) {
            Log.w(TAG, "tile update failed", e)
        }
        requestComplications(app)
    }

    fun requestComplications(context: Context) {
        val app = context.applicationContext
        for (cls in listOf(NextTrainComplicationService::class.java, KmtComplicationService::class.java)) {
            try {
                ComplicationDataSourceUpdateRequester.create(app, ComponentName(app, cls)).requestUpdateAll()
            } catch (e: Exception) {
                Log.w(TAG, "complication update failed: ${cls.simpleName}", e)
            }
        }
    }
}
