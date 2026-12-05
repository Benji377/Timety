package io.github.benji377.timety.services

import io.github.benji377.timety.testutil.SchedulerClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration

/** The focus timer on virtual time: every second is exact and no test waits for real. */
@OptIn(ExperimentalCoroutinesApi::class)
class FocusTimerManagerTest {
    private val start = SchedulerClock.DEFAULT_START

    // TimerState (pure).

    @Test
    fun countdownProgressIsRemainingOverTotal() {
        val state = TimerState(secondsRemaining = 150, totalPhaseSeconds = 300)
        assertEquals(0.5f, state.progress)
    }

    @Test
    fun progressIsFullWhenTotalIsZero() {
        assertEquals(1f, TimerState(secondsRemaining = 0, totalPhaseSeconds = 0).progress)
    }

    @Test
    fun stopwatchProgressIsAlwaysZero() {
        val state = TimerState(isStopwatch = true, elapsedSeconds = 90, totalPhaseSeconds = 0)
        assertEquals(0f, state.progress)
    }

    @Test
    fun centerTextShowsRemainingForCountdown() {
        val state = TimerState(secondsRemaining = 25 * 60, totalPhaseSeconds = 25 * 60)
        assertEquals("25:00", state.centerText)
    }

    @Test
    fun centerTextShowsElapsedForStopwatch() {
        val state = TimerState(isStopwatch = true, elapsedSeconds = 61, secondsRemaining = 0)
        assertEquals("01:01", state.centerText)
    }

    @Test
    fun centerTextZeroPadsMinutesAndSeconds() {
        val state = TimerState(secondsRemaining = 9, totalPhaseSeconds = 60)
        assertEquals("00:09", state.centerText)
    }

    // setMode.

    @Test
    fun setModeInitializesCountdownState() = timerTest { timer ->
        timer.setMode("Pomodoro Classic", 25 * 60, isRestPhase = false)
        val state = timer.timerState.value
        assertEquals("Pomodoro Classic", state.modeName)
        assertEquals(25 * 60, state.totalPhaseSeconds)
        assertEquals(25 * 60, state.secondsRemaining)
        assertFalse(state.isRestPhase)
        assertFalse(state.isStopwatch)
        assertFalse(state.isRunning)
    }

    @Test
    fun setModeInitializesStopwatchState() = timerTest { timer ->
        timer.setMode("Stopwatch", 0, isRestPhase = false, isStopwatch = true)
        val state = timer.timerState.value
        assertTrue(state.isStopwatch)
        assertEquals(0, state.elapsedSeconds)
        assertEquals("00:00", state.centerText)
    }

    @Test
    fun setModeIsIgnoredWhileRunning() = timerTest { timer ->
        timer.setMode("First", 300, isRestPhase = false)
        timer.startTimer()
        timer.setMode("Second", 60, isRestPhase = true)
        val state = timer.timerState.value
        assertEquals("First", state.modeName)
        assertEquals(300, state.totalPhaseSeconds)
        assertFalse(state.isRestPhase)
    }

    // Start, pause and stop.

    @Test
    fun startTimerSetsRunning() = timerTest { timer ->
        timer.setMode("Focus", 300, isRestPhase = false)
        timer.startTimer()
        val state = timer.timerState.value
        assertTrue(state.isRunning)
        assertFalse(state.isPaused)
    }

    @Test
    fun theCountdownLosesOneSecondPerSecond() = timerTest { timer ->
        timer.setMode("Focus", 300, isRestPhase = false)
        timer.startTimer()
        advanceSeconds(42)
        assertEquals(258, timer.timerState.value.secondsRemaining)
    }

    @Test
    fun pausePreservesRemainingTime() = timerTest { timer ->
        timer.setMode("Focus", 300, isRestPhase = false)
        timer.startTimer()
        advanceSeconds(2)
        timer.pauseTimer()
        val paused = timer.timerState.value
        assertTrue(paused.isPaused)
        assertFalse(paused.isRunning)
        assertEquals(298, paused.secondsRemaining)

        advanceSeconds(60)
        assertEquals(298, timer.timerState.value.secondsRemaining)

        timer.startTimer()
        advanceSeconds(3)
        assertEquals("the pause isn't counted", 295, timer.timerState.value.secondsRemaining)
    }

    @Test
    fun stopResetsStateAndEmitsElapsedFocusSeconds() = timerTest { timer ->
        val stops = record(timer.stopEvent)
        timer.setMode("Focus", 300, isRestPhase = false)
        timer.startTimer()
        advanceSeconds(3)

        timer.stopTimer()
        runCurrent()

        val info = stops.single()
        assertEquals(3, info.elapsedFocusSeconds)
        assertFalse(info.wasRestPhase)
        assertFalse(info.discard)
        val state = timer.timerState.value
        assertFalse(state.isRunning)
        assertFalse(state.isPaused)
        assertEquals(300, state.secondsRemaining)
    }

    @Test
    fun stopWhileIdleEmitsNothing() = timerTest { timer ->
        // A stop without a session must not log a ghost session.
        val stops = record(timer.stopEvent)
        timer.stopTimer()
        runCurrent()
        assertTrue(stops.isEmpty())
    }

