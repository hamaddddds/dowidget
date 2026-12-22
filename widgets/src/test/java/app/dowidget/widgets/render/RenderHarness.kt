package app.dowidget.widgets.render

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.unit.DpSize
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import java.time.Duration
import kotlin.math.roundToInt

/** ham's phone: Samsung, Android 16, ~420 dpi, Indonesian. Canonical qualifier order (locale, w, h, orientation, night, density). */
const val RENDER_QUALIFIERS = "in-rID-w411dp-h891dp-port-notnight-420dpi"

/**
 * Turns one Glance composable into pixels the way a launcher would:
 * Glance content -> RemoteViews (GlanceRemoteViews, the same translator the live widget uses)
 * -> RemoteViews.apply into a host FrameLayout of the exact cell size -> picture over a checker "wallpaper".
 *
 * Capture path 1 ("hw"): the host sits in a real Activity window and is copied with PixelCopy, which Robolectric
 * renders through HardwareRenderer in NATIVE graphics mode, so outline clipping (Glance cornerRadius) shows.
 * Capture path 2 ("sw", fallback): measure/layout by hand and View.draw into a Canvas. Software drawing ignores
 * outline clipping, so the picture is clipped to the system widget radius to approximate the launcher.
 */
internal class RenderHarness {

    companion object {
        const val QUALIFIERS = RENDER_QUALIFIERS
        const val MARGIN_DP = 12f
        private const val CHECKER_DP = 8f
        private const val COMPOSE_TIMEOUT_MS = 10_000L
    }

    private val app: Context get() = RuntimeEnvironment.getApplication()
    private var controller: ActivityController<Activity>? = null
    private var activity: Activity? = null
    private var composeOnMain = false
    private var windowFailures = 0

    /** Last reason the window path failed (written to the summary once). */
    var windowFailure: String? = null
        private set

    val density: Float get() = app.resources.displayMetrics.density

    fun dp(v: Float): Int = (v * density).roundToInt()

    /** Switches light/dark for everything composed and applied after this call. */
    fun setNight(night: Boolean) {
        closeActivity()
        RuntimeEnvironment.setQualifiers(if (night) "+night" else "+notnight")
        idle()
    }

    fun close() = closeActivity()

    private fun closeActivity() {
        val c = controller
        controller = null
        activity = null
        if (c != null) runCatching { c.pause().stop().destroy() }
    }

    private fun ensureActivity(): Activity {
        activity?.let { return it }
        val c = Robolectric.buildActivity(Activity::class.java)
        // No action bar / status bar over the capture (build 6 renders had the title bar on top of each widget).
        c.get().setTheme(android.R.style.Theme_Material_NoActionBar_Fullscreen)
        c.setup()
        controller = c
        val a = c.get()
        activity = a
        idle()
        return a
    }

    private fun idle() {
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        looper.idleFor(Duration.ofMillis(32))
    }

    // ---------------------------------------------------------------- compose

    /** Glance content -> RemoteViews at [size] (LocalSize.current == size inside [content]). */
    fun compose(size: DpSize, content: @Composable () -> Unit): RemoteViews {
        if (!composeOnMain) {
            try {
                return composeInBackground(size, content)
            } catch (t: Throwable) {
                // Glance touching a Looper/Handler off the main thread: compose on the main thread from now on.
                if (!mentionsLooper(t)) throw t
                composeOnMain = true
            }
        }
        return composeOnMainThread(size, content)
    }

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private suspend fun glanceCompose(size: DpSize, content: @Composable () -> Unit): RemoteViews =
        GlanceRemoteViews().compose(app, size) { content() }.remoteViews

