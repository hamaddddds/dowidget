package app.dowidget.widgets.render

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.dowidget.widgets.WidgetSize

/**
 * Round 2 contract (main session owns this file). Every widget package exposes
 * `internal object XxxRender { val cases: List<RenderCase> }` with its real Glance content fed fixed sample data,
 * so CI can render every widget at every size, light and dark, into PNGs before an APK ships.
 *
 * Rules for [content]: the same composable the widget's provideContent draws (NOT a copy), reading only the data
 * passed in from the case (no DoData, no DataStore, no network, no System.currentTimeMillis: use [RenderClock.NOW]).
 * It must pick its layout from `bucketFor(LocalSize.current)` like the live widget does.
 */
class RenderCase(
    val widget: String,           // catalog id, e.g. "krl"
    val state: String,            // short state name, e.g. "normal", "empty", "late", "error"
    val sizes: List<WidgetSize>,  // buckets this widget supports
    val content: @Composable () -> Unit,
)

object RenderClock {
    /** 2026-12-22 12:20:00 Asia/Jakarta. */
    const val NOW: Long = 1797916800000L
}

/**
 * Real sizes each bucket is drawn at: the smallest room (Glance bucket minimum) and the room a Samsung One UI
 * home screen gives (4x2 measured at about 357 x 189 dp on ham's phone). Widgets use SizeMode.Exact, so
 * LocalSize.current is the real size and layouts must fill it.
 */
val RenderSizes: Map<WidgetSize, List<Pair<String, DpSize>>> = mapOf(
    WidgetSize.S1x1 to listOf("min" to DpSize(57.dp, 57.dp), "samsung" to DpSize(89.dp, 94.dp)),
    WidgetSize.S2x1 to listOf("min" to DpSize(130.dp, 57.dp), "samsung" to DpSize(178.dp, 94.dp)),
    WidgetSize.S2x2 to listOf("min" to DpSize(130.dp, 130.dp), "samsung" to DpSize(178.dp, 189.dp)),
    WidgetSize.S4x1 to listOf("min" to DpSize(276.dp, 57.dp), "samsung" to DpSize(357.dp, 94.dp)),
    WidgetSize.S4x2 to listOf("min" to DpSize(276.dp, 130.dp), "samsung" to DpSize(357.dp, 189.dp)),
    WidgetSize.S4x4 to listOf("min" to DpSize(276.dp, 276.dp), "samsung" to DpSize(357.dp, 384.dp)),
)
