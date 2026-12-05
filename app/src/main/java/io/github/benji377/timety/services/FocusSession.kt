package io.github.benji377.timety.services

import io.github.benji377.timety.data.model.focus.DistractionEntity
import io.github.benji377.timety.data.model.focus.DistractionType
import io.github.benji377.timety.data.model.focus.FocusModeEntity
import io.github.benji377.timety.data.model.focus.FocusModeType
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.focus.FocusTargetSelection
import io.github.benji377.timety.data.model.focus.FocusTargetType
import io.github.benji377.timety.data.model.focus.PhaseType
import io.github.benji377.timety.data.model.focus.SessionPhaseEntity
import io.github.benji377.timety.data.model.tag.TaggedItemType
import io.github.benji377.timety.data.repository.FocusRepository
import io.github.benji377.timety.data.repository.HabitRepository
import io.github.benji377.timety.data.repository.RecurringTaskRepository
import io.github.benji377.timety.data.repository.SettingsRepository
import io.github.benji377.timety.data.repository.TagRepository
import io.github.benji377.timety.data.repository.TaskRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** The repositories of what a focus session can link to, and of the tags it copies from them. */
class FocusLinkRepositories(
    val habits: HabitRepository,
    val tasks: TaskRepository,
    val recurringTasks: RecurringTaskRepository,
    val tags: TagRepository,
)

/**
 * The focus session in progress: its mode and phases, which phase it is on, what it is logged
 * against, and the time banked so far. It lives as long as the app process, like [timer], so a
 * session runs, moves between phases and is logged whether or not a screen is open, also from the
 * notification's actions. Once a session with a finished focus phase is logged, its task,
 * recurring task or habit is completed when the auto-complete setting is on; a discarded session
 * logs and completes nothing.
 */
