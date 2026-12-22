package app.dowidget.wear.complication

import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import app.dowidget.wear.render.ComplicationCase

/** STUBS (W2 replaces this file). */
private fun txt(s: String) = ShortTextComplicationData.Builder(
    PlainComplicationText.Builder(s).build(), PlainComplicationText.Builder(s).build(),
).build()

class NextTrainComplicationService : SuspendingComplicationDataSourceService() {
    override fun getPreviewData(type: ComplicationType): ComplicationData? = txt("12.27")
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? = txt("--")
}

class KmtComplicationService : SuspendingComplicationDataSourceService() {
    override fun getPreviewData(type: ComplicationType): ComplicationData? = txt("Rp0")
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? = txt("--")
}

object ComplicationRender { val cases: List<ComplicationCase> = emptyList() }
