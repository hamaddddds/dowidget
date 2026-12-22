package app.dowidget.shell

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where an outside entry point (widget tap, NFC intent, notification) wants the app to open. */
sealed interface OpenTarget {
    /** 0 Widget, 1 Profil, 2 Setelan. */
    data class Tab(val index: Int) : OpenTarget

    /** A widget card on the Widget tab, by WidgetSpec.id from WidgetCatalog. */
    data class WidgetCard(val widgetId: String) : OpenTarget

    /** Widget tab with the KMT scan sheet open. */
    data object KmtScan : OpenTarget
}

/**
 * Process-wide hand-off between MainActivity (A1) and the shell. MainActivity calls [handle] from onCreate
 * (only when savedInstanceState == null) and from onNewIntent. DoRoot collects [requests], moves the pager
 * and calls [consume]. Requests for the Widget tab (a card or the KMT sheet) are then republished on
 * [widgetTabRequests] for WidgetTab, which calls [consumeWidgetTabRequest] once it has opened them.
 */
object ShellNav {
    const val EXTRA_OPEN = "dowidget.open"

    private val _requests = MutableStateFlow<OpenTarget?>(null)
    val requests: StateFlow<OpenTarget?> = _requests.asStateFlow()

    private val _widgetTabRequests = MutableStateFlow<OpenTarget?>(null)
    val widgetTabRequests: StateFlow<OpenTarget?> = _widgetTabRequests.asStateFlow()

    fun open(target: OpenTarget) {
        _requests.value = target
    }

    /** Reads and removes the `dowidget.open` extra. Returns true when it queued a target. */
    fun handle(intent: Intent?): Boolean {
        val raw = intent?.getStringExtra(EXTRA_OPEN) ?: return false
        intent.removeExtra(EXTRA_OPEN)
        val target = parse(raw) ?: return false
        open(target)
        return true
    }

    fun parse(value: String?): OpenTarget? {
        val v = value?.trim()?.lowercase() ?: return null
        return when {
            v == "widget" || v == "widgets" || v == "tab:0" -> OpenTarget.Tab(0)
            v == "profil" || v == "profile" || v == "tab:1" -> OpenTarget.Tab(1)
            v == "setelan" || v == "settings" || v == "tab:2" -> OpenTarget.Tab(2)
            v == "kmt" || v == "kartu:scan" || v == "kmt:scan" -> OpenTarget.KmtScan
            v.startsWith("widget:") -> v.removePrefix("widget:").trim()
                .takeIf { it.isNotEmpty() }
                ?.let { OpenTarget.WidgetCard(it) }
            else -> null
        }
    }

    /** DoRoot: the pager has moved for [target]. */
    fun consume(target: OpenTarget) {
        _requests.compareAndSet(target, null)
        if (target is OpenTarget.WidgetCard || target is OpenTarget.KmtScan) {
            _widgetTabRequests.value = target
        }
    }

    /** WidgetTab: the card / sheet for [target] is open. */
    fun consumeWidgetTabRequest(target: OpenTarget) {
        _widgetTabRequests.compareAndSet(target, null)
    }

    /** Tab index a target lives on. */
    fun tabOf(target: OpenTarget): Int = when (target) {
        is OpenTarget.Tab -> target.index.coerceIn(0, TabCount - 1)
        is OpenTarget.WidgetCard, is OpenTarget.KmtScan -> 0
    }
}
