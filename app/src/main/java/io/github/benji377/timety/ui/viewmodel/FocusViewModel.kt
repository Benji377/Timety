package io.github.benji377.timety.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.benji377.timety.data.model.focus.DistractionEntity
import io.github.benji377.timety.data.model.focus.DistractionType
import io.github.benji377.timety.data.model.focus.FocusModeEntity
import io.github.benji377.timety.data.model.focus.FocusModeType
import io.github.benji377.timety.data.model.focus.FocusModeWithPhases
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.focus.FocusTargetSelection
import io.github.benji377.timety.data.model.focus.FocusTargetType
import io.github.benji377.timety.data.model.focus.PhaseType
import io.github.benji377.timety.data.model.focus.SessionPhaseEntity
import io.github.benji377.timety.data.model.tag.TaggedItemType
import io.github.benji377.timety.data.repository.FocusRepository
import io.github.benji377.timety.services.FocusLinkRepositories
import io.github.benji377.timety.services.FocusSession
import io.github.benji377.timety.services.FocusTimer
import io.github.benji377.timety.services.TimerPhase
import io.github.benji377.timety.services.sessionTagIds
import io.github.benji377.timety.services.withTarget
import io.github.benji377.timety.util.stats.FocusSessionDayStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** A logged distraction paired with the focus session it was recorded against. */
data class DistractionWithSession(
    val distraction: DistractionEntity,
    val session: FocusSessionEntity
)

/** Why a focus mode can't be deleted right now. */
enum class ModeDeleteBlocker { HAS_SESSIONS, SESSION_RUNNING }

/**
 * Focus mode selection, the logged sessions, and the screen's view of the [FocusSession] in
 * progress, which runs and logs on its own.
 */
