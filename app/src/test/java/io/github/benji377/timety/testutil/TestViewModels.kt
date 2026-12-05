package io.github.benji377.timety.testutil

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import io.github.benji377.timety.ui.viewmodel.buildViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.job

/**
 * Builds the app's view models against a [TestAppContainer], through the same [buildViewModel]
 * as the app.
 *
 * View models are resolved through a real [ViewModelStore] so [clear] cancels every
 * `viewModelScope` and waits for it to finish; otherwise a coroutine from one test outlives its
 * closed database and fails the next one.
 */
class TestViewModels(
    private val application: Application,
    private val container: TestAppContainer,
) {
    private val store = ViewModelStore()
    private val scopes = mutableListOf<Job>()

    val provider: ViewModelProvider = ViewModelProvider(
        store,
        object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val viewModel = buildViewModel(modelClass, application, container)
                scopes += viewModel.viewModelScope.coroutineContext.job
                return viewModel
            }
        },
    )

    /**
     * Cancels every `viewModelScope` built through this holder and checks their coroutines have
     * finished; otherwise one from this test outlives its closed database and fails the next one.
     * Cancelled coroutines only finish once dispatched, so it runs what is due before and after,
     * but never more: a screen's endless clock loop would never let it idle.
     */
    fun clear() {
        val scheduler = container.testDispatcher.scheduler
        scheduler.runCurrent()
        store.clear()
        scheduler.runCurrent()
        check(scopes.all { it.isCompleted }) { "View model coroutines still running after clear()" }
    }
}

/** Resolves (and caches) a view model from this holder. */
inline fun <reified VM : ViewModel> TestViewModels.get(): VM = provider[VM::class.java]
