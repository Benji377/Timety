package io.github.benji377.timety.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.benji377.timety.data.model.focus.DailyFocusTarget
import io.github.benji377.timety.data.model.form.FormSkeleton
import io.github.benji377.timety.data.model.form.HabitInput
import io.github.benji377.timety.data.model.form.TaskInput
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.habit.HabitUtils
import io.github.benji377.timety.util.reminder.MoodSchedule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Duration
import java.time.LocalTime

/**
 * App settings. A settings file that can't be parsed is replaced with defaults rather than
 * crashing every launch; only preferences are lost, the Room database is untouched.
 */
val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

/**
 * One setting: its [flow] of changes, its current [value] at hand for a first frame, and [get],
 * which also sees a change saved a moment ago.
 */
class Setting<T>(
    private val dataStore: DataStore<Preferences>,
    private val snapshot: StateFlow<Preferences?>,
    private val read: (Preferences) -> T,
) {
    val flow: Flow<T> = dataStore.data.map(read).distinctUntilChanged()

    /** The stored value, or the default until the settings have loaded. */
    val value: T get() = read(snapshot.value ?: emptyPreferences())

    suspend fun get(): T = read(dataStore.data.first())
}

/** Display theme options, persisted using their [storageValue] string. */
enum class ThemeMode(val storageValue: String) {
    LIGHT("Light"),
    DARK("Dark"),
    SYSTEM("System Default");

