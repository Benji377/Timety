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

/** Where the focus timer is in a session. */
enum class TimerPhase {
    IDLE,
    RUNNING,
    PAUSED,

    /** A phase ended and the next one waits for the user to continue. */
    AWAITING_CONTINUE,
}

/** Snapshot of the focus timer's current state, exposed to the UI via [FocusTimer.timerState]. */
data class TimerState(
    val phase: TimerPhase = TimerPhase.IDLE,
    val secondsRemaining: Int = 25 * 60,
    val totalPhaseSeconds: Int = 25 * 60,
    val isRestPhase: Boolean = false,
    val isStopwatch: Boolean = false,
    val elapsedSeconds: Int = 0,
) {
    val isRunning: Boolean get() = phase == TimerPhase.RUNNING
    val isPaused: Boolean get() = phase == TimerPhase.PAUSED
    val isAwaitingContinue: Boolean get() = phase == TimerPhase.AWAITING_CONTINUE

    /** A session is underway, including the gap between two phases. */
    val isSessionActive: Boolean
        get() = phase != TimerPhase.IDLE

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

/**
 * Owns the focus/stopwatch timer state machine. Ticks once per second on [scope] while running,
 * reading the time from [clock], and exposes its state as a [StateFlow] consumed by
 * [FocusTimerService] and the UI. The app has one, [FocusTimerManager]; tests build their own on
 * virtual time.
 */
open class FocusTimer(val clock: Clock, private val scope: CoroutineScope) {
    private val _timerState = MutableStateFlow(TimerState())
    val timerState: StateFlow<TimerState> = _timerState.asStateFlow()

    /**
     * Transition-level view of [timerState] for UI that only cares where the session is.
     * StateFlow conflates equal values, so collectors recompose on transitions but not on
     * every one-second tick.
     */
    val phase: StateFlow<TimerPhase> = _timerState
        .map { it.phase }
        .stateIn(scope, SharingStarted.Eagerly, TimerPhase.IDLE)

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
     * Only while idle or between phases: a running or paused phase keeps its own. A stopwatch stops
     * itself, and is logged, once it reaches [stopwatchLimitSeconds] (0 = no limit).
     */
    fun setMode(
        totalPhaseSeconds: Int,
        isRestPhase: Boolean,
        isStopwatch: Boolean = false,
        stopwatchLimitSeconds: Int = 0,
    ) {
        if (_timerState.value.isRunning || _timerState.value.isPaused) return
        this.stopwatchLimitSeconds = if (isStopwatch) stopwatchLimitSeconds else 0
        _timerState.update {
            it.copy(
                totalPhaseSeconds = totalPhaseSeconds,
                secondsRemaining = totalPhaseSeconds,
                isRestPhase = isRestPhase,
                isStopwatch = isStopwatch,
                elapsedSeconds = 0,
            )
        }
        phaseBaseTime = null
        accumulatedElapsed = 0
    }

    /** Starts or resumes ticking from the current phase state. */
    fun startTimer() {
        if (_timerState.value.isRunning) return
        // Must be read before the state update below clears the paused flag, otherwise the
        // resume branch is unreachable and the countdown silently swallows the pause duration.
        val resuming = _timerState.value.isPaused
        if (!_timerState.value.isSessionActive) sessionStartedAt = clock.instant()
        lastActiveAt = null

        _timerState.update { it.copy(phase = TimerPhase.RUNNING) }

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

    /** Pauses a running phase, preserving the elapsed time so [startTimer] can resume from it. */
    fun pauseTimer() {
        if (!_timerState.value.isRunning) return
        job?.cancel()
        lastActiveAt = clock.instant()
        _timerState.update { it.copy(phase = TimerPhase.PAUSED) }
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
                phase = TimerPhase.IDLE,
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
                    it.copy(phase = TimerPhase.AWAITING_CONTINUE, secondsRemaining = 0)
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
