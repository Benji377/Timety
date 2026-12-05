package io.github.benji377.timety.testutil

import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestDispatcher
import org.robolectric.Shadows.shadowOf

/**
 * The test dispatcher that runs the app's coroutines in the current test: Main, Room, the
 * settings store, the repositories and the view models. Set by [TestApplicationRule].
 */
internal object CurrentTestDispatcher {
    var dispatcher: TestDispatcher? = null

    /**
     * How [idle] runs the app once a screen is up: Compose's own wait, which also runs the
     * dispatcher. Running the scheduler dry there would never end, as a screen's clock loops.
     * Set it only once there is a screen: before, Compose waits seconds for one to appear.
     */
    var idler: (() -> Unit)? = null

    fun get(): TestDispatcher = checkNotNull(dispatcher) { "No test dispatcher; use TestApplicationRule" }
}

/**
 * Runs every coroutine of the app that is due, and every message on the main looper, including
 * the ones they start, until neither has any left.
 */
fun idle() {
    CurrentTestDispatcher.idler?.let { return it() }
    val scheduler = CurrentTestDispatcher.get().scheduler
    val looper = shadowOf(Looper.getMainLooper())
    do {
        scheduler.advanceUntilIdle()
        val looperBusy = !looper.isIdle
        looper.idle()
    } while (looperBusy)
}

/**
 * Runs [block] on the test dispatcher and returns its result, once everything started before it
 * has run. Use it in place of `runBlocking`, which would wait forever for the test dispatcher.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun <T> drive(block: suspend CoroutineScope.() -> T): T {
    idle()
    val result = CoroutineScope(CurrentTestDispatcher.get()).async(block = block)
    idle()
    check(result.isCompleted) { "The block waits for something outside the test dispatcher" }
    return result.getCompleted()
}

/** The flow's current value, for assertions that read repository state. */
fun <T> Flow<T>.value(): T = drive { first() }
