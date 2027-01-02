package net.prototux.aare.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Takes the last delete on a page back: a line at the bottom of the page that says what is gone,
 * with Undo, for ten seconds or until the next delete. Leaving the page ends it.
 */
internal class UndoOffer(private val host: SnackbarHostState, private val scope: CoroutineScope, private val undoLabel: String) {
    fun show(message: String, undo: () -> Unit) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            if (host.showSnackbar(message, undoLabel, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) undo()
        }
    }
}

/** The page's [UndoOffer]; null outside a page (a preview). */
internal val LocalUndoOffer = staticCompositionLocalOf<UndoOffer?> { null }

/** This list with [item] back at [index], or at the end if the list got shorter since; itself if [item] is there. */
internal fun <T> List<T>.withBack(item: T, index: Int): List<T> =
    if (item in this) this else toMutableList().apply { add(index.coerceIn(0, size), item) }
