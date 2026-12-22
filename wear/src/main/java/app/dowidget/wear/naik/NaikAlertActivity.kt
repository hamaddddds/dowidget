package app.dowidget.wear.naik

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Text
import app.dowidget.wear.R
import app.dowidget.wear.ui.DoWatchTheme
import app.dowidget.wear.ui.WC

/** Full-screen "Turun berikutnya" alert, opened by the Mode Naik buzz (full-screen intent). */
class NaikAlertActivity : ComponentActivity() {
    private var station by mutableStateOf("")
    private var demo by mutableStateOf(false)
    private val autoClose = Runnable { close() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        read(intent)
        val animate = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
        setContent {
            DoWatchTheme {
                NaikAlertScreen(station = station, demo = demo, animate = animate, onOk = { close() })
            }
        }
        window.decorView.postDelayed(autoClose, AUTO_CLOSE_MS)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        read(intent)
    }

    override fun onResume() {
        super.onResume()
        // On screen now: the heads-up copy of the alert is no longer needed (the buzz runs on its own).
        NotificationManagerCompat.from(this).cancel(NaikScheduler.ID_ALERT)
    }

    override fun onDestroy() {
        window.decorView.removeCallbacks(autoClose)
        super.onDestroy()
    }

    private fun read(i: Intent?) {
        station = i?.getStringExtra(NaikScheduler.EXTRA_STATION).orEmpty()
            .ifBlank { getString(R.string.naik_station_fallback) }
        demo = i?.getBooleanExtra(NaikScheduler.EXTRA_DEMO, false) ?: false
    }

    private fun close() {
        NaikScheduler.dismissAlert(this)
        if (!isFinishing) finish()
    }

    private companion object {
        const val AUTO_CLOSE_MS = 2 * 60_000L
    }
}

/** Pure alert screen: big solid icon, "Turun berikutnya", the station, one "Oke". */
@Composable
fun NaikAlertScreen(station: String, demo: Boolean, animate: Boolean = true, onOk: () -> Unit = {}) {
    Box(Modifier.fillMaxSize().background(WC.Ground), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(if (demo) 62.dp else 78.dp), contentAlignment = Alignment.Center) {
                if (animate) {
                    val t = rememberInfiniteTransition(label = "ripple")
                    val k by t.animateFloat(
                        initialValue = 0f, targetValue = 1f,
                        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Restart), label = "k",
                    )
                    Box(
                        Modifier.size(if (demo) 50.dp else 60.dp)
                            .graphicsLayer {
                                val s = 1f + 0.3f * k
                                scaleX = s
                                scaleY = s
                                alpha = 0.55f * (1f - k)
                            }
                            .clip(CircleShape)
                            .background(WC.BlueBright),
                    )
                }
                Box(
                    Modifier.size(if (demo) 50.dp else 60.dp).clip(CircleShape).background(WC.Blue),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.naik_exit),
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        colorFilter = ColorFilter.tint(WC.Ink),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            if (demo) {
                Text(text = stringResource(R.string.naik_alert_demo), color = WC.Ink3, fontSize = 11.sp)
            }
            Text(text = stringResource(R.string.naik_alert_title), color = WC.Ink2, fontSize = 14.sp)
            Text(
                text = station,
                color = WC.Ink,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
            Spacer(Modifier.height(if (demo) 4.dp else 8.dp))
            Button(
                onClick = onOk,
                modifier = Modifier.fillMaxWidth(0.62f),
                colors = ButtonDefaults.buttonColors(containerColor = WC.Blue, contentColor = WC.Ink),
                label = {
                    Text(
                        text = stringResource(R.string.naik_ok),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                },
            )
        }
    }
}
