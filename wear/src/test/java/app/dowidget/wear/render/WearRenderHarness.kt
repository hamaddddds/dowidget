package app.dowidget.wear.render

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.LayoutElementBuilders
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import java.time.Duration

/** Galaxy Watch 4 44 mm: 454x454 px round, xhdpi (2.0) => 227 dp. Canonical Robolectric qualifier order. */
const val WEAR_QUALIFIERS = "w227dp-h227dp-round-watch-xhdpi"

/**
 * Draws watch screens (Compose) and tiles (the real ProtoLayout tiles renderer) on a round 454x454 screen.
 *
 * Capture path "hw": the host view sits in a real Activity window and is copied with PixelCopy, which Robolectric
 * renders through HardwareRenderer in NATIVE graphics mode (same as the phone widget renders).
 * Capture path "sw" (fallback): measure/layout by hand and View.draw into a Canvas.
 * Every picture then gets the round mask: black outside the circle and a thin grey bezel ring.
 */
internal class WearRenderHarness {

    companion object {
        const val SIZE_PX = 454
        const val SCREEN_DP = 227
        /** Time given to entrance animations (ring sweep, fades) before the picture is taken. */
        const val SCREEN_SETTLE_MS = 2_000L
        const val TILE_SETTLE_MS = 600L
        const val TILE_TIMEOUT_MS = 10_000L
        private const val BEZEL = 0xFF4A4D55.toInt()
    }

    class Shot(val bitmap: Bitmap, val mode: String)

    private val app: Context get() = RuntimeEnvironment.getApplication()
    private var controller: ActivityController<*>? = null
    private var useMainActivity = false
    private var windowFailures = 0
    private var openTile: AutoCloseable? = null

    /** First reason the window (PixelCopy) path failed, written once to the summary. */
    var windowFailure: String? = null
        private set

    /** Set when plain ComponentActivity could not be started and MainActivity was used as the host instead. */
    var activityNote: String? = null
        private set

    val density: Float get() = app.resources.displayMetrics.density

    fun describeDisplay(): String = runCatching {
        val dm = app.resources.displayMetrics
        val cfg = app.resources.configuration
        "display ${dm.widthPixels}x${dm.heightPixels} px, density ${dm.density}, " +
            "screenWidthDp ${cfg.screenWidthDp}, round ${cfg.isScreenRound}, uiMode 0x${Integer.toHexString(cfg.uiMode)}"
    }.getOrElse { "display: ${it.javaClass.simpleName}: ${it.message}" }

    fun close() {
        runCatching { openTile?.close() }
        openTile = null
        val c = controller
        controller = null
        if (c != null) runCatching { c.pause().stop().destroy() }
        runCatching { idle() }
    }

    // ------------------------------------------------------------------ activity

    private fun newActivity(): ComponentActivity {
        close()
        if (useMainActivity) return start(app.dowidget.wear.ui.MainActivity::class.java)
        return try {
            start(ComponentActivity::class.java)
        } catch (t: Throwable) {
            // Fallback: the app's own launcher activity (declared in the manifest); its content is replaced below.
            activityNote = "plain ComponentActivity failed, using ui.MainActivity as host:\n${t.stackTraceToString()}"
            close()
            useMainActivity = true
            start(app.dowidget.wear.ui.MainActivity::class.java)
        }
    }

    private fun <T : ComponentActivity> start(cls: Class<T>): T {
        val c: ActivityController<T> = Robolectric.buildActivity(cls)
        controller = c
        // No title bar over the captures (the phone harness had that bug).
        c.get().setTheme(android.R.style.Theme_DeviceDefault_NoActionBar)
        c.setup()
        idle()
        return c.get()
    }

    private fun idle() {
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        looper.idleFor(Duration.ofMillis(32))
    }

    /** Advances the main looper clock frame by frame so Choreographer frames (Compose, animators) run. */
    private fun settle(ms: Long) {
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        var t = 0L
        while (t < ms) {
            looper.idleFor(Duration.ofMillis(16))
            t += 16
        }
        looper.idle()
    }

    private fun hostIn(act: Activity, host: View) {
        val root = FrameLayout(act)
        root.setBackgroundColor(Color.BLACK)
        root.addView(host, FrameLayout.LayoutParams(SIZE_PX, SIZE_PX))
        act.setContentView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.requestLayout()
        idle()
    }

    // ------------------------------------------------------------------ screens

    fun renderScreen(content: @Composable () -> Unit): Shot {
        try {
            val act = newActivity()
            val host = ComposeView(act)
            host.setBackgroundColor(Color.BLACK)
            host.setContent(content)
            hostIn(act, host)
            settle(SCREEN_SETTLE_MS)
            return capture(act, host)
        } finally {
            close()
        }
    }

    // ------------------------------------------------------------------ tiles

