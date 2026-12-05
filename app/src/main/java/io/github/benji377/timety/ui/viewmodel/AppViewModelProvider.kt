package io.github.benji377.timety.ui.viewmodel

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.benji377.timety.TimetyApplication
import io.github.benji377.timety.di.AppContainer

/**
 * Returns a [VM] scoped to the current activity rather than the current navigation destination,
 * so the same instance is shared across composables/screens.
 */
@Composable
inline fun <reified VM : ViewModel> activityScopedViewModel(): VM {
    val activity = checkNotNull(LocalActivity.current as? ComponentActivity) {
        "activityScopedViewModel requires a ComponentActivity host"
    }
    return viewModel(viewModelStoreOwner = activity, factory = AppViewModelProvider.Factory)
}

/** Factory that builds each app [ViewModel] with its repositories from [TimetyApplication.container]. */
object AppViewModelProvider {
    val Factory = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(
            modelClass: Class<T>,
            extras: CreationExtras
        ): T {
            val application = checkNotNull(extras[APPLICATION_KEY]) as TimetyApplication
            return buildViewModel(modelClass, application, application.container)
        }
    }
}

/** Builds the app [ViewModel] of [modelClass] from [container]'s repositories and services. */
fun <T : ViewModel> buildViewModel(modelClass: Class<T>, application: Application, container: AppContainer): T {
    val viewModel = when {
        modelClass.isAssignableFrom(TaskViewModel::class.java) -> TaskViewModel(
            container.taskRepository,
            container.tagRepository,
            container.reminders,
            container.widgets,
            container.clock,
        )
        modelClass.isAssignableFrom(RecurringTaskViewModel::class.java) -> RecurringTaskViewModel(
            container.recurringTaskRepository,
            container.tagRepository,
            container.settingsRepository,
            container.reminders,
            container.widgets,
            container.clock,
        )
        modelClass.isAssignableFrom(HabitViewModel::class.java) -> HabitViewModel(
            container.habitRepository,
            container.tagRepository,
            container.reminders,
            container.widgets,
            container.dispatchers.default,
            container.clock,
        )
        modelClass.isAssignableFrom(QuickHabitViewModel::class.java) ->
            QuickHabitViewModel(container.quickHabitRepository, container.reminders)
        modelClass.isAssignableFrom(GoalViewModel::class.java) ->
            GoalViewModel(container.goalRepository, container.tagRepository, container.clock)
        modelClass.isAssignableFrom(FocusViewModel::class.java) -> FocusViewModel(
            container.focusRepository,
            container.settingsRepository,
            FocusLinkRepositories(
                container.habitRepository,
                container.taskRepository,
                container.recurringTaskRepository,
                container.tagRepository,
            ),
            container.reminders,
            container.widgets,
            container.clock,
        )
        modelClass.isAssignableFrom(UserViewModel::class.java) -> UserViewModel(container.userRepository)
        modelClass.isAssignableFrom(MoodViewModel::class.java) ->
            MoodViewModel(application, container.moodCheckInRepository, container.settingsRepository, container.clock)
        modelClass.isAssignableFrom(TagViewModel::class.java) -> TagViewModel(container.tagRepository)
        modelClass.isAssignableFrom(SettingsViewModel::class.java) -> SettingsViewModel(
            container.settingsRepository,
            container.backupService,
            container.reminders,
            container.widgets,
            container.dispatchers.io,
            container.clock,
        )
        else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
    return modelClass.cast(viewModel)!!
}
