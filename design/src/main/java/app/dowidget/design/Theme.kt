package app.dowidget.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Placeholder; Agent 1 replaces this with the full v4 theme. */
@Immutable
data class DoColors(val bg: Color, val card: Color, val ink: Color)

val LocalDoColors = staticCompositionLocalOf { DoColors(Color.Black, Color(0xFF1C1C1E), Color.White) }

@Composable
fun DoTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val c = if (dark) DoColors(Color.Black, Color(0xFF1C1C1E), Color.White)
    else DoColors(Color(0xFFF2F2F7), Color.White, Color.Black)
    CompositionLocalProvider(LocalDoColors provides c, content = content)
}

object DoTheme {
    val colors: DoColors @Composable @ReadOnlyComposable get() = LocalDoColors.current
}
