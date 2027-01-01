package io.github.benji377.timety.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.benji377.timety.data.model.form.HabitInput
import io.github.benji377.timety.data.model.form.TaskInput
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.data.repository.AccordionKey
import io.github.benji377.timety.data.repository.Setting
import io.github.benji377.timety.data.repository.SettingsRepository
import io.github.benji377.timety.data.repository.ThemeMode
import io.github.benji377.timety.services.BackupService
import io.github.benji377.timety.services.Reminders
import io.github.benji377.timety.services.backup.TaskImportPlan
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalTime
import java.time.ZonedDateTime

/** Result of the last backup restore, held until the settings UI has shown it. */
sealed interface RestoreOutcome {
    data object Success : RestoreOutcome

    /** [message] is the error's own English text: it varies too much to translate. */
    data class Failure(val message: String) : RestoreOutcome
}

/** Where adding tasks from a file stands, held until the settings UI has shown it. */
sealed interface TaskImportState {
    /** The file was read; nothing is added until the user confirms. */
    data class Preview(val plan: TaskImportPlan) : TaskImportState

    data class Added(val count: Int) : TaskImportState

    /** [message] is the error's own English text, as for [RestoreOutcome.Failure]. */
    data class Failure(val message: String) : TaskImportState
}

private const val MAX_FAILURE_MESSAGE_LENGTH = 300

private fun Throwable.failureMessage() = (message ?: javaClass.simpleName).take(MAX_FAILURE_MESSAGE_LENGTH)

