package app.dowidget.wear.render

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.ResourceBuilders.Resources

/** Fixed clock for every render: 2026-12-22 12:20 WIB (same as the phone widget renders). */
object WearRenderClock { const val NOW = 1797916800000L }

/** One app screen in one state. The harness draws [content] full-screen on a round watch. */
class ScreenCase(val screen: String, val state: String, val content: @Composable () -> Unit)

/** One tile layout in one state. The harness inflates it with the real tiles renderer. */
class TileCase(
    val tile: String,
    val state: String,
    val layout: (Context, DeviceParameters) -> LayoutElement,
    val resources: (Context) -> Resources,
)

/**
 * Complication in one state, drawn by the harness as the text a watch face would show
 * (title / text / ranged value), since a real watch face is not available in a test.
 */
class ComplicationCase(
    val complication: String,
    val state: String,
    val type: String,       // "SHORT_TEXT", "LONG_TEXT", "RANGED_VALUE"
    val title: String?,
    val text: String,
    val rangedValue: Float? = null,
)

/** Lead-owned registry: each owner fills its own Render object; the harness (W5) reads these lists. */
object WearRenderRegistry {
    val screens: List<ScreenCase> get() = app.dowidget.wear.ui.WearUiRender.cases
    val tiles: List<TileCase> get() = app.dowidget.wear.tile.KrlTileRender.cases
    val complications: List<ComplicationCase> get() = app.dowidget.wear.complication.ComplicationRender.cases
}
