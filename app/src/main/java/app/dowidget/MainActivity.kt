package app.dowidget

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dowidget.data.DoData
import app.dowidget.data.Profile
import app.dowidget.data.Settings
import app.dowidget.data.ThemeMode
import app.dowidget.design.DoTheme
import app.dowidget.design.LocalHapticsEnabled
import app.dowidget.shell.DoRoot

class MainActivity : ComponentActivity() {

    /** Set once the first Settings value arrives, so the splash never reveals the wrong theme. */
    @Volatile
    private var ready = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)

        val start = SystemClock.uptimeMillis()
        splash.setKeepOnScreenCondition { !ready && SystemClock.uptimeMillis() - start < SplashMaxMillis }
        splash.setOnExitAnimationListener { provider ->
            provider.view.animate()
                .alpha(0f)
                .setDuration(SplashFadeMillis)
                .withEndAction { provider.remove() }
                .start()
        }
        enableEdgeToEdge()

        val stores = DoData.get(applicationContext).stores
        setContent {
            val settingsOrNull by remember(stores) { stores.settings }
                .collectAsStateWithLifecycle<Settings?>(initialValue = null)
            val profile by remember(stores) { stores.profile }
                .collectAsStateWithLifecycle(initialValue = Profile())
            val settings = settingsOrNull ?: Settings()
            val loaded = settingsOrNull != null

            val systemDark = isSystemInDarkTheme()
            val dark = when (settings.theme) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> systemDark
            }

            LaunchedEffect(loaded) {
                if (loaded) ready = true
            }

            // Status/navigation bar icons follow the app theme, not only the system one.
            DisposableEffect(dark) {
                val transparent = AndroidColor.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(transparent)
                    else SystemBarStyle.light(transparent, transparent),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(transparent)
                    else SystemBarStyle.light(transparent, transparent),
                )
                onDispose { }
            }

            // DoTheme also treats system animator scale 0 as reduce motion.
            DoTheme(dark = dark, reduceMotion = settings.reduceMotion, accent = Color(profile.accent)) {
                CompositionLocalProvider(LocalHapticsEnabled provides settings.haptics) {
                    DoRoot()
                }
            }
        }
    }

    private companion object {
        const val SplashMaxMillis = 800L
        const val SplashFadeMillis = 200L
    }
}