    companion object {
        fun fromStorage(value: String?): ThemeMode =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

/** A collapsible accordion section with persisted state; [defaultExpanded] applies until toggled. */
enum class AccordionKey(val storageKey: String, val defaultExpanded: Boolean) {
    HOME_PINNED("home_pinned", true),
    HOME_TASKS_DUE("home_tasks_due", true),
    HOME_HABITS_DUE("home_habits_due", false),
    HOME_TASKS_UPCOMING("home_tasks_upcoming", false),
    TASKS_PINNED("tasks_pinned", true),
    TASKS_OVERDUE("tasks_overdue", true),
    TASKS_DUE_TODAY("tasks_due_today", true),
    TASKS_UPCOMING("tasks_upcoming", true),
    TASKS_DONE("tasks_done", false),
    HABITS_DUE_TODAY("habits_due_today", true),
    HABITS_UPCOMING("habits_upcoming", false),
    HABITS_DONE("habits_done", false),
    HABITS_PAUSED("habits_paused", false),
    RECURRING_PAUSED("recurring_paused", false),
    RECURRING_ARCHIVED("recurring_archived", false),
    HABITS_ARCHIVED("habits_archived", false),
}

/** Repository for user preferences backed by DataStore, covering theme, formatting, and reminder-timing settings. */
class SettingsRepository(private val dataStore: DataStore<Preferences>, scope: CoroutineScope) {
    // Loaded once and kept, so every setting has its stored value at hand without waiting.
    private val snapshot: StateFlow<Preferences?> = dataStore.data.stateIn(scope, SharingStarted.Eagerly, null)

    /** Waits until the stored settings are loaded: until then, [Setting.value] is the default. */
    suspend fun awaitLoaded() {
        snapshot.filterNotNull().first()
    }

    private fun <T> setting(read: (Preferences) -> T) = Setting(dataStore, snapshot, read)

    companion object {
        const val DEFAULT_LOCATION_API_ENDPOINT = "https://photon.komoot.io/api/"
        const val DEFAULT_DATE_FORMAT = "System"
        const val DEFAULT_MAX_STOPWATCH_MINS = 120
        const val DEFAULT_MAX_NODE_MINS = 240
        const val DEFAULT_UPCOMING_TASKS_HORIZON = 7
        const val DEFAULT_DAILY_MOTIVATION_TIME = "08:00"
        const val DEFAULT_END_OF_DAY_CHECKUP_TIME = "20:00"
        const val DEFAULT_APP_LOCALE_CODE = "system"
        // Off until the user opts in, so nobody's schedule changes on update.
        const val DEFAULT_AUTO_SKIP_HOURS = 0

        // Every user setting is declared through userBoolean/userInt/userString, which also lists
        // it for backup and restore, so a new setting can't be left out of backups by accident.
        // Device state uses the plain key functions and stays out of backups.
        private val userBooleanKeys = mutableListOf<Preferences.Key<Boolean>>()
        private val userIntKeys = mutableListOf<Preferences.Key<Int>>()
        private val userStringKeys = mutableListOf<Preferences.Key<String>>()
        private fun userBoolean(name: String) = booleanPreferencesKey(name).also { userBooleanKeys += it }
        private fun userInt(name: String) = intPreferencesKey(name).also { userIntKeys += it }
        private fun userString(name: String) = stringPreferencesKey(name).also { userStringKeys += it }

        val THEME_PREF = userString("theme")
        val USE_24_HOUR_FORMAT = userBoolean("use24HourFormat")
        val DATE_FORMAT = userString("dateFormat")
        val AUTO_COMPLETE_FOCUS = userBoolean("autoCompleteFocus")
        val ASK_FOCUS_ON_TASK_COMPLETE = userBoolean("askFocusOnTaskComplete")
        val ASK_HABIT_CHECK_IN_NOTE = userBoolean("askHabitCheckInNote")
        val SHOW_HOME_GREETING = userBoolean("showHomeGreeting")
        val DAILY_GOAL_MINS = userInt("dailyGoalMins")
        val DAILY_GOAL_WEEKDAYS = userString("dailyGoalWeekdays")
        val MAX_STOPWATCH_MINS = userInt("maxStopwatchMins")
        val MAX_NODE_MINS = userInt("maxNodeMins")
        val UPCOMING_TASKS_HORIZON = userInt("upcomingTasksHorizon")
        val RECURRING_AUTO_SKIP_HOURS = userInt("recurringAutoSkipHours")
        val DAILY_MOTIVATION_TIME = userString("dailyMotivationTime")
        val END_OF_DAY_CHECKUP_TIME = userString("endOfDayCheckupTime")
        val LOCATION_API_ENDPOINT = userString("locationApiEndpoint")
        val APP_LOCALE_CODE = userString("appLocaleCode")
        val KEEP_SCREEN_ON_DURING_FOCUS = userBoolean("keepScreenOnDuringFocus")
        val AUTO_DND_ENABLED = userBoolean("autoDndEnabled")
        val AUTO_DND_LIFT_DURING_BREAKS = userBoolean("autoDndLiftDuringBreaks")
        val MOOD_CHECK_INS = userBoolean("moodCheckIns")
        val MOOD_FREQUENCY = userString("moodFrequency")
        val MOOD_TIMES = userString("moodTimes")
        val MOOD_WEEKDAYS = userString("moodWeekdays")
        val BLOCK_SCREEN_CAPTURE = userBoolean("blockScreenCapture")

        // The switched-on inputs of each editor; missing means an update from before Settings >
        // Forms, which keeps the inputs it had (see FormSkeleton.parse).
        val TASK_INPUTS_ON = userString("taskInputsOn")
        val HABIT_INPUTS_ON = userString("habitInputsOn")

        // Not backed up: whether the user chose "Don't ask again" on the exact-alarm prompt. A
        // device-level answer, like the permission itself. Replaces "exactAlarmPromptShown",
        // which stopped the prompt after the first launch whatever the answer was.
        val EXACT_ALARM_PROMPT_DECLINED = booleanPreferencesKey("exactAlarmPromptDeclined")

        // Not a user-facing setting: the interruption filter FocusDndController owned before it
        // applied Auto-DND, kept here (rather than in-memory) so a killed process can still
        // restore it on next start. Absent means Auto-DND currently owns nothing to restore.
        val STORED_INTERRUPTION_FILTER = intPreferencesKey("storedInterruptionFilter")

        // Not a user-facing setting: whether the per-weekday habit alarms of older versions were
        // cancelled on this device. Not backed up, and a restore keeps it.
        val LEGACY_HABIT_ALARMS_CLEARED = booleanPreferencesKey("legacyHabitAlarmsCleared")
    }

    val themePref: Setting<ThemeMode> =
        setting { ThemeMode.fromStorage(it[THEME_PREF]) }
    val use24HourFormat: Setting<Boolean> = setting { it[USE_24_HOUR_FORMAT] ?: true }
    val dateFormat: Setting<String> = setting { it[DATE_FORMAT] ?: DEFAULT_DATE_FORMAT }
    val autoCompleteFocus: Setting<Boolean> =
        setting { it[AUTO_COMPLETE_FOCUS] ?: false }
    val askFocusOnTaskComplete: Setting<Boolean> =
        setting { it[ASK_FOCUS_ON_TASK_COMPLETE] ?: true }
    val askHabitCheckInNote: Setting<Boolean> =
        setting { it[ASK_HABIT_CHECK_IN_NOTE] ?: false }
    val moodCheckIns: Setting<Boolean> = setting { it[MOOD_CHECK_INS] ?: true }
    val moodFrequency: Setting<MoodFrequency> =
        setting { MoodFrequency.fromStorage(it[MOOD_FREQUENCY]) }

    /** The mood settings and the evening checkup's time together, as one consistent read. */
    val moodSchedule: Setting<MoodSchedule> = setting { prefs ->
        MoodSchedule(
            enabled = prefs[MOOD_CHECK_INS] ?: true,
            frequency = MoodFrequency.fromStorage(prefs[MOOD_FREQUENCY]),
            times = moodTimes(prefs).map { LocalTime.MIN.plusMinutes(it.toLong()) },
            weekdays = weekdays(prefs[MOOD_WEEKDAYS]),
            checkup = localTime(prefs[END_OF_DAY_CHECKUP_TIME] ?: DEFAULT_END_OF_DAY_CHECKUP_TIME),
        )
    }
    val showHomeGreeting: Setting<Boolean> =
        setting { it[SHOW_HOME_GREETING] ?: true }

    // Missing or empty weekdays mean every day.
    val dailyFocusTarget: Setting<DailyFocusTarget> = setting { prefs ->
        DailyFocusTarget(
            minutes = prefs[DAILY_GOAL_MINS] ?: DailyFocusTarget.DEFAULT_MINUTES,
            weekdays = weekdays(prefs[DAILY_GOAL_WEEKDAYS]),
        )
    }
    val maxStopwatchMins: Setting<Int> = setting { it[MAX_STOPWATCH_MINS] ?: DEFAULT_MAX_STOPWATCH_MINS }
    val maxNodeMins: Setting<Int> = setting { it[MAX_NODE_MINS] ?: DEFAULT_MAX_NODE_MINS }
    val upcomingTasksHorizon: Setting<Int> = setting { it[UPCOMING_TASKS_HORIZON] ?: DEFAULT_UPCOMING_TASKS_HORIZON }

    /**
     * How close the next round of a recurring task may be for a late completion to count for it
     * too, in hours; 0 turns that off. Whole days are stored as multiples of 24.
     */
    val recurringAutoSkipHours: Setting<Int> =
        setting { it[RECURRING_AUTO_SKIP_HOURS] ?: DEFAULT_AUTO_SKIP_HOURS }

    /** [recurringAutoSkipHours]'s current value, for completion code outside the UI. */
    suspend fun recurringAutoSkipWindow(): Duration =
        Duration.ofHours(recurringAutoSkipHours.get().toLong())
    val dailyMotivationTime: Setting<String> =
        setting { it[DAILY_MOTIVATION_TIME] ?: DEFAULT_DAILY_MOTIVATION_TIME }
    val endOfDayCheckupTime: Setting<String> =
        setting { it[END_OF_DAY_CHECKUP_TIME] ?: DEFAULT_END_OF_DAY_CHECKUP_TIME }
    val locationApiEndpoint: Setting<String> =
        setting { it[LOCATION_API_ENDPOINT] ?: DEFAULT_LOCATION_API_ENDPOINT }

    // Per-app locale: "system" (follow OS) or a language code from the language picker, like "de" or "zh-CN".
    val appLocaleCode: Setting<String> = setting { it[APP_LOCALE_CODE] ?: DEFAULT_APP_LOCALE_CODE }
    val blockScreenCapture: Setting<Boolean> =
        setting { it[BLOCK_SCREEN_CAPTURE] ?: false }

    val keepScreenOnDuringFocus: Setting<Boolean> =
        setting { it[KEEP_SCREEN_ON_DURING_FOCUS] ?: false }
    val autoDndEnabled: Setting<Boolean> = setting { it[AUTO_DND_ENABLED] ?: false }
    val autoDndLiftDuringBreaks: Setting<Boolean> =
        setting { it[AUTO_DND_LIFT_DURING_BREAKS] ?: false }
    val exactAlarmPromptDeclined: Setting<Boolean> =
        setting { it[EXACT_ALARM_PROMPT_DECLINED] ?: false }

    /** Null means Auto-DND currently owns no filter to restore. */
    val storedInterruptionFilter: Setting<Int?> =
        setting { it[STORED_INTERRUPTION_FILTER] }

    val taskSkeleton: Setting<FormSkeleton<TaskInput>> =
        setting { FormSkeleton.parse(it[TASK_INPUTS_ON]) }
    val habitSkeleton: Setting<FormSkeleton<HabitInput>> =
        setting { FormSkeleton.parse(it[HABIT_INPUTS_ON]) }

    fun accordionExpanded(key: AccordionKey): Setting<Boolean> =
        setting { it[booleanPreferencesKey(key.storageKey)] ?: key.defaultExpanded }

    suspend fun saveAccordionExpanded(key: AccordionKey, expanded: Boolean) {
        dataStore.edit { it[booleanPreferencesKey(key.storageKey)] = expanded }
    }

    /** Switches one task input on or off as a single read-modify-write, so quick taps can't race. */
    suspend fun setTaskInputOn(input: TaskInput, on: Boolean) {
        dataStore.edit { prefs ->
            val current = FormSkeleton.parse<TaskInput>(prefs[TASK_INPUTS_ON]).on
            prefs[TASK_INPUTS_ON] = FormSkeleton.serialize(if (on) current + input else current - input)
        }
    }

    /** Switches one habit input on or off as a single read-modify-write, so quick taps can't race. */
    suspend fun setHabitInputOn(input: HabitInput, on: Boolean) {
        dataStore.edit { prefs ->
            val current = FormSkeleton.parse<HabitInput>(prefs[HABIT_INPUTS_ON]).on
            prefs[HABIT_INPUTS_ON] = FormSkeleton.serialize(if (on) current + input else current - input)
        }
    }

    /**
     * Starts a new install with the short forms. Only called when the database is first created,
     * so updates keep the inputs they had.
     */
    suspend fun applyNewInstallFormPreset() {
        dataStore.edit { prefs ->
            prefs[TASK_INPUTS_ON] = FormSkeleton.serialize(FormSkeleton.newInstallPreset<TaskInput>())
            prefs[HABIT_INPUTS_ON] = FormSkeleton.serialize(FormSkeleton.newInstallPreset<HabitInput>())
        }
    }

    suspend fun saveThemePref(theme: ThemeMode) {
        dataStore.edit { it[THEME_PREF] = theme.storageValue }
    }

    suspend fun saveUse24HourFormat(use24Hour: Boolean) {
        dataStore.edit { it[USE_24_HOUR_FORMAT] = use24Hour }
    }

    suspend fun saveDateFormat(format: String) {
        dataStore.edit { it[DATE_FORMAT] = format }
    }

    suspend fun saveAutoCompleteFocus(autoComplete: Boolean) {
        dataStore.edit { it[AUTO_COMPLETE_FOCUS] = autoComplete }
    }

    suspend fun saveAskFocusOnTaskComplete(ask: Boolean) {
        dataStore.edit { it[ASK_FOCUS_ON_TASK_COMPLETE] = ask }
    }

    suspend fun saveAskHabitCheckInNote(ask: Boolean) {
        dataStore.edit { it[ASK_HABIT_CHECK_IN_NOTE] = ask }
    }

    suspend fun saveShowHomeGreeting(show: Boolean) {
        dataStore.edit { it[SHOW_HOME_GREETING] = show }
    }

    suspend fun saveMoodFrequency(frequency: MoodFrequency) {
        dataStore.edit { it[MOOD_FREQUENCY] = frequency.storageValue }
    }

    /** Adds a set time, as [minutes] from midnight. Ignored beyond [MoodSchedule.MAX_TIMES]. */
    suspend fun addMoodTime(minutes: Int) {
        dataStore.edit { prefs ->
            val times = (moodTimes(prefs) + minutes).distinct()
            if (times.size <= MoodSchedule.MAX_TIMES) {
                HabitUtils.serializeReminderTimes(times)?.let { prefs[MOOD_TIMES] = it }
            }
        }
    }

    /** Removes a set time. Removing the last one is ignored: asking once a day has its own option. */
    suspend fun removeMoodTime(minutes: Int) {
        dataStore.edit { prefs ->
            HabitUtils.serializeReminderTimes(moodTimes(prefs) - minutes)?.let { prefs[MOOD_TIMES] = it }
        }
    }

    /** Flips [day] in the mood weekdays. Deselecting the last day is ignored: the switch is the only "off". */
    suspend fun toggleMoodWeekday(day: Int) = toggleWeekday(MOOD_WEEKDAYS, day)

    suspend fun saveMoodCheckIns(enabled: Boolean) {
        dataStore.edit { it[MOOD_CHECK_INS] = enabled }
    }

    suspend fun saveDailyGoalMins(mins: Int) {
        dataStore.edit { it[DAILY_GOAL_MINS] = mins }
    }

    /** Flips [day] in the target weekdays. Deselecting the last day is ignored: zero minutes is the only "off". */
    suspend fun toggleDailyGoalWeekday(day: Int) = toggleWeekday(DAILY_GOAL_WEEKDAYS, day)

    /** One read-modify-write, so quick successive taps can't overwrite each other. */
    private suspend fun toggleWeekday(key: Preferences.Key<String>, day: Int) {
        dataStore.edit { prefs ->
            val days = weekdays(prefs[key])
            val toggled = if (day in days) days - day else days + day
            if (toggled.isNotEmpty()) prefs[key] = HabitUtils.serializeWeekdays(toggled)
        }
    }

    /** Saves the target weekdays; an empty set is rejected since it would silently mean "off". */
    suspend fun saveDailyGoalWeekdays(days: Set<Int>) {
        require(days.isNotEmpty()) { "A daily focus target needs at least one weekday" }
        dataStore.edit { it[DAILY_GOAL_WEEKDAYS] = HabitUtils.serializeWeekdays(days) }
    }

    suspend fun saveMaxStopwatchMins(mins: Int) {
        dataStore.edit { it[MAX_STOPWATCH_MINS] = mins }
    }

    suspend fun saveMaxNodeMins(mins: Int) {
        dataStore.edit { it[MAX_NODE_MINS] = mins }
    }

    suspend fun saveUpcomingTasksHorizon(days: Int) {
        dataStore.edit { it[UPCOMING_TASKS_HORIZON] = days }
    }

    suspend fun saveRecurringAutoSkipHours(hours: Int) {
        dataStore.edit { it[RECURRING_AUTO_SKIP_HOURS] = hours }
    }

    suspend fun saveDailyMotivationTime(time: String) {
        dataStore.edit { it[DAILY_MOTIVATION_TIME] = time }
    }

    suspend fun saveEndOfDayCheckupTime(time: String) {
        dataStore.edit { it[END_OF_DAY_CHECKUP_TIME] = time }
    }

    suspend fun saveLocationApiEndpoint(endpoint: String) {
        dataStore.edit { it[LOCATION_API_ENDPOINT] = endpoint }
    }

    suspend fun saveAppLocaleCode(code: String) {
        dataStore.edit { it[APP_LOCALE_CODE] = code }
    }

    suspend fun saveBlockScreenCapture(block: Boolean) {
        dataStore.edit { it[BLOCK_SCREEN_CAPTURE] = block }
    }

    suspend fun saveKeepScreenOnDuringFocus(keepOn: Boolean) {
        dataStore.edit { it[KEEP_SCREEN_ON_DURING_FOCUS] = keepOn }
    }

    suspend fun saveAutoDndEnabled(enabled: Boolean) {
        dataStore.edit { it[AUTO_DND_ENABLED] = enabled }
    }

    suspend fun saveAutoDndLiftDuringBreaks(lift: Boolean) {
        dataStore.edit { it[AUTO_DND_LIFT_DURING_BREAKS] = lift }
    }

    suspend fun saveExactAlarmPromptDeclined(declined: Boolean) {
        dataStore.edit { it[EXACT_ALARM_PROMPT_DECLINED] = declined }
    }

    suspend fun saveStoredInterruptionFilter(filter: Int) {
        dataStore.edit { it[STORED_INTERRUPTION_FILTER] = filter }
    }

    suspend fun clearStoredInterruptionFilter() {
        dataStore.edit { it.remove(STORED_INTERRUPTION_FILTER) }
    }

    suspend fun isLegacyHabitAlarmsCleared(): Boolean =
        dataStore.data.first()[LEGACY_HABIT_ALARMS_CLEARED] ?: false

    suspend fun saveLegacyHabitAlarmsCleared() {
        dataStore.edit { it[LEGACY_HABIT_ALARMS_CLEARED] = true }
    }

    /** The user settings. Device state (like the stored interruption filter) is not among them. */
    suspend fun exportAll(): Map<String, Any> {
        val restorable = restorableKeys()
        return dataStore.data.first().asMap()
            .filterKeys { it in restorable }
            .mapKeys { it.key.name }
    }

    /**
     * Replaces every user setting with [map]'s values. Unknown keys and values of the wrong type are
     * dropped, so a hand-edited backup can't store a value the app later fails to read. Device state
     * is kept: it belongs to this phone, and the filter to a focus session that may still be running.
     */
    suspend fun restoreAll(map: Map<String, Any?>) {
        dataStore.edit { prefs ->
            restorableKeys().forEach { prefs.remove(it) }
            restorableBooleanKeys().forEach { key -> (map[key.name] as? Boolean)?.let { prefs[key] = it } }
            userIntKeys.forEach { key -> (map[key.name] as? Int)?.let { prefs[key] = it } }
            userStringKeys.forEach { key -> (map[key.name] as? String)?.let { prefs[key] = it } }
        }
    }

    private fun restorableBooleanKeys(): List<Preferences.Key<Boolean>> =
        userBooleanKeys + AccordionKey.entries.map { booleanPreferencesKey(it.storageKey) }

    private fun restorableKeys(): Set<Preferences.Key<*>> =
        (restorableBooleanKeys() + userIntKeys + userStringKeys).toSet()

    /** A stored "HH:mm", read like the evening alarm reads it, so an unreadable one can't differ. */
    private fun localTime(stored: String): LocalTime {
        val (hour, minute) = AppDateFormatUtils.parseHHmm(stored, defaultHour = 0, defaultMinute = 0)
        return LocalTime.of(hour, minute)
    }

    /** Stored weekdays; every day when nothing usable is stored. */
    private fun weekdays(stored: String?): Set<Int> = HabitUtils.parseWeekdays(stored)
        .filter { it in DailyFocusTarget.ALL_WEEKDAYS }
        .toSet()
        .ifEmpty { DailyFocusTarget.ALL_WEEKDAYS }

    private fun moodTimes(prefs: Preferences): List<Int> =
        HabitUtils.parseReminderTimes(prefs[MOOD_TIMES], MoodSchedule.MAX_TIMES)
            .ifEmpty { MoodSchedule.DEFAULT_TIMES }
}
