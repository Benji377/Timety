package io.github.benji377.timety.testutil

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import io.github.benji377.timety.ui.viewmodel.MoodViewModel
import io.github.benji377.timety.ui.viewmodel.FocusLinkRepositories
import io.github.benji377.timety.ui.viewmodel.FocusViewModel
import io.github.benji377.timety.ui.viewmodel.GoalViewModel
import io.github.benji377.timety.ui.viewmodel.HabitViewModel
import io.github.benji377.timety.ui.viewmodel.QuickHabitViewModel
import io.github.benji377.timety.ui.viewmodel.RecurringTaskViewModel
import io.github.benji377.timety.ui.viewmodel.SettingsViewModel
import io.github.benji377.timety.ui.viewmodel.TagViewModel
import io.github.benji377.timety.ui.viewmodel.TaskViewModel
import io.github.benji377.timety.ui.viewmodel.UserViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.job

/**
 * Builds the app's view models against a [TestAppContainer] instead of
 * [TimetyApplication.container][io.github.benji377.timety.TimetyApplication.container].
 *
 * Deliberately mirrors `AppViewModelProvider.Factory` rather than reusing it: that factory reads
 * the application's real container, and swapping that field races the coroutines
 * `TimetyApplication.onCreate` launches. Constructing view models directly avoids the race
 * entirely. Keep the `when` below in sync with the production factory.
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
                val viewModel = when {
                    modelClass.isAssignableFrom(TaskViewModel::class.java) ->
                        TaskViewModel(
                            application,
                            container.taskRepository,
                            container.tagRepository,
                        )

                    modelClass.isAssignableFrom(RecurringTaskViewModel::class.java) ->
                        RecurringTaskViewModel(
                            application,
                            container.recurringTaskRepository,
                            container.tagRepository,
                            container.settingsRepository,
                        )

                    modelClass.isAssignableFrom(HabitViewModel::class.java) ->
                        HabitViewModel(
                            application,
                            container.habitRepository,
                            container.tagRepository,
                        )

                    modelClass.isAssignableFrom(QuickHabitViewModel::class.java) ->
                        QuickHabitViewModel(application, container.quickHabitRepository)

                    modelClass.isAssignableFrom(GoalViewModel::class.java) ->
                        GoalViewModel(container.goalRepository, container.tagRepository)

                    modelClass.isAssignableFrom(FocusViewModel::class.java) ->
                        FocusViewModel(
                            application,
                            container.focusRepository,
                            container.settingsRepository,
                            FocusLinkRepositories(
                                container.habitRepository,
                                container.taskRepository,
                                container.recurringTaskRepository,
                                container.tagRepository,
                            ),
                        )

                    modelClass.isAssignableFrom(UserViewModel::class.java) ->
                        UserViewModel(container.userRepository)

                    modelClass.isAssignableFrom(MoodViewModel::class.java) ->
                        MoodViewModel(
                            application,
                            container.moodCheckInRepository,
                            container.settingsRepository,
                        )

                    modelClass.isAssignableFrom(TagViewModel::class.java) ->
                        TagViewModel(container.tagRepository)

                    modelClass.isAssignableFrom(SettingsViewModel::class.java) ->
                        SettingsViewModel(
                            application,
                            container.settingsRepository,
                            container.backupService,
                        )

                    else -> throw IllegalArgumentException("Unknown ViewModel: ${modelClass.name}")
                }
                scopes += viewModel.viewModelScope.coroutineContext.job
                return modelClass.cast(viewModel)!!
            }
        },
    )

    /**
     * Cancels every `viewModelScope` built through this holder and waits until their coroutines
     * have finished. Cancelling alone isn't enough: a Room query already running on a background
     * thread carries on, and if the database closes under it the failure lands in a later test.
     */
    fun clear() {
        store.clear()
        check(awaitTrue(CLEAR_TIMEOUT_MS) { scopes.all { it.isCompleted } }) {
            "View model coroutines still running ${CLEAR_TIMEOUT_MS}ms after clear()"
        }
    }

    private companion object {
        const val CLEAR_TIMEOUT_MS = 5_000L
    }
}

/** Resolves (and caches) a view model from this holder. */
inline fun <reified VM : ViewModel> TestViewModels.get(): VM = provider[VM::class.java]
