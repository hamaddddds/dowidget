// Lives in :app because :design has no access to :data; the package keeps the BUILD.md name
// `app.dowidget.design.ThemeSwitch` so screens import it from the design package as agreed.
package app.dowidget.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.dowidget.data.DoData
import app.dowidget.data.ThemeMode
import kotlinx.coroutines.launch

/**
 * Sun/moon button that flips the app between light and dark and saves it to Settings.theme.
 * From "Ikut sistem" it switches to the opposite of what is showing now.
 */
@Composable
fun ThemeSwitch(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val stores = remember(context) { DoData.get(context).stores }
    val scope = rememberCoroutineScope()
    val dark = DoTheme.colors.isDark
    ThemeSwitchButton(
        dark = dark,
        onToggle = {
            val next = if (dark) ThemeMode.LIGHT else ThemeMode.DARK
            scope.launch { stores.updateSettings { it.copy(theme = next) } }
        },
        modifier = modifier,
    )
}
