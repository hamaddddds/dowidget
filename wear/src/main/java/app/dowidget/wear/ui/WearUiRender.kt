package app.dowidget.wear.ui

import androidx.compose.runtime.Composable
import app.dowidget.data.watch.WatchNaik
import app.dowidget.data.watch.WatchSamples
import app.dowidget.data.watch.WatchState
import app.dowidget.wear.naik.NaikAlertScreen
import app.dowidget.wear.render.ScreenCase
import app.dowidget.wear.render.WearRenderClock

/**
 * App screens x states for the round-watch renders (W5 draws each full screen). Fixed clock, sample data,
 * no WatchStore, no Activity, no animation (everything at its final frame).
 */
object WearUiRender {
    private const val NOW = WearRenderClock.NOW
    private const val MIN = 60_000L

    private fun home(
        state: String,
        s: WatchState?,
        naik: WatchNaik? = null,
        focus: HomeSection = HomeSection.Hero,
        screen: String = "home",
    ) = ScreenCase(screen, state) {
        Frame { HomeScreen(state = s, naik = naik, now = NOW, animate = false, focus = focus) }
    }

    @Composable
    private fun Frame(content: @Composable () -> Unit) = DoWatchApp(content)

    private val normal: WatchState get() = WatchSamples.state(NOW, firstInMin = 7, card = 27_500)

    val cases: List<ScreenCase>
        get() = listOf(
            home("normal", normal),
            // 6:59 is the brief's example; 7 min minus one second.
            home("countdown", WatchSamples.state(NOW - 1_000L, firstInMin = 7, card = 27_500).copy(updatedAt = NOW - 2 * MIN)),
            home("soon", WatchSamples.state(NOW, firstInMin = 1, card = 27_500)),
            home("later", WatchSamples.state(NOW, firstInMin = 75, card = 27_500)),
            home("last", normal.let { it.copy(lastTrainAt = it.trains.first().departAt) }),
            home("done", normal.copy(trains = emptyList(), lastTrainAt = NOW - 30 * MIN)),
            home("no-data", null),
            home("stale", normal.copy(updatedAt = NOW - 60 * MIN, sentAt = NOW - 60 * MIN)),
            home("stale-empty", normal.copy(trains = emptyList(), updatedAt = NOW - 3 * 60 * MIN)),
            home("trains", normal, focus = HomeSection.Trains),
            home("route", normal, focus = HomeSection.Route),
            home("zero", WatchSamples.state(NOW, card = 0), focus = HomeSection.Kmt, screen = "kmt"),
            home("58500", WatchSamples.state(NOW, card = 58_500), focus = HomeSection.Kmt, screen = "kmt"),
            home("low", WatchSamples.state(NOW, card = 4_500), focus = HomeSection.Kmt, screen = "kmt"),
            home("never", WatchSamples.state(NOW, card = null), focus = HomeSection.Kmt, screen = "kmt"),
            home("active", normal, naik = WatchSamples.naik(NOW), focus = HomeSection.Naik, screen = "naik"),
            home("off", normal, naik = null, focus = HomeSection.Naik, screen = "naik"),
            ScreenCase("naik", "alert") {
                DoWatchTheme { NaikAlertScreen(station = "Sudirman", demo = false, animate = false) }
            },
            ScreenCase("naik", "alert-demo") {
                DoWatchTheme { NaikAlertScreen(station = "Manggarai", demo = true, animate = false) }
            },
        )
}
