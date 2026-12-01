package io.github.benji377.timety.testutil

import android.content.Context
import io.github.benji377.timety.data.repository.dataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Loads the app's settings store before a test touches it from the main looper.
 *
 * The store outlives each test, and its first read holds a lock on the caller's coroutine. If that
 * read runs on the main looper and the test ends first, Robolectric drops it, the lock is never
 * released, and every later read in the run hangs. `runBlocking` can't be dropped that way.
 */
fun loadSettingsStore(context: Context) {
    runBlocking { context.dataStore.data.first() }
}
