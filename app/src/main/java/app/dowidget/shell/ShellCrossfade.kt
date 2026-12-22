package app.dowidget.shell

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One-shot screen cross-fade for the theme switch (for A9's ThemeSwitch), so a theme change costs ONE
 * recomposition instead of one per animation frame:
 *
 * ```
 * scope.launch { ShellCrossfade.run { stores.updateSettings { it.copy(theme = next) } } }
 * ```
 *
 * DoRoot snapshots the whole screen to a bitmap, lays it on top, runs [change], waits until the theme has
 * really flipped (DoTheme.colors.isDark changed), then fades the snapshot out (about 320 ms, 150 ms when
 * motion is reduced). While [active] is true the theme colours can SNAP (no animateColorAsState): the
 * snapshot hides the jump. If the snapshot fails or DoRoot is not on screen, [change] just runs.
 */
object ShellCrossfade {
    internal interface Host {
        /** Shows a snapshot of the current screen on top. False when it could not take one. */
        suspend fun capture(): Boolean

        /** Waits for the new theme to be on screen under the snapshot, then fades the snapshot out. */
        suspend fun reveal()

        /** Removes the snapshot at once (also after a cancel). Safe to call twice. */
        fun clear()
    }

    @Volatile
    internal var host: Host? = null

    private val _active = MutableStateFlow(false)

    /** True from the snapshot until the fade-out has ended. DoTheme may snap colours while this is true. */
    val active: StateFlow<Boolean> = _active.asStateFlow()

    suspend fun run(change: suspend () -> Unit) {
        val h = host
        if (h == null || _active.value) {
            change()
            return
        }
        try {
            val captured = try {
                h.capture()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                false
            }
            if (!captured) {
                h.clear()
                change()
                return
            }
            _active.value = true
            change()
            h.reveal()
        } finally {
            h.clear()
            _active.value = false
        }
    }
}