    fun deviceParameters(): DeviceParameters {
        val b = DeviceParameters.Builder()
            .setScreenWidthDp(SCREEN_DP)
            .setScreenHeightDp(SCREEN_DP)
            .setScreenDensity(density)
            .setScreenShape(DeviceParametersBuilders.SCREEN_SHAPE_ROUND)
            .setDevicePlatform(DeviceParametersBuilders.DEVICE_PLATFORM_WEAR_OS)
        // Optional setters (not in every ProtoLayout version): looked up by reflection so this always compiles.
        runCatching {
            b.javaClass.getMethod("setFontScale", Float::class.javaPrimitiveType).invoke(b, 1f)
        }
        runCatching {
            val m = b.javaClass.methods.first { it.name == "setRendererSchemaVersion" && it.parameterCount == 1 }
            val vb = Class.forName(m.parameterTypes[0].name + "\$Builder").getConstructor().newInstance()
            vb.javaClass.getMethod("setMajor", Int::class.javaPrimitiveType).invoke(vb, 1)
            vb.javaClass.getMethod("setMinor", Int::class.javaPrimitiveType).invoke(vb, 400)
            m.invoke(b, vb.javaClass.getMethod("build").invoke(vb))
        }
        return b.build()
    }

    fun renderTile(case: TileCase): Shot {
        try {
            val act = newActivity()
            val host = FrameLayout(act)
            host.setBackgroundColor(Color.BLACK)
            hostIn(act, host)
            val element = case.layout(act, deviceParameters())
            val resources = case.resources(act)
            val layout = LayoutElementBuilders.Layout.Builder().setRoot(element).build()
            openTile = TileInflater.inflate(act, layout, resources, host, TILE_TIMEOUT_MS) { pump() }
            host.requestLayout()
            settle(TILE_SETTLE_MS)
            check(host.childCount > 0) { "tiles renderer attached no view to the host" }
            return capture(act, host)
        } finally {
            close()
        }
    }

    private fun pump() {
        shadowOf(Looper.getMainLooper()).idle()
    }

    // ------------------------------------------------------------------ capture

    private fun capture(act: Activity, host: View): Shot {
        val w = SIZE_PX
        val h = SIZE_PX
        if (windowFailures < 3) {
            try {
                check(host.width == w && host.height == h) {
                    "host laid out at ${host.width}x${host.height}, wanted ${w}x$h " +
                        "(window ${act.window.decorView.width}x${act.window.decorView.height})"
                }
                val loc = IntArray(2)
                host.getLocationInWindow(loc)
                val src = Rect(loc[0], loc[1], loc[0] + w, loc[1] + h)
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                var result = Int.MIN_VALUE
                PixelCopy.request(
                    act.window, src, out,
                    PixelCopy.OnPixelCopyFinishedListener { r -> result = r },
                    Handler(Looper.getMainLooper()),
                )
                idle()
                check(result == PixelCopy.SUCCESS) { "PixelCopy result $result" }
                windowFailures = 0
                val mode = if (hardwarePathAvailable(act)) "hw" else "sw-window"
                return Shot(roundMask(out), mode)
            } catch (t: Throwable) {
                windowFailures++
                if (windowFailure == null) windowFailure = t.stackTraceToString()
            }
        }
        return Shot(roundMask(drawSoftware(host, w, h)), "sw")
    }

    private fun drawSoftware(host: View, w: Int, h: Int): Bitmap {
        host.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
        )
        host.layout(host.left, host.top, host.left + w, host.top + h)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.BLACK)
        host.draw(c)
        c.setBitmap(null)
        return out
    }

    /** Black outside the screen circle and a thin grey ring for the bezel, so round clipping shows. */
    fun roundMask(src: Bitmap): Bitmap {
        val out = if (src.isMutable) src else src.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        val r = minOf(w, h) / 2f
        val outside = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRect(0f, 0f, w, h, Path.Direction.CW)
            addCircle(w / 2f, h / 2f, r, Path.Direction.CW)
        }
        c.drawPath(outside, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.FILL })
        c.drawCircle(
            w / 2f, h / 2f, r - 1.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BEZEL; style = Paint.Style.STROKE; strokeWidth = 3f },
        )
        c.setBitmap(null)
        return out
    }

    /** Robolectric's own check for the hardware screenshot path (package-private; for the log only). */
    private fun hardwarePathAvailable(act: Activity): Boolean = runCatching {
        val decor = act.window?.decorView ?: return false
        val cls = Class.forName("org.robolectric.shadows.HardwareRenderingScreenshot")
        val m = cls.getDeclaredMethod("canTakeScreenshot", View::class.java)
        m.isAccessible = true
        m.invoke(null, decor) as Boolean
    }.getOrDefault(false)
}

internal class WearRenderTimeoutException(message: String) : RuntimeException(message)
