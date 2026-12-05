package io.github.benji377.timety.ui.components.common

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Snackbars on [hostState], shown from a [scope] that lives as long as the host. Material removes
 * a snackbar when the coroutine showing it is cancelled, so a snackbar shown from the scope of a
 * row, a dialog or a list item would vanish, Undo and all, as soon as that composable leaves.
 */
class Snackbars(val hostState: SnackbarHostState, private val scope: CoroutineScope) {
    fun show(message: String) {
        scope.launch { hostState.showSnackbar(message) }
    }

    /**
     * Shows [message] with an [undoLabel] action that runs [onUndo]. With [replaceCurrent], a
     * snackbar already showing is dismissed instead of queued behind, for quick repeated taps.
     */
    fun offerUndo(message: String, undoLabel: String, replaceCurrent: Boolean = false, onUndo: () -> Unit) {
        scope.launch {
            if (replaceCurrent) hostState.currentSnackbarData?.dismiss()
            val result = hostState.showSnackbar(message, undoLabel, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) onUndo()
        }
    }
}

/** Snackbars on a host owned by the caller, shown for as long as the caller stays composed. */
@Composable
fun rememberSnackbars(): Snackbars {
    val scope = rememberCoroutineScope()
    return remember(scope) { Snackbars(SnackbarHostState(), scope) }
}

/** The app-wide snackbars, shown at the bottom of the main screen. */
val LocalSnackbars = staticCompositionLocalOf<Snackbars> { error("No Snackbars provided") }
