package app.dowidget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dowidget.data.DoData
import app.dowidget.data.Profile
import app.dowidget.data.Settings
import app.dowidget.data.ThemeMode
import app.dowidget.data.WidgetSnapshot
import app.dowidget.design.DoTheme
import app.dowidget.design.LocalHapticsEnabled
import app.dowidget.screens.KmtSheet
import app.dowidget.screens.KmtTagInbox
import app.dowidget.shell.DoRoot
import app.dowidget.shell.OpenTarget
import app.dowidget.shell.ShellNav
import app.dowidget.widgets.WidgetCatalog

class MainActivity : ComponentActivity() {

    /** Set once the first Settings value arrives, so the splash never reveals the wrong theme. */
    @Volatile
    private var ready = false

    /** KMT sheet opened by a card tap or a widget, shown over the shell. */
    private val kmtOverlay = mutableStateOf(false)

    private var readerArmed = false
    private var stateReceiverOn = false

    /** Foreground reader mode: any tapped card goes to the KMT sheet (opened if none is showing). */
    private val readerCallback = NfcAdapter.ReaderCallback { tag ->
        runOnUiThread { deliverTag(tag) }
    }

    /** NFC switched on from quick settings while the app is open: arm the reader without a pause/resume. */
    private val nfcStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val state = intent?.getIntExtra(NfcAdapter.EXTRA_ADAPTER_STATE, NfcAdapter.STATE_OFF) ?: return
            if (state == NfcAdapter.STATE_ON) {
                readerArmed = false
                armReader()
            } else if (state == NfcAdapter.STATE_OFF) {
                readerArmed = false
            }
        }
    }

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

        // A recreated activity (rotation, theme) keeps its old intent: handle it only on a fresh start.
        if (savedInstanceState == null) handleIntent(intent)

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

            // Bar icons and the window background follow DoTheme (A9), in step with the theme reveal.

            // DoTheme also treats system animator scale 0 as reduce motion.
            DoTheme(dark = dark, reduceMotion = settings.reduceMotion, accent = Color(profile.accent)) {
                CompositionLocalProvider(LocalHapticsEnabled provides settings.haptics) {
                    DoRoot()
                    if (kmtOverlay.value) {
                        KmtOverlay(onDismiss = { kmtOverlay.value = false })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (!stateReceiverOn) {
            stateReceiverOn = try {
                ContextCompat.registerReceiver(
                    this,
                    nfcStateReceiver,
                    IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                true
            } catch (e: Exception) {
                false
            }
        }
        armReader()
    }

    override fun onPause() {
        disarmReader()
        if (stateReceiverOn) {
            try {
                unregisterReceiver(nfcStateReceiver)
            } catch (e: Exception) {
                // Already gone.
            }
            stateReceiverOn = false
        }
        super.onPause()
    }

    private fun armReader() {
        if (readerArmed) return
        val adapter = NfcAdapter.getDefaultAdapter(this) ?: return
        if (!adapter.isEnabled) return
        val extras = Bundle().apply { putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, ReaderPresenceDelayMs) }
        readerArmed = try {
            adapter.enableReaderMode(this, readerCallback, ReaderFlags, extras)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun disarmReader() {
        if (!readerArmed) return
        readerArmed = false
        val adapter = NfcAdapter.getDefaultAdapter(this) ?: return
        try {
            adapter.disableReaderMode(this)
        } catch (e: Exception) {
            // Activity already gone.
        }
    }

    /** Card tap (Home-screen intent or foreground reader) or widget deep link. */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val action: String? = intent.action
        val tag = if (action != null && action in NfcActions) intent.nfcTag() else null
        if (tag != null) {
            deliverTag(tag)
            // Read once: a later recreation must not read a stale tag again.
            intent.removeExtra(NfcAdapter.EXTRA_TAG)
            return
        }
        val open = intent.getStringExtra(ShellNav.EXTRA_OPEN) ?: intent.getStringExtra(ExtraFromWidget)
        if (open != null) {
            intent.removeExtra(ShellNav.EXTRA_OPEN)
            intent.removeExtra(ExtraFromWidget)
            openTarget(open)
        }
    }

    /**
     * Widget taps send their widget id ("kartu", "krl", "makan", ...); the shell's own strings ("widget:krl",
     * "tab:1", ...) work too. KMT ids open the sheet here, over whatever tab is showing; everything else goes to
     * the shell (DoRoot moves the pager, WidgetTab opens the card).
     */
    private fun openTarget(raw: String) {
        val v = raw.trim().lowercase()
        if (v in KmtIds) {
            openKmtSheet()
            return
        }
        val target = ShellNav.parse(v)
            ?: WidgetCatalog.all.firstOrNull { it.id == v }?.let { OpenTarget.WidgetCard(it.id) }
            ?: OpenTarget.Tab(0)
        ShellNav.open(target)
    }

    private fun deliverTag(tag: Tag) {
        KmtTagInbox.post(tag)
        openKmtSheet()
    }

    /** Opens the overlay sheet unless a KMT sheet (e.g. the Widget tab's) is already showing; that one takes the tag. */
    private fun openKmtSheet() {
        if (KmtTagInbox.openSheets.value == 0) kmtOverlay.value = true
    }

    private companion object {
        const val SplashMaxMillis = 800L
        const val SplashFadeMillis = 200L
        const val ReaderPresenceDelayMs = 500
        const val ExtraFromWidget = "app.dowidget.extra.FROM_WIDGET"
        val KmtIds = setOf("kartu", "kmt", "kartu:scan", "kmt:scan")
        val NfcActions = setOf(
            NfcAdapter.ACTION_TECH_DISCOVERED,
            NfcAdapter.ACTION_TAG_DISCOVERED,
            NfcAdapter.ACTION_NDEF_DISCOVERED,
        )
        val ReaderFlags: Int =
            NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
    }
}

private fun Intent.nfcTag(): Tag? =
    if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java) else legacyTag(this)

@Suppress("DEPRECATION")
private fun legacyTag(intent: Intent): Tag? = intent.getParcelableExtra<Tag>(NfcAdapter.EXTRA_TAG)

/** KMT sheet over the shell, with the route fare for "trips left". Collects the snapshot only while open. */
@Composable
private fun KmtOverlay(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val flow = remember(context) { DoData.get(context).snapshots.snapshot }
    val snapshot by flow.collectAsStateWithLifecycle<WidgetSnapshot?>(initialValue = null)
    val fare = snapshot?.fare?.totalRupiah?.takeIf { it > 0 } ?: OverlayDefaultFare
    val label = snapshot?.route?.let { it.from.name + "\u2013" + it.to.name } ?: "Kranji\u2013Sudirman"
    KmtSheet(onDismiss = onDismiss, fareRupiah = fare, routeLabel = label)
}

/** Kranji–Sudirman, used until the snapshot loads. */
private const val OverlayDefaultFare = 3000
