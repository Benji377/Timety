package io.github.benji377.timety.di

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * The dispatchers the app's background work runs on. The only place that names [Dispatchers];
 * tests pass a test dispatcher instead, so they control when the work runs.
 */
class AppDispatchers(
    val io: CoroutineDispatcher = Dispatchers.IO,
    val default: CoroutineDispatcher = Dispatchers.Default,
)