    @Test
    fun stopwatchCountsUpAndReportsElapsedOnStop() = timerTest { timer ->
        val stops = record(timer.stopEvent)
        timer.setMode("Stopwatch", 0, isRestPhase = false, isStopwatch = true)
        timer.startTimer()
        advanceSeconds(5)

        val running = timer.timerState.value
        assertTrue(running.isRunning)
        assertFalse("a stopwatch doesn't wait for a next phase", running.isAwaitingContinue)
        assertEquals(5, running.elapsedSeconds)

        timer.stopTimer()
        runCurrent()
        assertEquals(5, stops.single().elapsedFocusSeconds)
    }

    @Test
    fun stopwatchStopsItselfAtItsLimit_andReportsTheLimit() = timerTest { timer ->
        val stops = record(timer.stopEvent)
        timer.setMode("Stopwatch", 0, isRestPhase = false, isStopwatch = true, stopwatchLimitSeconds = 60)
        timer.startTimer()
        advanceSeconds(59)
        assertTrue(stops.isEmpty())

        advanceSeconds(1)
        val info = stops.single()
        assertFalse("reaching the limit logs the session", info.discard)
        assertEquals(60, info.elapsedFocusSeconds)
        assertFalse(timer.timerState.value.isSessionActive)
    }

    @Test
    fun countdownCompletionEntersAwaitingContinueAndBanksPhase() = timerTest { timer ->
        val phases = record(timer.phaseCompleteEvent)
        val stops = record(timer.stopEvent)
        timer.setMode("Short", 60, isRestPhase = false)
        timer.startTimer()
        advanceSeconds(60)

        assertEquals(listOf(false to 60), phases)
        val state = timer.timerState.value
        assertTrue(state.isAwaitingContinue)
        assertFalse(state.isRunning)
        assertEquals(0, state.secondsRemaining)

        // The phase was banked with the event; stopping now must not count it twice.
        timer.stopTimer()
        runCurrent()
        assertEquals(0, stops.single().elapsedFocusSeconds)
    }

    @Test
    fun resumingKeepsThePausedPhaseLength() = timerTest { timer ->
        // The screen re-sends the mode on resume; a different length (e.g. the Flexible picker
        // reset to its default) must not change the phase or the time it banks.
        val stops = record(timer.stopEvent)
        timer.setMode("Flexible", 600, isRestPhase = false)
        timer.startTimer()
        advanceSeconds(2)
        timer.pauseTimer()

        timer.setMode("Flexible", 1500, isRestPhase = false)
        val resumed = timer.timerState.value
        assertEquals(600, resumed.totalPhaseSeconds)
        assertEquals(598, resumed.secondsRemaining)

        timer.startTimer()
        advanceSeconds(1)
        timer.stopTimer()
        runCurrent()
        assertEquals(3, stops.single().elapsedFocusSeconds)
    }

    @Test
    fun stopReportsTheRealStartAndTheLastActiveMoment() = timerTest { timer ->
        val stops = record(timer.stopEvent)
        timer.setMode("Focus", 300, isRestPhase = false)
        timer.startTimer()
        advanceSeconds(10)
        timer.pauseTimer()
        // Left paused before Stop: the pause must not stretch the logged span.
        advanceSeconds(90)

        timer.stopTimer()
        runCurrent()
        val info = stops.single()
        assertEquals(start, info.startedAt)
        assertEquals(start.plusSeconds(10), info.endedAt)
    }

    @Test
    fun discardStopIsFlagged() = timerTest { timer ->
        val stops = record(timer.stopEvent)
        timer.setMode("Focus", 300, isRestPhase = false)
        timer.startTimer()
        timer.stopTimer(discard = true)
        runCurrent()
        assertTrue(stops.single().discard)
    }

    @Test
    fun aChimeIsExpectedDuringASession_andShortlyAfterItStops() = timerTest { timer ->
        val clock = SchedulerClock(testScheduler)
        assertFalse("a fresh process expects no chime", timer.isPhaseChimeExpected(clock.millis()))
        timer.setMode("Focus", 60, isRestPhase = false)
        timer.startTimer()
        assertTrue(timer.isPhaseChimeExpected(clock.millis()))

        timer.stopTimer()
        assertTrue(timer.isPhaseChimeExpected(clock.millis() + Duration.ofSeconds(14).toMillis()))
        assertFalse(timer.isPhaseChimeExpected(clock.millis() + Duration.ofSeconds(15).toMillis()))
    }

    /** Runs [block] with a fresh timer on this test's virtual time. */
    private fun timerTest(block: suspend TestScope.(FocusTimer) -> Unit) = runTest {
        val timer = FocusTimer(SchedulerClock(testScheduler), backgroundScope)
        block(timer)
        // A timer left ticking would keep the test's background work alive; stop it quietly.
        timer.stopTimer(discard = true)
    }

    /** Collects what [flow] emits from now on; subscribed before this returns. */
    private fun <T> TestScope.record(flow: SharedFlow<T>): List<T> {
        val received = mutableListOf<T>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { flow.collect { received += it } }
        return received
    }

    private fun TestScope.advanceSeconds(seconds: Long) {
        advanceTimeBy(Duration.ofSeconds(seconds).toMillis())
        runCurrent()
    }
}
