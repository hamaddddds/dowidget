package app.dowidget.wear.complication

import app.dowidget.data.watch.WatchSamples
import app.dowidget.data.watch.WatchState
import app.dowidget.wear.render.ComplicationCase
import app.dowidget.wear.render.WearRenderClock

/**
 * Complication texts per state for the W5 harness, from the same faces the services use. Live countdowns are
 * shown as they read at WearRenderClock.NOW (the watch face words them in its own locale, e.g. "7m").
 */
object ComplicationRender {
    private const val NOW = WearRenderClock.NOW
    private const val MIN = 60_000L

    private fun train(state: String, s: WatchState?): List<ComplicationCase> {
        val f = TrainFaces.at(s, NOW)
        return listOf(
            ComplicationCase("next-train", state, "SHORT_TEXT", f.title, f.shortText),
            ComplicationCase("next-train", state, "LONG_TEXT", f.longTitle, f.longText),
            ComplicationCase("next-train", state, "RANGED_VALUE", f.title, f.shortText, f.progress),
        )
    }

    private fun kmt(state: String, card: Int?): List<ComplicationCase> {
        val f = KmtFaces.at(WatchSamples.state(NOW, card = card), NOW)
        return listOf(
            ComplicationCase("kmt", state, "SHORT_TEXT", f.title, f.shortText),
            ComplicationCase("kmt", state, "LONG_TEXT", f.longTitle, f.longText),
        )
    }

    private val doneState: WatchState
        get() = WatchSamples.state(NOW, firstInMin = -90, trains = 3).copy(lastTrainAt = NOW - 68 * MIN)

    private val lastState: WatchState
        get() = WatchSamples.state(NOW, firstInMin = 12, trains = 1).copy(lastTrainAt = NOW + 12 * MIN)

    val cases: List<ComplicationCase> by lazy {
        train("normal", WatchSamples.state(NOW, firstInMin = 7)) +
            train("soon", WatchSamples.state(NOW, firstInMin = 1)) +
            train("last", lastState) +
            train("done", doneState) +
            train("no-data", null) +
            kmt("kmt-zero", 0) +
            kmt("kmt-58500", 58_500) +
            kmt("kmt-never", null)
    }
}
