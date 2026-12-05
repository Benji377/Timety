package io.github.benji377.timety.services

import io.github.benji377.timety.di.AppDispatchers
import io.github.benji377.timety.util.datetime.DeviceClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant
import kotlin.time.Duration.Companion.milliseconds

/** Snapshot of the focus timer's current state, exposed to the UI via [FocusTimer.timerState]. */
data class TimerState(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val isAwaitingContinue: Boolean = false,
    val secondsRemaining: Int = 25 * 60,
    val totalPhaseSeconds: Int = 25 * 60,
    val modeName: String = "Pomodoro",
    val isRestPhase: Boolean = false,
    val isStopwatch: Boolean = false,
    val elapsedSeconds: Int = 0,
) {
    /** A session is underway, including the gap between two phases. */
    val isSessionActive: Boolean
        get() = isRunning || isPaused || isAwaitingContinue

    val progress: Float
        get() = if (isStopwatch) 0f else if (totalPhaseSeconds > 0) (secondsRemaining.toFloat() / totalPhaseSeconds).coerceIn(
            0f,
            1f
        ) else 1f

    val centerText: String
        get() {
            val displaySecs = if (isStopwatch) elapsedSeconds else secondsRemaining
            val mins = displaySecs / 60
            val secs = displaySecs % 60
            return String.format(java.util.Locale.ROOT, "%02d:%02d", mins, secs)
        }
}

/** Coarse running/paused flags; changes only on phase transitions, never per tick. */
data class TimerFlags(val isRunning: Boolean = false, val isPaused: Boolean = false)

/**
 * Owns the focus/stopwatch timer state machine. Ticks once per second on [scope] while running,
 * reading the time from [clock], and exposes its state as a [StateFlow] consumed by
 * [FocusTimerService] and the UI. The app has one, [FocusTimerManager]; tests build their own on
 * virtual time.
 */
open class FocusTimer(private val clock: Clock, private val scope: CoroutineScope) {
    private val _timerState = MutableStateFlow(TimerState())
    val timerState: StateFlow<TimerState> = _timerState.asStateFlow()

    /**
     * Transition-level view of [timerState] for UI that only cares whether a session is
     * active. StateFlow conflates equal values, so collectors recompose on state changes
     * but not on every one-second tick.
     */
    val timerFlags: StateFlow<TimerFlags> = _timerState
        .map { TimerFlags(it.isRunning, it.isPaused) }
        .stateIn(scope, SharingStarted.Eagerly, TimerFlags())

    val phaseCompleteEvent =
        kotlinx.coroutines.flow.MutableSharedFlow<Pair<Boolean, Int>>(extraBufferCapacity = 1)

    /**
     * Emitted by [stopEvent] when a session ends, carrying the elapsed time to bank. [startedAt] is
     * when the session first started ticking and [endedAt] the last moment it was ticking, so a
     * session left paused or waiting between phases doesn't stretch to the time Stop was pressed.
     */
    data class StopInfo(
        val elapsedFocusSeconds: Int,
        val wasRestPhase: Boolean,
        val discard: Boolean,
        val startedAt: Instant? = null,
        val endedAt: Instant? = null,
    )

    val stopEvent = kotlinx.coroutines.flow.MutableSharedFlow<StopInfo>(extraBufferCapacity = 1)

    private var job: Job? = null

    private var phaseBaseTime: Instant? = null
    private var currentPhaseTotalSeconds: Int = 0
    private var accumulatedElapsed: Int = 0
    private var stopwatchLimitSeconds: Int = 0
    private var sessionStartedAt: Instant? = null

    // When ticking last stopped (pause or phase end); null while ticking.
    private var lastActiveAt: Instant? = null

    @Volatile
    private var lastSessionStoppedAtMs: Long = 0L

    /**
     * Whether a phase-end chime firing now belongs to a real session: one is active, or one just
     * stopped as its last phase ended. A fresh process (the old one was killed) has neither.
     */
    fun isPhaseChimeExpected(nowMs: Long): Boolean {
        return _timerState.value.isSessionActive || nowMs - lastSessionStoppedAtMs < CHIME_GRACE_MS
    }

    /**
     * Configures the timer for a new phase without starting it; call [startTimer] to begin ticking.
     * A stopwatch stops itself, and is logged, once it reaches [stopwatchLimitSeconds] (0 = no limit).
     */
    fun setMode(
        name: String,
        totalPhaseSeconds: Int,
        isRestPhase: Boolean,
        isStopwatch: Boolean = false,
        stopwatchLimitSeconds: Int = 0,
    ) {
        if (_timerState.value.isRunning) return
        this.stopwatchLimitSeconds = if (isStopwatch) stopwatchLimitSeconds else 0
        val resuming = _timerState.value.isPaused
        // isAwaitingContinue is deliberately NOT cleared here (startTimer does that): when
        // continuing into the next phase, clearing it would emit a transient all-idle state
        // that FocusTimerService's observer treats as "session over" - it then kills itself
        // in a race with the incoming ACTION_START, losing the foreground notification and
        // the phase-end sound alarm for the rest of the session.
        // A paused phase keeps its length: the countdown and the banked time are both measured
        // against it, so swapping it on resume would log time that never passed.
        _timerState.update {
            it.copy(
                modeName = name,
                totalPhaseSeconds = if (resuming) it.totalPhaseSeconds else totalPhaseSeconds,
                secondsRemaining = if (resuming) it.secondsRemaining else totalPhaseSeconds,
                isRestPhase = isRestPhase,
                isStopwatch = isStopwatch,
                elapsedSeconds = if (resuming) it.elapsedSeconds else 0
            )
        }
        if (!resuming) {
            phaseBaseTime = null
            accumulatedElapsed = 0
        }
    }