class FocusSession(
    private val timer: FocusTimer,
    private val focusRepository: FocusRepository,
    private val settingsRepository: SettingsRepository,
    private val links: FocusLinkRepositories,
    private val completionActions: CompletionActions,
    private val scope: CoroutineScope,
) {
    // The timer's clock, so a session's times and the timer's agree.
    private val clock: Clock = timer.clock

    private val _selectedTarget = MutableStateFlow<FocusTargetSelection?>(null)

    /** What the next or current session is logged against; null for nothing. */
    val selectedTarget: StateFlow<FocusTargetSelection?> = _selectedTarget.asStateFlow()

    fun selectTarget(target: FocusTargetSelection?) {
        _selectedTarget.value = target
    }

    private val _activeMode = MutableStateFlow<FocusModeEntity?>(null)

    /** The mode of the session in progress; null while idle. */
    val activeMode: StateFlow<FocusModeEntity?> = _activeMode.asStateFlow()

    private val _phaseIndex = MutableStateFlow(0)

    /** The phase the session is on, or the first one while idle. */
    val phaseIndex: StateFlow<Int> = _phaseIndex.asStateFlow()

    private var phases: List<SessionPhaseEntity> = emptyList()
    private var flexibleMinutes = 0
    private var stopwatchLimitSeconds = 0

    private var sessionId = UUID.randomUUID().toString()
    private var bankedFocusSeconds = 0

    // Auto-complete needs a finished focus phase, not just a session stopped partway.
    private var focusPhaseCompleted = false
    private val pendingDistractions = mutableListOf<DistractionEntity>()

    init {
        // Subscribed before this constructor returns, so no timer event can be missed.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            timer.phaseCompleteEvent.collect { (isRestPhase, durationSeconds) ->
                if (!isRestPhase) {
                    bankedFocusSeconds += durationSeconds
                    focusPhaseCompleted = true
                }
                if (_phaseIndex.value + 1 >= phases.size) timer.stopTimer()
            }
        }
        // Every way a session ends (Stop in the app or the notification, Reset, a stopwatch at its
        // limit, the last phase) comes through here: bank the partial phase, then log or discard.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            timer.stopEvent.collect { info ->
                if (!info.discard) {
                    if (!info.wasRestPhase) bankedFocusSeconds += info.elapsedFocusSeconds
                    log(info.startedAt, info.endedAt)
                }
                reset()
            }
        }
    }

    /**
     * Sets the timer up for the first phase of [mode], whose [modePhases] are in order. Send
     * [FocusTimerService.ACTION_START] next, so the timer runs inside the foreground service. A
     * flexible phase lasts [flexibleMinutes], and a stopwatch stops at [stopwatchLimitSeconds].
     * False while a session is underway or when the mode has no phases.
     */
    fun start(
        mode: FocusModeEntity,
        modePhases: List<SessionPhaseEntity>,
        flexibleMinutes: Int,
        stopwatchLimitSeconds: Int,
    ): Boolean {
        if (timer.timerState.value.isSessionActive || modePhases.isEmpty()) return false
        reset()
        _activeMode.value = mode
        phases = modePhases
        this.flexibleMinutes = flexibleMinutes
        this.stopwatchLimitSeconds = stopwatchLimitSeconds
        setUpPhase(0)
        return true
    }

    /**
     * Sets the timer up for the next phase while it waits between two; send
     * [FocusTimerService.ACTION_START] next. False when there is no next phase.
     */
    fun prepareNextPhase(): Boolean {
        if (!timer.timerState.value.isAwaitingContinue) return false
        val next = _phaseIndex.value + 1
        if (next >= phases.size) return false
        setUpPhase(next)
        return true
    }

    private fun setUpPhase(index: Int) {
        val mode = _activeMode.value ?: return
        val phase = phases[index]
        _phaseIndex.value = index
        timer.setMode(
            totalPhaseSeconds = phase.seconds(flexibleMinutes),
            isRestPhase = phase.type == PhaseType.REST,
            isStopwatch = mode.type == FocusModeType.STOPWATCH,
            stopwatchLimitSeconds = stopwatchLimitSeconds,
        )
    }

    fun logDistraction(type: DistractionType, note: String = "") {
        pendingDistractions += DistractionEntity(sessionId = sessionId, time = clock.instant(), type = type, note = note)
    }

    /** Logs the session spanning [startedAt] to [endedAt], as the timer reports them. */
    private fun log(startedAt: Instant?, endedAt: Instant?) {
        val mode = _activeMode.value ?: return
        // Sessions under a minute round down to "0m" everywhere in the UI and only add noise to the
        // stats and calendar, so they are dropped instead of logged.
        if (bankedFocusSeconds < MIN_LOGGED_SECONDS) return
        val target = _selectedTarget.value
        val session = FocusSessionEntity(
            id = sessionId,
            modeId = mode.id,
            startTime = startedAt ?: clock.instant().minusSeconds(bankedFocusSeconds.toLong()),
            endTime = endedAt ?: clock.instant(),
            totalSecondsFocused = bankedFocusSeconds,
            isCompleted = true,
        ).withTarget(target)
        val distractions = pendingDistractions.toList()
        val toComplete = target?.takeIf { focusPhaseCompleted }
        scope.launch {
            focusRepository.insertSessionWithDistractions(session, distractions)
            links.tags.setItemTags(TaggedItemType.SESSION, session.id, links.tags.sessionTagIds(target))
            if (toComplete != null && settingsRepository.autoCompleteFocus.get()) complete(toComplete)
        }
    }

    private fun reset() {
        pendingDistractions.clear()
        bankedFocusSeconds = 0
        focusPhaseCompleted = false
        sessionId = UUID.randomUUID().toString()
        _activeMode.value = null
        _phaseIndex.value = 0
    }

    /**
     * Completes [target] after a logged session. Goals are never completed: a session only counts
     * time toward them, and their progress units aren't time.
     */
    private suspend fun complete(target: FocusTargetSelection) {
        when (target.type) {
            FocusTargetType.TASK -> completionActions.completeTask(links.tasks, target.id)
            FocusTargetType.RECURRING_TASK -> {
                val entry = links.recurringTasks.observeTask(target.id).first() ?: return
                // Once per day, like a habit: a second session must not log another occurrence.
                val today = LocalDate.now(clock)
                val zone = ZoneId.systemDefault()
                if (entry.completed.any { it.completedAt.atZone(zone).toLocalDate() == today }) return
                completionActions.completeRecurringOccurrence(
                    links.recurringTasks,
                    entry.task,
                    autoSkip = settingsRepository.recurringAutoSkipWindow(),
                )
            }
            FocusTargetType.HABIT -> completionActions.completeHabitToday(links.habits, target.id)
            FocusTargetType.TAG, FocusTargetType.GOAL -> Unit
        }
    }

    private companion object {
        const val MIN_LOGGED_SECONDS = 60
    }
}

/**
 * A phase's length in seconds. Its minutes encode two special cases: 0 is a stopwatch with no
 * fixed length, and -1 a flexible phase that lasts [flexibleMinutes].
 */
fun SessionPhaseEntity.seconds(flexibleMinutes: Int): Int = when (durationMinutes) {
    0 -> 0
    -1 -> flexibleMinutes * 60
    else -> durationMinutes * 60
}

/** The tags a session logged against [target] gets: the tag itself, or a copy of the item's. */
suspend fun TagRepository.sessionTagIds(target: FocusTargetSelection?): Set<String> {
    val itemType = when (target?.type) {
        null -> return emptySet()
        FocusTargetType.TAG -> return setOf(target.id)
        FocusTargetType.TASK -> TaggedItemType.TASK
        FocusTargetType.RECURRING_TASK -> TaggedItemType.RECURRING_TASK
        FocusTargetType.HABIT -> TaggedItemType.HABIT
        FocusTargetType.GOAL -> TaggedItemType.GOAL
    }
    return tagsByItem(itemType).first()[target.id].orEmpty().mapTo(HashSet()) { it.id }
}

/** [this] logged against [target]. A tag target lives in session_tags alone, so a rename can't leave a stale label behind. */
fun FocusSessionEntity.withTarget(target: FocusTargetSelection?): FocusSessionEntity {
    val item = target?.takeIf { it.type != FocusTargetType.TAG }
    return copy(
        targetType = item?.type,
        targetId = item?.id,
        targetLabel = item?.label,
    )
}
