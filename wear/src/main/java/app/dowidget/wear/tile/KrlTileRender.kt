package app.dowidget.wear.tile

import app.dowidget.data.watch.WatchSamples
import app.dowidget.data.watch.WatchState
import app.dowidget.wear.render.TileCase
import app.dowidget.wear.render.WearRenderClock

/** Tile render cases for W5's harness: one tile, every state, at the fixed render clock (12.20 WIB). */
object KrlTileRender {
    private const val NOW = WearRenderClock.NOW
    private const val MIN = 60_000L

    private fun case(state: String, s: WatchState?) = TileCase(
        tile = "krl",
        state = state,
        layout = { context, device -> KrlTileLayout.root(context, device, s, NOW) },
        resources = { context -> KrlTileLayout.resources(context) },
    )

    private fun done(): WatchState {
        val past = WatchSamples.state(NOW, firstInMin = -120, card = 27_500)
        return past.copy(lastTrainAt = past.trains.maxOf { it.departAt })
    }

    val cases: List<TileCase> by lazy {
        val normal = WatchSamples.state(NOW, firstInMin = 7, card = 27_500)
        listOf(
            case("normal", normal),
            case("soon", WatchSamples.state(NOW, firstInMin = 1, card = 27_500)),
            case("later", WatchSamples.state(NOW, firstInMin = 75, card = 27_500)),
            case("last-train", normal.copy(lastTrainAt = normal.trains.first().departAt)),
            case("low-balance", WatchSamples.state(NOW, firstInMin = 7, card = 0)),
            case("low-balance-2000", WatchSamples.state(NOW, firstInMin = 7, card = 2_000)),
            case("only-one", normal.copy(trains = normal.trains.take(1), lastTrainAt = null)),
            case("stale", normal.copy(updatedAt = NOW - 60 * MIN, sentAt = NOW - 60 * MIN)),
            case("stale-empty", done().copy(updatedAt = NOW - 60 * MIN, sentAt = NOW - 60 * MIN)),
            case("done", done()),
            case("no-data", null),
        )
    }
}
