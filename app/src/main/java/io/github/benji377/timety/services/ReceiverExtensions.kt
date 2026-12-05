package io.github.benji377.timety.services

import android.content.BroadcastReceiver
import android.content.Context
import android.util.Log
import io.github.benji377.timety.di.appContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Runs [block] in the app's background scope while goAsync keeps the broadcast alive, finishing
 * the pending result when the block completes or throws. A failure is logged rather than
 * rethrown: uncaught, it would crash the process from a background broadcast.
 */
internal fun BroadcastReceiver.launchAsync(context: Context, block: suspend () -> Unit) {
    val pendingResult = goAsync()
    context.appContainer.applicationScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(javaClass.simpleName, "Broadcast work failed", e)
        } finally {
            pendingResult.finish()
        }
    }
}
