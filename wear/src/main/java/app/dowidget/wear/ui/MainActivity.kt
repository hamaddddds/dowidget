package app.dowidget.wear.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dowidget.wear.data.WatchStore
import app.dowidget.wear.naik.NaikScheduler
import kotlinx.coroutines.delay

/** The watch app: one list (hero ring, next trains, route, KMT, Mode Naik), fed by WatchStore. */
class MainActivity : ComponentActivity() {

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Mode Naik needs notifications for the ongoing activity and the full-screen alert.
        if (granted) NaikScheduler.apply(this, WatchStore.get(this).naik.value)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = WatchStore.get(this)
        val animate = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
        setContent {
            val state by store.state.collectAsStateWithLifecycle()
            val naik by store.naik.collectAsStateWithLifecycle()
            val now by rememberNow()
            DoWatchApp {
                HomeScreen(
                    state = state,
                    naik = naik,
                    now = now,
                    animate = animate,
                    onTryBuzz = {
                        val to = naik?.takeIf { it.active }?.toName?.takeIf { it.isNotBlank() } ?: state?.toName
                        NaikScheduler.demo(this@MainActivity, to)
                    },
                    onStartNaik = {
                        val n = HomeModel.startNaik(state, System.currentTimeMillis())
                        if (n != null) lifecycleScope.launch {
                            store.saveNaik(n)
                            NaikScheduler.apply(this@MainActivity, n)
                        }
                    },
                    onStopNaik = {
                        val off = naik?.copy(active = false, sentAt = System.currentTimeMillis())
                        lifecycleScope.launch {
                            store.saveNaik(off)
                            NaikScheduler.apply(this@MainActivity, off)
                        }
                    },
                )
            }
        }
        maybeAskNotifications()
    }

    private fun maybeAskNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** Wall clock that ticks on each whole second (the countdown shows seconds). */
@Composable
private fun rememberNow(): State<Long> = produceState(System.currentTimeMillis()) {
    while (true) {
        val t = System.currentTimeMillis()
        value = t
        delay(1_000L - (t % 1_000L) + 5L)
    }
}