class FocusViewModel(
    private val focusRepository: FocusRepository,
    private val focusSession: FocusSession,
    private val timer: FocusTimer,
    links: FocusLinkRepositories,
    private val clock: Clock,
) : ViewModel() {
    private val habitRepository = links.habits
    private val taskRepository = links.tasks
    private val recurringTaskRepository = links.recurringTasks
    private val tagRepository = links.tags

    // Modes and sessions.
    val allModes: StateFlow<List<FocusModeEntity>> = focusRepository.allModes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allSessions: StateFlow<List<FocusSessionEntity>> = focusRepository.allSessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // A single live query over the distractions table joined in memory with the sessions list.
    // Joining per session instead would open one Room flow PER session — hundreds of concurrent
    // live queries once real usage history accumulates.
    val allDistractions: StateFlow<List<DistractionWithSession>> = combine(
        focusRepository.allSessions,
        focusRepository.allDistractions
    ) { sessions, distractions ->
        val sessionById = sessions.associateBy { it.id }
        distractions.mapNotNull { d ->
            sessionById[d.sessionId]?.let { DistractionWithSession(d, it) }
        }
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())


    val allModesWithPhases: StateFlow<List<FocusModeWithPhases>> = focusRepository.allModesWithPhases
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // The mode is kept by id, so deleting another mode can't shift the selection; null or a
    // deleted id falls back to the first mode.
    private val _currentModeId = MutableStateFlow<String?>(null)
    val currentModeId = _currentModeId.asStateFlow()
    fun setCurrentModeId(id: String) {
        _currentModeId.value = id
    }

    /** The phase the session is on, or the first one while idle. */
    val currentPhaseIndex: StateFlow<Int> = focusSession.phaseIndex

    /** The mode of the session in progress; null while idle. */
    val activeSessionMode: StateFlow<FocusModeEntity?> = focusSession.activeMode

    val selectedTarget: StateFlow<FocusTargetSelection?> = focusSession.selectedTarget

    fun setSelectedTarget(target: FocusTargetSelection?) = focusSession.selectTarget(target)

    /** See [FocusSession.start]. */
    fun startSession(
        mode: FocusModeEntity,
        phases: List<SessionPhaseEntity>,
        flexibleMinutes: Int,
        stopwatchLimitSeconds: Int,
    ): Boolean = focusSession.start(mode, phases, flexibleMinutes, stopwatchLimitSeconds)

    fun logDistraction(type: DistractionType, note: String = "") = focusSession.logDistraction(type, note)

    init {
        // Seed the three built-in system modes on first run.
        viewModelScope.launch {
            focusRepository.allModes.collect { modes -> ensureSystemModes(modes) }
        }

        // Keeps the selected target pointing at something that exists: a deleted tag, task or habit
        // (also one a restore replaced) clears it, and a renamed tag shows its new name. Left alone
        // mid-session, which logs against the target it began with. Goals aren't checked: a session
        // only records its time against one and never completes it.
        viewModelScope.launch {
            val sessionActive = timer.phase.map { it != TimerPhase.IDLE }.distinctUntilChanged()
            combine(
                combine(
                    tagRepository.allTags,
                    taskRepository.allTasks,
                    habitRepository.allHabits,
                    recurringTaskRepository.allRecurringTasks,
                ) { tags, tasks, habits, recurring ->
                    tags to buildMap {
                        put(FocusTargetType.TASK, tasks.mapTo(HashSet()) { it.task.id })
                        // Archived ones can't be picked, so a selected one is cleared too.
                        put(FocusTargetType.HABIT, habits.filter { it.archivedAt == null }.mapTo(HashSet()) { it.id })
                        put(
                            FocusTargetType.RECURRING_TASK,
                            recurring.filterNot { it.task.isArchived(ZoneId.systemDefault()) }.mapTo(HashSet()) { it.task.id },
                        )
                    }
                },
                sessionActive,
            ) { (tags, idsByType), active -> Triple(tags, idsByType, active) }
                .collect { (tags, idsByType, active) ->
                    val current = focusSession.selectedTarget.value ?: return@collect
                    if (active) return@collect
                    focusSession.selectTarget(
                        when (current.type) {
                            FocusTargetType.TAG ->
                                tags.firstOrNull { it.id == current.id }?.let { FocusTargetSelection.tag(it) }
                            FocusTargetType.GOAL -> current
                            else -> current.takeIf { idsByType[current.type]?.contains(current.id) == true }
                        },
                    )
                }
        }
    }

    private suspend fun ensureSystemModes(modes: List<FocusModeEntity>) {
        val existing = modes.mapTo(HashSet()) { it.id }
        for ((mode, phases) in SYSTEM_MODES) {
            if (mode.id in existing) continue
            focusRepository.insertModeWithPhases(
                mode,
                phases.mapIndexed { index, (type, minutes) ->
                    SessionPhaseEntity(modeId = mode.id, type = type, durationMinutes = minutes, orderIndex = index)
                },
            )
        }
    }

    fun saveMode(mode: FocusModeEntity, phases: List<SessionPhaseEntity>) {
        viewModelScope.launch { focusRepository.insertModeWithPhases(mode, phases) }
    }

    fun deleteMode(mode: FocusModeEntity, onBlocked: (ModeDeleteBlocker) -> Unit = {}) {
        if (mode.isSystem) return
        // The running session is logged against its mode when it ends.
        if (mode.id == focusSession.activeMode.value?.id) {
            onBlocked(ModeDeleteBlocker.SESSION_RUNNING)
            return
        }
        viewModelScope.launch {
            // focus_sessions references modes with a RESTRICT foreign key, so deleting a mode
            // that has logged sessions would throw. Keep the mode and tell the user instead.
            if (focusRepository.modeHasSessions(mode.id)) {
                onBlocked(ModeDeleteBlocker.HAS_SESSIONS)
            } else {
                focusRepository.deleteMode(mode)
            }
        }
    }

    // Stats helpers.

    fun getMinutesFocusedOnDay(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Int {
        // Counts only the minutes that fell on [day], so a session crossing midnight is credited to
        // each day it touched instead of dumping its whole length onto the day it started.
        val dayStart = day.atStartOfDay(zone).toInstant()
        val dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant()
        return allSessions.value
            .filter { FocusSessionDayStats.overlaps(it, dayStart, dayEnd) }
            .sumOf { FocusSessionDayStats.minutesByDay(it, zone)[day] ?: 0 }
    }

    fun getMinutesFocusedToday(zone: ZoneId = ZoneId.systemDefault()): Int =
        getMinutesFocusedOnDay(LocalDate.now(clock), zone)

    /**
     * Logs a manually backfilled session for a time range that already elapsed. Never
     * auto-completes [target]: backfilling only records time that was already spent.
     */
    fun logPastSession(
        mode: FocusModeEntity,
        startTime: Instant,
        endTime: Instant,
        target: FocusTargetSelection?,
        note: String,
    ) {
        logBackfilledSession(mode, startTime, endTime, target, note)
    }

    /**
     * Logs a backfilled session attributed to the given task with a copy of its tags, used when the
     * user attaches the time they spent while checking the task off.
     */
    fun logSessionForTask(
        mode: FocusModeEntity,
        startTime: Instant,
        endTime: Instant,
        taskId: String,
        taskTitle: String,
        note: String,
    ) {
        logBackfilledSession(
            mode,
            startTime,
            endTime,
            FocusTargetSelection.of(FocusTargetType.TASK, taskId, taskTitle),
            note,
        )
    }

    private fun logBackfilledSession(
        mode: FocusModeEntity,
        startTime: Instant,
        endTime: Instant,
        target: FocusTargetSelection?,
        note: String,
    ) {
        val totalSeconds = endTime.epochSecond - startTime.epochSecond
        if (totalSeconds <= 0) return

        val session = FocusSessionEntity(
            id = UUID.randomUUID().toString(),
            modeId = mode.id,
            startTime = startTime,
            endTime = endTime,
            totalSecondsFocused = totalSeconds.toInt(),
            isCompleted = true,
            note = note.trim(),
        ).withTarget(target)
        viewModelScope.launch {
            focusRepository.insertSession(session)
            tagRepository.setItemTags(TaggedItemType.SESSION, session.id, tagRepository.sessionTagIds(target))
        }
    }

    /**
     * Applies an edit to an already logged session: its focused time is re-derived from the new
     * range. A session keeps the tags it was logged with until it is retargeted, so retagging an
     * item later doesn't rewrite its history. Retargeting doesn't undo or redo any auto-completion the session triggered when it
     * was recorded. Without a [note], the session keeps its own.
     */
    fun updateSession(
        session: FocusSessionEntity,
        mode: FocusModeEntity,
        startTime: Instant,
        endTime: Instant,
        target: FocusTargetSelection?,
        note: String = session.note,
    ) {
        val span = (endTime.epochSecond - startTime.epochSecond).toInt()
        if (span <= 0) return
        // The editor's span includes breaks; keep the real focus time unless the times changed.
        val storedEnd = session.endTime
        val timesUnchanged = startTime == session.startTime && storedEnd != null &&
            Duration.between(session.startTime, storedEnd).toMinutes() ==
            Duration.between(startTime, endTime).toMinutes()
        val totalSeconds = if (timesUnchanged) session.totalSecondsFocused else span

        val updated = session.copy(
            modeId = mode.id,
            startTime = startTime,
            endTime = if (timesUnchanged) storedEnd else endTime,
            totalSecondsFocused = totalSeconds,
            note = note.trim(),
        ).withTarget(target)

        viewModelScope.launch {
            focusRepository.updateSession(updated)
            val sameItem = target != null && target.type == session.targetType && target.id == session.targetId
            if (!sameItem) tagRepository.setItemTags(TaggedItemType.SESSION, updated.id, tagRepository.sessionTagIds(target))
        }
    }

    /** Deletes a logged session (and its distractions, by cascade). */
    fun deleteSession(session: FocusSessionEntity) {
        viewModelScope.launch {
            focusRepository.deleteSession(session)
        }
    }
}

/** Built-in modes with their phases as (type, minutes); 0 minutes is open-ended, -1 is user-set. */
private val SYSTEM_MODES = listOf(
    FocusModeEntity(
        id = FocusModeEntity.SYSTEM_STOPWATCH_ID,
        name = "Stopwatch",
        type = FocusModeType.STOPWATCH,
        isSystem = true,
    ) to listOf(PhaseType.FOCUS to 0),
    FocusModeEntity(
        id = FocusModeEntity.SYSTEM_FLEXIBLE_ID,
        name = "Flexible",
        type = FocusModeType.FLEXIBLE,
        isSystem = true,
    ) to listOf(PhaseType.FOCUS to -1),
    // Four 25-minute focus blocks; the last break is the long one.
    FocusModeEntity(
        id = FocusModeEntity.SYSTEM_POMODORO_ID,
        name = "Pomodoro Classic",
        type = FocusModeType.POMODORO,
        isSystem = true,
    ) to (1..4).flatMap { block -> listOf(PhaseType.FOCUS to 25, PhaseType.REST to if (block == 4) 15 else 5) },
)