    /**
     * Composes on Dispatchers.Default while this (main) thread keeps pumping the main Looper,
     * so nothing deadlocks if Glance dispatches to Dispatchers.Main internally.
     */
    private fun composeInBackground(size: DpSize, content: @Composable () -> Unit): RemoteViews {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + ImmediateFrameClock)
        try {
            val deferred = scope.async { withTimeout(COMPOSE_TIMEOUT_MS) { glanceCompose(size, content) } }
            val looper = shadowOf(Looper.getMainLooper())
            val deadline = System.currentTimeMillis() + COMPOSE_TIMEOUT_MS + 5_000L
            while (!deferred.isCompleted) {
                looper.idle()
                if (System.currentTimeMillis() > deadline) throw timeout()
                Thread.sleep(2)
            }
            return try {
                runBlocking { deferred.await() }
            } catch (e: TimeoutCancellationException) {
                throw timeout()
            }
        } finally {
            scope.cancel()
        }
    }

    private fun composeOnMainThread(size: DpSize, content: @Composable () -> Unit): RemoteViews = try {
        runBlocking(ImmediateFrameClock) { withTimeout(COMPOSE_TIMEOUT_MS) { glanceCompose(size, content) } }
    } catch (e: TimeoutCancellationException) {
        throw timeout()
    }

    private fun timeout() = RenderTimeoutException(
        "Glance compose did not finish in $COMPOSE_TIMEOUT_MS ms (LaunchedEffect / collectAsState / state writes " +
            "inside the content wait for frames that never come; pass data in instead)",
    )

    private fun mentionsLooper(t: Throwable): Boolean {
        var c: Throwable? = t
        var guard = 0
        while (c != null && guard++ < 10) {
            if (c.message?.contains("Looper", ignoreCase = true) == true) return true
            c = c.cause
        }
        return false
    }

    // ---------------------------------------------------------------- capture

    class Shot(val bitmap: Bitmap, val mode: String)

    /** Applies [rv] into a host of exactly [size] and returns the picture with [MARGIN_DP] of wallpaper around it. */
    fun capture(rv: RemoteViews, size: DpSize, night: Boolean): Shot {
        val w = dp(size.width.value)
        val h = dp(size.height.value)
        val m = dp(MARGIN_DP)
        if (windowFailures < 3) {
            try {
                val bmp = captureInWindow(rv, w, h, m, night)
                windowFailures = 0
                return Shot(bmp, if (hardwarePathAvailable()) "hw" else "sw-window")
            } catch (t: Throwable) {
                windowFailures++
                if (windowFailure == null) windowFailure = t.stackTraceToString()
                closeActivity()
            }
        }
        return Shot(captureSoftware(rv, w, h, m, night), "sw")
    }

    private fun captureInWindow(rv: RemoteViews, w: Int, h: Int, m: Int, night: Boolean): Bitmap {
        val act = ensureActivity()
        val root = FrameLayout(act)
        root.background = wallpaper(night)
        val host = FrameLayout(act)
        root.addView(host, FrameLayout.LayoutParams(w, h).apply { setMargins(m, m, 0, 0) })
        addWidget(rv, act, host)
        act.setContentView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.requestLayout()
        idle()
        idle()
        check(host.width == w && host.height == h) {
            "host laid out at ${host.width}x${host.height}, wanted ${w}x$h (window ${act.window.decorView.width}x${act.window.decorView.height})"
        }
        val loc = IntArray(2)
        host.getLocationInWindow(loc)
        val src = Rect(loc[0] - m, loc[1] - m, loc[0] + w + m, loc[1] + h + m)
        val out = Bitmap.createBitmap(src.width(), src.height(), Bitmap.Config.ARGB_8888)
        var result = Int.MIN_VALUE
        PixelCopy.request(
            act.window, src, out,
            PixelCopy.OnPixelCopyFinishedListener { r -> result = r },
            Handler(Looper.getMainLooper()),
        )
        idle()
        check(result == PixelCopy.SUCCESS) { "PixelCopy result $result" }
        return out
    }

    private fun captureSoftware(rv: RemoteViews, w: Int, h: Int, m: Int, night: Boolean): Bitmap {
        val host = FrameLayout(app)
        host.layoutParams = ViewGroup.LayoutParams(w, h)
        addWidget(rv, app, host)
        host.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
        )
        host.layout(0, 0, w, h)
        val out = Bitmap.createBitmap(w + 2 * m, h + 2 * m, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val wp = wallpaper(night)
        wp.setBounds(0, 0, out.width, out.height)
        wp.draw(canvas)
        canvas.save()
        canvas.translate(m.toFloat(), m.toFloat())
        val r = systemRadiusPx()
        canvas.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, Path.Direction.CW) })
        host.draw(canvas)
        canvas.restore()
        canvas.setBitmap(null)
        return out
    }

    private fun addWidget(rv: RemoteViews, context: Context, host: FrameLayout) {
        val v = rv.apply(context, host)
        val lp = v.layoutParams
        if (lp == null) {
            host.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        } else {
            host.addView(v)
        }
    }

    private fun systemRadiusPx(): Float {
        if (Build.VERSION.SDK_INT >= 31) {
            runCatching {
                return app.resources.getDimension(android.R.dimen.system_app_widget_background_radius)
            }
        }
        return 22f * density
    }

    /** Neutral checker so transparent areas and rounded corners are obvious. Light and dark wallpapers differ. */
    private fun wallpaper(night: Boolean): BitmapDrawable {
        val cell = dp(CHECKER_DP).coerceAtLeast(2)
        val a = if (night) 0xFF3A3A3C.toInt() else 0xFFD8D8DD.toInt()
        val b = if (night) 0xFF2A2A2C.toInt() else 0xFFC4C4CA.toInt()
        val tile = Bitmap.createBitmap(cell * 2, cell * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(tile)
        c.drawColor(a)
        val p = android.graphics.Paint().apply { color = b }
        c.drawRect(cell.toFloat(), 0f, (cell * 2).toFloat(), cell.toFloat(), p)
        c.drawRect(0f, cell.toFloat(), cell.toFloat(), (cell * 2).toFloat(), p)
        c.setBitmap(null)
        return BitmapDrawable(app.resources, tile).apply { setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
    }

    /** Robolectric's own check for the hardware screenshot path (package-private; for the log only). */
    private fun hardwarePathAvailable(): Boolean = runCatching {
        val decor = activity?.window?.decorView ?: return false
        val cls = Class.forName("org.robolectric.shadows.HardwareRenderingScreenshot")
        val m = cls.getDeclaredMethod("canTakeScreenshot", View::class.java)
        m.isAccessible = true
        m.invoke(null, decor) as Boolean
    }.getOrDefault(false)
}

internal class RenderTimeoutException(message: String) : RuntimeException(message)

/** Frames never wait: Glance compositions have no animations, so recomposition runs as soon as work appears. */
private object ImmediateFrameClock : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R = onFrame(System.nanoTime())
}
