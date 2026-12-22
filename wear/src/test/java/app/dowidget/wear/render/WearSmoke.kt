package app.dowidget.wear.render

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.protolayout.ColorBuilders
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ResourceBuilders
import app.dowidget.wear.core.WearColors

/**
 * Pipeline self-tests: a trivial Compose screen and a trivial ProtoLayout tile. If these render and a real case
 * doesn't, the problem is in that case, not in the harness. They run even while the registry lists are stubs.
 */
internal object WearSmoke {
    val screens: List<ScreenCase> = listOf(
        ScreenCase("_smoke", "ok") {
            MaterialTheme {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color(WearColors.Ground)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "DoWidget OK", color = Color(WearColors.KrlBlueBright))
                }
            }
        },
    )

    val tiles: List<TileCase> = listOf(
        TileCase(
            tile = "_smoke",
            state = "ok",
            layout = { _, _ ->
                LayoutElementBuilders.Box.Builder()
                    .setWidth(DimensionBuilders.expand())
                    .setHeight(DimensionBuilders.expand())
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                    .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                    .addContent(
                        LayoutElementBuilders.Text.Builder()
                            .setText("DoWidget OK")
                            .setFontStyle(
                                LayoutElementBuilders.FontStyle.Builder()
                                    .setSize(DimensionBuilders.sp(22f))
                                    .setColor(ColorBuilders.argb(WearColors.KrlBlueBright.toInt()))
                                    .build(),
                            )
                            .build(),
                    )
                    .build()
            },
            resources = { _ -> ResourceBuilders.Resources.Builder().setVersion("smoke").build() },
        ),
    )
}
