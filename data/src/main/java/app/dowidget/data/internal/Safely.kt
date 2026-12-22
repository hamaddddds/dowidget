package app.dowidget.data.internal

import kotlinx.coroutines.CancellationException

/** Runs [block], ignoring failures but never swallowing coroutine cancellation. */
internal inline fun attempt(block: () -> Unit) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // best effort
    }
}

/** [block]'s value, or null when it fails (cancellation still propagates). */
internal inline fun <T> orNull(block: () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}