/** Exposes user-configurable app settings as state and persists changes through [SettingsRepository]. */
class SettingsViewModel(
    private val repository: SettingsRepository,
    private val backupService: BackupService,
    private val reminders: Reminders,
    private val io: CoroutineDispatcher,
    private val clock: Clock,
) : ViewModel() {
    val themePref = repository.themePref.asState()
    val use24HourFormat = repository.use24HourFormat.asState()
    val dateFormat = repository.dateFormat.asState()
    val autoCompleteFocus = repository.autoCompleteFocus.asState()
    val askFocusOnTaskComplete = repository.askFocusOnTaskComplete.asState()
    val askHabitCheckInNote = repository.askHabitCheckInNote.asState()
    val showHomeGreeting = repository.showHomeGreeting.asState()
    val moodCheckIns = repository.moodCheckIns.asState()
    val moodSchedule = repository.moodSchedule.asState()
    val dailyFocusTarget = repository.dailyFocusTarget.asState()
    val maxStopwatchMins = repository.maxStopwatchMins.asState()
    val maxNodeMins = repository.maxNodeMins.asState()
    val upcomingTasksHorizon = repository.upcomingTasksHorizon.asState()
    val recurringAutoSkipHours = repository.recurringAutoSkipHours.asState()
    val dailyMotivationTime = repository.dailyMotivationTime.asState()
    val endOfDayCheckupTime = repository.endOfDayCheckupTime.asState()
    val locationApiEndpoint = repository.locationApiEndpoint.asState()
    val appLocaleCode = repository.appLocaleCode.asState()
    val blockScreenCapture = repository.blockScreenCapture.asState()
    val keepScreenOnDuringFocus = repository.keepScreenOnDuringFocus.asState()
    val autoDndEnabled = repository.autoDndEnabled.asState()
    val autoDndLiftDuringBreaks = repository.autoDndLiftDuringBreaks.asState()

    val taskSkeleton = repository.taskSkeleton.asState()
    val habitSkeleton = repository.habitSkeleton.asState()

    private val _restoreOutcome = MutableStateFlow<RestoreOutcome?>(null)
    val restoreOutcome: StateFlow<RestoreOutcome?> = _restoreOutcome.asStateFlow()

    /**
     * Restores a backup in the view model's scope, so leaving the settings page mid-restore can't
     * cancel it halfway. The outcome waits in [restoreOutcome] until [consumeRestoreOutcome].
     */
    fun restoreBackup(uri: Uri) = viewModelScope.launch {
        _restoreOutcome.value = backupService.importFromUri(uri).fold(
            onSuccess = { RestoreOutcome.Success },
            // Capped: some messages quote the offending data at length.
            onFailure = { RestoreOutcome.Failure(it.failureMessage()) },
        )
    }

    fun consumeRestoreOutcome() {
        _restoreOutcome.value = null
    }

    private val _taskImport = MutableStateFlow<TaskImportState?>(null)
    val taskImport: StateFlow<TaskImportState?> = _taskImport.asStateFlow()

    /** Reads the file at [uri] into a [TaskImportState.Preview], changing nothing yet. */
    fun previewTaskImport(uri: Uri) = viewModelScope.launch {
        _taskImport.value = backupService.readTaskImport(uri).fold(
            onSuccess = { TaskImportState.Preview(it) },
            onFailure = { TaskImportState.Failure(it.failureMessage()) },
        )
    }

    /** Adds the previewed tasks, in the view model's scope so leaving the page can't cancel it. */
    fun confirmTaskImport() {
        val preview = _taskImport.value as? TaskImportState.Preview ?: return
        _taskImport.value = null
        viewModelScope.launch {
            _taskImport.value = backupService.applyTaskImport(preview.plan).fold(
                onSuccess = { TaskImportState.Added(it) },
                onFailure = { TaskImportState.Failure(it.failureMessage()) },
            )
        }
    }

    fun consumeTaskImport() {
        _taskImport.value = null
    }

    fun setTaskInputOn(input: TaskInput, on: Boolean) =
        viewModelScope.launch { repository.setTaskInputOn(input, on) }

    fun setHabitInputOn(input: HabitInput, on: Boolean) =
        viewModelScope.launch { repository.setHabitInputOn(input, on) }

    fun setThemePref(theme: ThemeMode) =
        viewModelScope.launch { repository.saveThemePref(theme) }

    fun setUse24HourFormat(use24Hour: Boolean) = viewModelScope.launch {
        repository.saveUse24HourFormat(use24Hour)
        resyncNotifications()
        // The task widget shows due times, and only redraws on a data change otherwise.
    }

    fun setDateFormat(format: String) = viewModelScope.launch { repository.saveDateFormat(format) }
    fun setAutoCompleteFocus(autoComplete: Boolean) =
        viewModelScope.launch { repository.saveAutoCompleteFocus(autoComplete) }

    fun setAskFocusOnTaskComplete(ask: Boolean) =
        viewModelScope.launch { repository.saveAskFocusOnTaskComplete(ask) }

    fun setAskHabitCheckInNote(ask: Boolean) =
        viewModelScope.launch { repository.saveAskHabitCheckInNote(ask) }

    fun setShowHomeGreeting(show: Boolean) =
        viewModelScope.launch { repository.saveShowHomeGreeting(show) }

    fun setMoodCheckIns(enabled: Boolean) = viewModelScope.launch {
        repository.saveMoodCheckIns(enabled)
        rescheduleMoodPrompt()
    }

    fun setMoodFrequency(frequency: MoodFrequency) = viewModelScope.launch {
        repository.saveMoodFrequency(frequency)
        rescheduleMoodPrompt()
    }

    fun addMoodTime(time: LocalTime) = viewModelScope.launch {
        repository.addMoodTime(time.toSecondOfDay() / SECONDS_PER_MINUTE)
        rescheduleMoodPrompt()
    }

    fun removeMoodTime(time: LocalTime) = viewModelScope.launch {
        repository.removeMoodTime(time.toSecondOfDay() / SECONDS_PER_MINUTE)
        rescheduleMoodPrompt()
    }

    fun toggleMoodWeekday(day: Int) = viewModelScope.launch {
        repository.toggleMoodWeekday(day)
        rescheduleMoodPrompt()
    }

    private suspend fun rescheduleMoodPrompt() =
        reminders.scheduleMoodPrompt(repository.moodSchedule.get(), ZonedDateTime.now(clock))

    fun setDailyGoalMins(mins: Int) = viewModelScope.launch { repository.saveDailyGoalMins(mins) }

    fun toggleDailyGoalWeekday(day: Int) =
        viewModelScope.launch { repository.toggleDailyGoalWeekday(day) }

    fun setMaxStopwatchMins(mins: Int) =
        viewModelScope.launch { repository.saveMaxStopwatchMins(mins) }

    fun setMaxNodeMins(mins: Int) = viewModelScope.launch { repository.saveMaxNodeMins(mins) }
    fun setRecurringAutoSkipHours(hours: Int) = viewModelScope.launch {
        repository.saveRecurringAutoSkipHours(hours)
    }

    fun setUpcomingTasksHorizon(days: Int) = viewModelScope.launch {
        repository.saveUpcomingTasksHorizon(days)
    }

    fun setDailyMotivationTime(time: String) = viewModelScope.launch {
        repository.saveDailyMotivationTime(time)
        reminders.scheduleDailyMotivation(time)
    }

    fun setEndOfDayCheckupTime(time: String) = viewModelScope.launch {
        repository.saveEndOfDayCheckupTime(time)
        reminders.scheduleEndOfDayCheckup(time)
        rescheduleMoodPrompt()
    }

    fun setLocationApiEndpoint(endpoint: String) =
        viewModelScope.launch { repository.saveLocationApiEndpoint(endpoint) }

    fun setAppLocaleCode(code: String) = viewModelScope.launch {
        repository.saveAppLocaleCode(code)
        resyncNotifications()
    }

    fun setBlockScreenCapture(block: Boolean) =
        viewModelScope.launch { repository.saveBlockScreenCapture(block) }

    fun setKeepScreenOnDuringFocus(keepOn: Boolean) =
        viewModelScope.launch { repository.saveKeepScreenOnDuringFocus(keepOn) }

    fun setAutoDndEnabled(enabled: Boolean) =
        viewModelScope.launch { repository.saveAutoDndEnabled(enabled) }

    fun setAutoDndLiftDuringBreaks(lift: Boolean) =
        viewModelScope.launch { repository.saveAutoDndLiftDuringBreaks(lift) }

    // Memoized per key: a plain function calling stateIn() on every call would spin up a new hot
    // flow each recomposition, so the same StateFlow instance is reused across calls for a key.
    private val accordionExpandedFlows = mutableMapOf<AccordionKey, StateFlow<Boolean>>()

    fun accordionExpanded(key: AccordionKey): StateFlow<Boolean> =
        accordionExpandedFlows.getOrPut(key) {
            repository.accordionExpanded(key).asState()
        }

    fun setAccordionExpanded(key: AccordionKey, expanded: Boolean) =
        viewModelScope.launch { repository.saveAccordionExpanded(key, expanded) }

    /** This setting as state, starting at its [Setting.value]. */
    // Starts at the stored value, so no screen shows a default for a frame while it loads.
    private fun <T> Setting<T>.asState(): StateFlow<T> =
        flow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), value)

    private suspend fun resyncNotifications() = reminders.resyncAll()

    /**
     * Whether the exact-alarm prompt may show at launch: until the user grants the permission
     * (checked by the caller) or picks "Don't ask again". "Not now" asks again next launch.
     */
    suspend fun isExactAlarmPromptAllowed(): Boolean = !repository.exactAlarmPromptDeclined.get()

    fun declineExactAlarmPrompt() =
        viewModelScope.launch { repository.saveExactAlarmPromptDeclined(true) }

    /** Checks that [url] is a reachable Photon-compatible geocoding endpoint before it is saved. */
    suspend fun validateLocationApiEndpoint(url: String): Boolean {
        if (url.isEmpty()) return false
        if (!url.startsWith("http://") && !url.startsWith("https://")) return false
        return io.let { ioDispatcher ->
            kotlinx.coroutines.withContext(ioDispatcher) {
                try {
                    val formattedUrl = if (url.endsWith("/")) url else "$url/"
                    val testUrl = java.net.URL("${formattedUrl}?q=test&limit=1")
                    val connection = testUrl.openConnection() as java.net.HttpURLConnection
                    connection.requestMethod = "GET"
                    connection.setRequestProperty(
                        "User-Agent",
                        "timety/1.0 (io.github.benji377.timety)"
                    )
                    connection.setRequestProperty("Accept", "application/json")
                    connection.connectTimeout = 3000
                    connection.readTimeout = 3000
                    connection.responseCode == 200
                } catch (e: Exception) {
                    false
                }
            }
        }
    }

    private companion object {
        const val SECONDS_PER_MINUTE = 60
    }
}
