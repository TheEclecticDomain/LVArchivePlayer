package theeclecticdomain.lvarchiveplayer.util

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Simple global snackbar bus.
 *
 * Why global?
 * - Most actions (save/queue/hide/etc.) happen inside leaf composables.
 * - We want one consistent SnackbarHost at the app root.
 */
object SnackbarManager {

    data class SnackbarEvent(
        val message: String,
        val actionLabel: String? = null
    )

    private val _events = MutableSharedFlow<SnackbarEvent>(extraBufferCapacity = 32)
    val events = _events.asSharedFlow()

    fun show(message: String, actionLabel: String? = null) {
        _events.tryEmit(SnackbarEvent(message = message, actionLabel = actionLabel))
    }
}