    /** Starts or resumes ticking from the current phase state. */
    fun startTimer() {
        if (_timerState.value.isRunning) return
        // Must be read before the state update below clears the paused flag, otherwise the
        // resume branch is unreachable and the countdown silently swallows the pause duration.
        val resuming = _timerState.value.isPaused
        if (!_timerState.value.isSessionActive) sessionStartedAt = clock.instant()
        lastActiveAt = null

        _timerState.update {
            it.copy(
                isRunning = true,
                isPaused = false,
                isAwaitingContinue = false
            )
        }

        if (phaseBaseTime == null) {
            phaseBaseTime = clock.instant()
            currentPhaseTotalSeconds = _timerState.value.totalPhaseSeconds
        } else if (resuming) {
            // Bank the pre-pause elapsed time and re-anchor, so the paused wall time is excluded.
            accumulatedElapsed = _timerState.value.elapsedSeconds
            phaseBaseTime = clock.instant()
        }

        job?.cancel()
        job = scope.launch {
            while (isActive) {
                tick()
                delay(1000.milliseconds)
            }
        }
    }

    /** Pauses ticking, preserving the elapsed time so [startTimer] can resume from it. */
    fun pauseTimer() {
        job?.cancel()
        if (_timerState.value.isRunning) lastActiveAt = clock.instant()
        _timerState.update { it.copy(isRunning = false, isPaused = true) }
    }

    /** Stops the timer and, if a session was active, emits its banked elapsed time via [stopEvent]. */
    fun stopTimer(discard: Boolean = false) {
        job?.cancel()
        val state = _timerState.value
        val wasActive = state.isSessionActive
        val startedAt = sessionStartedAt
        val endedAt = if (state.isRunning) clock.instant() else lastActiveAt ?: clock.instant()
        sessionStartedAt = null
        lastActiveAt = null
        val elapsed = when {
            state.isAwaitingContinue -> 0 // Already banked via phaseCompleteEvent.
            state.isStopwatch -> state.elapsedSeconds
            else -> (state.totalPhaseSeconds - state.secondsRemaining).coerceAtLeast(0)
        }
        phaseBaseTime = null
        accumulatedElapsed = 0
        _timerState.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                isAwaitingContinue = false,
                secondsRemaining = it.totalPhaseSeconds,
                elapsedSeconds = 0,
            )
        }
        if (wasActive) {
            lastSessionStoppedAtMs = clock.millis()
            stopEvent.tryEmit(StopInfo(elapsed, state.isRestPhase, discard, startedAt, endedAt))
        }
    }

    private fun tick() {
        val baseTime = phaseBaseTime ?: return
        val now = clock.instant()
        val currentChunkElapsed = (now.epochSecond - baseTime.epochSecond).toInt()
        val totalElapsed = accumulatedElapsed + currentChunkElapsed

        if (_timerState.value.isStopwatch) {
            val limit = stopwatchLimitSeconds
            if (limit > 0 && totalElapsed >= limit) {
                _timerState.update { it.copy(elapsedSeconds = limit) }
                stopTimer()
                return
            }
            _timerState.update { it.copy(elapsedSeconds = totalElapsed) }
        } else {
            val remaining = (currentPhaseTotalSeconds - totalElapsed).coerceAtLeast(0)
            if (remaining <= 0) {
                job?.cancel()
                lastActiveAt = now
                val isRestPhase = _timerState.value.isRestPhase
                val duration = _timerState.value.totalPhaseSeconds

                _timerState.update {
                    it.copy(
                        isRunning = false,
                        isPaused = false,
                        isAwaitingContinue = true,
                        secondsRemaining = 0,
                    )
                }
                phaseCompleteEvent.tryEmit(Pair(isRestPhase, duration))
            } else {
                _timerState.update {
                    it.copy(
                        secondsRemaining = remaining,
                        elapsedSeconds = totalElapsed
                    )
                }
            }
        }
    }

    private companion object {
        const val CHIME_GRACE_MS = 15_000L
    }
}

/** The app's focus timer, on the phone's clock. */
object FocusTimerManager : FocusTimer(DeviceClock, CoroutineScope(AppDispatchers().default + SupervisorJob()))
