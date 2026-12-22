// Lives in :app because :design has no access to :data; the package keeps the BUILD.md name
// `app.dowidget.design.ThemeSwitch` so screens import it from the design package as agreed.
package app.dowidget.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.dowidget.data.DoData
import app.dowidget.data.Stores
import app.dowidget.data.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Theme saves must finish even if the screen that started them goes away. */
private val themeSaveScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/** Saves a theme choice in the background (used by ThemeSwitch and Setelan). */
internal fun saveThemeMode(stores: Stores, mode: ThemeMode) {
    themeSaveScope.launch {
        try {
            stores.updateSettings { it.copy(theme = mode) }
        } catch (e: Exception) {
            // The optimistic flip times out by itself if the save never lands.
        }
    }
}

/**
 * Sun/moon button that flips the app between light and dark and saves it to Settings.theme.
 * From "Ikut sistem" it switches to the opposite of what is showing now.
 *
 * The flip is optimistic: [ThemeReveal.request] shows the new theme on the next frame (with the circular
 * reveal from this button) and the save runs in the background on a scope that outlives the screen.
 */
@Composable
fun ThemeSwitch(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val stores = remember(context) { DoData.get(context).stores }
    val dark = DoTheme.colors.isDark
    ThemeSwitchButton(
        dark = dark,
        onToggle = {
            val nextDark = !dark
            ThemeReveal.request(nextDark)
            val next = if (nextDark) ThemeMode.DARK else ThemeMode.LIGHT
            saveThemeMode(stores, next)
        },
        modifier = modifier,
    )
}
