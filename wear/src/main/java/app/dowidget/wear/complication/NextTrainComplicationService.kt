package app.dowidget.wear.complication

import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingTimelineComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.TimeInterval
import androidx.wear.watchface.complications.datasource.TimelineEntry
import app.dowidget.data.watch.WatchSamples
import app.dowidget.wear.data.WatchRefresh
import app.dowidget.wear.data.WatchStore
import java.time.Instant

/**
 * Next KRL departure on the watch face. The default data is what holds right now (faces that ignore timelines
 * still get a live countdown), and a timeline moves it on to each next train without waking the app.
 */
class NextTrainComplicationService : SuspendingTimelineComplicationDataSourceService() {

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val now = System.currentTimeMillis()
        val face = TrainFaces.at(WatchSamples.state(now, firstInMin = 7, card = 27_500), now)
        return ComplicationBuild.train(this, face, type, live = false)
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationDataTimeline? {
        val type = request.complicationType
        val now = System.currentTimeMillis()
        val state = WatchStore.get(this).current()
        if (WatchRefresh.needsFetch(this, now)) WatchRefresh.refreshIfDue(this)

        val nowFace = TrainFaces.at(state, now)
        val default = ComplicationBuild.train(this, nowFace, type, live = true) ?: return null
        TrainFaces.nextKindChange(state, now)?.let { WatchRefresh.scheduleTick(this, it) }

        if (state == null || type == ComplicationType.SMALL_IMAGE) return ComplicationDataTimeline(default, emptyList())

        val (points, cut) = TrainFaces.changePoints(state, now, withProgress = type == ComplicationType.RANGED_VALUE)
        val entries = ArrayList<TimelineEntry>()
        var prevFace = nowFace
        for (i in points.indices) {
            val start = points[i]
            val end = points.getOrNull(i + 1) ?: if (cut) break else start + 12 * 60 * 60_000L
            val face = TrainFaces.at(state, start)
            val data = ComplicationBuild.train(this, face, type, live = true) ?: continue
            // Merge equal neighbours to keep the timeline small.
            if (face == prevFace && entries.isNotEmpty()) {
                val last = entries.removeAt(entries.size - 1)
                entries += TimelineEntry(TimeInterval(last.validity.start, Instant.ofEpochMilli(end)), last.complicationData)
            } else {
                entries += TimelineEntry(TimeInterval(Instant.ofEpochMilli(start), Instant.ofEpochMilli(end)), data)
            }
            prevFace = face
        }
        return ComplicationDataTimeline(default, entries)
    }

}
