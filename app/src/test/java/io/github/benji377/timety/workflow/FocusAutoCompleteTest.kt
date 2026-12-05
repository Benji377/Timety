package io.github.benji377.timety.workflow

import android.app.Application
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.data.model.focus.FocusModeEntity
import io.github.benji377.timety.data.model.focus.FocusModeType
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.focus.FocusTargetSelection
import io.github.benji377.timety.data.model.focus.FocusTargetType
import io.github.benji377.timety.data.model.focus.PhaseType
import io.github.benji377.timety.data.model.focus.SessionPhaseEntity
import io.github.benji377.timety.data.model.focus.displayName
import io.github.benji377.timety.data.model.goal.GoalEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.data.model.tag.TagEntity
import io.github.benji377.timety.data.model.tag.TaggedItemType
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.di.focusSession
import io.github.benji377.timety.services.FocusTimer
import io.github.benji377.timety.services.FocusTimerManager
import io.github.benji377.timety.services.TimerPhase
import io.github.benji377.timety.testutil.SchedulerClock
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.TestViewModels
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.get
import io.github.benji377.timety.testutil.idle
import io.github.benji377.timety.testutil.value
import io.github.benji377.timety.ui.viewmodel.FocusViewModel
import io.github.benji377.timety.ui.viewmodel.ModeDeleteBlocker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Drives [FocusViewModel] through finished focus phases and session ends to check what
 * auto-complete does to each target type: at most one completion per session, never for goals,
 * nothing while the setting is off, and nothing at all for a discarded session.
 */
@RunWith(AndroidJUnit4::class)
class FocusAutoCompleteTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val application = context.applicationContext as Application

    @get:Rule
    val appRule = TestApplicationRule()
    private val clock get() = appRule.container.clock

    private val container get() = appRule.container
    private lateinit var viewModels: TestViewModels
    private lateinit var focusViewModel: FocusViewModel

    private val now: Instant by lazy { clock.instant().truncatedTo(ChronoUnit.MILLIS) }
    private val mode = FocusModeEntity("mode-1", "Deep work", FocusModeType.CUSTOM)

    // Two phases, so finishing the first one waits for "continue" instead of ending the session.
    private val modePhases = listOf(
        SessionPhaseEntity(modeId = mode.id, type = PhaseType.FOCUS, durationMinutes = PHASE_MINUTES, orderIndex = 0),
        SessionPhaseEntity(modeId = mode.id, type = PhaseType.REST, durationMinutes = 5, orderIndex = 1),
    )

    @Before
    fun setUp() {
        viewModels = TestViewModels(application, container)
        drive {
            container.focusRepository.insertModeWithPhases(mode, modePhases)
            container.settingsRepository.saveAutoCompleteFocus(true)
        }
        focusViewModel = viewModels.get()
        // The timer events are fire-and-forget: one emitted before the session subscribes is lost.
        idle()
        assertTrue(
            "the focus session should subscribe to the timer events",
            FocusTimerManager.phaseCompleteEvent.subscriptionCount.value > 0 &&
                FocusTimerManager.stopEvent.subscriptionCount.value > 0,
        )
    }

    @After
    fun tearDown() {
        viewModels.clear()
        // The timer is app-wide; a failed test must not leave it running for the next one.
        FocusTimerManager.stopTimer(discard = true)
    }

    @Test
    fun aSinglePhaseModesLastPhase_endsTheSession_logsItOnTheTask_andChecksTheTaskOff() {
        val sprint = FocusModeEntity("mode-sprint", "Sprint", FocusModeType.CUSTOM)
        val task = TaskEntity(id = "task-sprint", title = "Write the report", createdAt = now)
        drive {
            container.focusRepository.insertModeWithPhases(
                sprint,
                listOf(SessionPhaseEntity(modeId = sprint.id, type = PhaseType.FOCUS, durationMinutes = 1, orderIndex = 0)),
            )
            container.taskRepository.insertTask(task)
        }
        focusViewModel.setSelectedTarget(FocusTargetSelection.of(FocusTargetType.TASK, task.id, task.title))
        val sprintPhases = listOf(SessionPhaseEntity(modeId = sprint.id, type = PhaseType.FOCUS, durationMinutes = 1, orderIndex = 0))
        assertTrue(focusViewModel.startSession(sprint, sprintPhases, flexibleMinutes = 25, stopwatchLimitSeconds = 0))
        FocusTimerManager.startTimer()

        // What the timer emits when the minute is up.
        FocusTimerManager.phaseCompleteEvent.tryEmit(false to 60)
        idle()

        val session = awaitSingleSession()
        assertEquals(FocusTargetType.TASK, session.targetType)
        assertEquals(task.id, session.targetId)
        assertTrue("at least the minute is logged: ${session.totalSecondsFocused}", session.totalSecondsFocused >= 60)
        assertTrue("with auto-complete on, the task is checked off", isTaskCompleted(task.id))
        assertFalse("the last phase ends the session", FocusTimerManager.timerState.value.isSessionActive)
    }

    @Test
    fun aSession_runsThroughItsPhases_andTheLastOneLogsIt() {
        // A timer of its own, on the test's virtual time, so the phases really run out.
        val scheduler = appRule.dispatcher.scheduler
        val timer = FocusTimer(SchedulerClock(scheduler), container.applicationScope)
        val session = container.focusSession(timer)
        assertTrue(session.start(mode, modePhases, flexibleMinutes = 25, stopwatchLimitSeconds = 0))
        timer.startTimer()

        advanceSeconds(PHASE_MINUTES * 60L)
        assertEquals(TimerPhase.AWAITING_CONTINUE, timer.timerState.value.phase)
        assertTrue("there is a next phase", session.prepareNextPhase())
        assertEquals(1, session.phaseIndex.value)
        assertTrue("the rest phase is next", timer.timerState.value.isRestPhase)

        timer.startTimer()
        advanceSeconds(5 * 60L)
        assertFalse("the last phase ends the session", timer.timerState.value.isSessionActive)
        assertEquals("only focus time counts", PHASE_MINUTES * 60, awaitSingleSession().totalSecondsFocused)
    }

    @Test
    fun retargetingASessionToAGoal_storesTheTargetAndTheNote_butAddsNoProgress() {
        val task = TaskEntity(id = "task-retarget", title = "Outline", createdAt = now)
        val goal = GoalEntity(
            id = "goal-book",
            name = "Finish the book",
            colorValue = 0,
            targetValue = 5,
            unitLabel = "chapters",
            targetDate = now.plus(30, ChronoUnit.DAYS).atZone(ZoneId.systemDefault()).toLocalDate(),
            createdAt = now,
        )
        drive {
            container.taskRepository.insertTask(task)
            container.goalRepository.insertGoal(goal)
        }
        startSession(FocusTargetSelection.of(FocusTargetType.TASK, task.id, task.title))
        logTwoMinutes()
        val session = awaitSingleSession()

        focusViewModel.updateSession(
            session,
            mode,
            session.startTime,
            session.endTime!!,
            FocusTargetSelection.of(FocusTargetType.GOAL, goal.id, goal.name),
            note = "Outline done",
        )
        val stored = awaitSingleSession()
        assertEquals(FocusTargetType.GOAL to goal.id, stored.targetType to stored.targetId)
        assertEquals("Outline done", stored.note)
        assertTrue(
            "focus time never adds to a goal's progress",
            drive { container.goalRepository.getGoalWithEntriesById(goal.id)!! }.entries.isEmpty(),
        )
    }

    @Test
    fun aHabitSessionStoppedUnderAMinute_logsNothing_andDoesNotCheckTheHabitIn() {
        val habit = HabitEntity(id = "habit-meditate", name = "Meditate", colorValue = 0, frequency = HabitFrequency.DAILY, createdAt = now)
        drive { container.habitRepository.insertHabit(habit) }
        startSession(FocusTargetSelection.of(FocusTargetType.HABIT, habit.id, habit.name))

        FocusTimerManager.stopEvent.tryEmit(FocusTimer.StopInfo(elapsedFocusSeconds = 30, wasRestPhase = false, discard = false))
        idle()

        assertTrue("an accidental start isn't logged", container.focusRepository.allSessions.value().isEmpty())
        assertTrue("nor is the habit checked in", container.habitRepository.allCompletions.value().isEmpty())
    }

    @Test
    fun recurringTask_isCompletedOncePerDay_notPerPhaseOrSession() {
        val task = RecurringTaskEntity(
            id = "recurring-1",
            title = "Water the plants",
            dueDate = now.plus(1, ChronoUnit.DAYS),
            unit = RecurrenceUnit.WEEK,
            createdAt = now,
        )
        drive { container.recurringTaskRepository.insertTask(task) }
        startSession(FocusTargetSelection.of(FocusTargetType.RECURRING_TASK, task.id, task.title))

        finishFocusPhase()
        finishFocusPhase()
        // Give a premature completion the time to land before asserting it didn't.
        idle()
        assertEquals("nothing is completed before the session is logged", 0, occurrenceCount(task.id))

        stopSession()
        awaitOccurrences(task.id, 1, "logging the session should complete the occurrence once")
        startSession(FocusTargetSelection.of(FocusTargetType.RECURRING_TASK, task.id, task.title))
        finishFocusPhase()
        stopSession()
        idle()
        assertEquals("a second session the same day must not complete it again", 1, occurrenceCount(task.id))
    }

    @Test
    fun goal_isNeverCompleted_butTheSessionIsAttributedToIt() {
        val goal = GoalEntity(
            id = "goal-1",
            name = "Ride 100 km",
            colorValue = 0,
            targetValue = 100,
            unitLabel = "km",
            targetDate = now.plus(30, ChronoUnit.DAYS).atZone(ZoneId.systemDefault()).toLocalDate(),
            createdAt = now,
        )
        drive { container.goalRepository.insertGoal(goal) }
        startSession(FocusTargetSelection.of(FocusTargetType.GOAL, goal.id, goal.name))

        finishFocusPhase()
        stopSession()

        val session = container.focusRepository.allSessions.let { sessions ->
            idle()
            assertTrue("the session should be logged", sessions.value().isNotEmpty())
            sessions.value().single()
        }
        assertEquals(FocusTargetType.GOAL, session.targetType)
        assertEquals(goal.id, session.targetId)

        val stored = drive { container.goalRepository.getGoalWithEntriesById(goal.id)!! }
        assertTrue("focus time must not add goal progress", stored.entries.isEmpty())
        assertNull("the goal must stay active", stored.goal.completedAt)
    }

    @Test
    fun task_isCompletedWithoutTheFocusScreen_andOnlyWhileTheSettingIsOn() {
        val task = TaskEntity(id = "task-1", title = "Write the report", createdAt = now)
        drive {
            container.taskRepository.insertTask(task)
            container.settingsRepository.saveAutoCompleteFocus(false)
        }
        startSession(FocusTargetSelection.of(FocusTargetType.TASK, task.id, task.title))

        finishFocusPhase()
        stopSession()
        assertTrue("setting off: the task stays open", !isTaskCompleted(task.id))

        drive { container.settingsRepository.saveAutoCompleteFocus(true) }
        startSession(FocusTargetSelection.of(FocusTargetType.TASK, task.id, task.title))
        finishFocusPhase()
        stopSession()
        idle()
        assertTrue("setting on: the task is completed", isTaskCompleted(task.id))
        idle()
        assertTrue(
            "both sessions are logged",
            container.focusRepository.allSessions.value().size == 2,
        )
    }

    @Test
    fun discardedSession_logsAndCompletesNothing() {
        val task = TaskEntity(id = "task-2", title = "Tidy the desk", createdAt = now)
        drive { container.taskRepository.insertTask(task) }
        startSession(FocusTargetSelection.of(FocusTargetType.TASK, task.id, task.title))

        finishFocusPhase()
        idle()
        assertTrue(
            "a finished phase logs nothing yet",
            container.focusRepository.allSessions.value().isEmpty(),
        )

        FocusTimerManager.stopEvent.tryEmit(
            FocusTimer.StopInfo(elapsedFocusSeconds = 120, wasRestPhase = false, discard = true)
        )
        idle()
        assertTrue("discarding completes nothing", !isTaskCompleted(task.id))
        assertTrue("discarding logs no session", container.focusRepository.allSessions.value().isEmpty())
    }

    @Test
    fun sessionStoppedBeforeAFocusPhaseFinished_isLoggedButCompletesNothing() {
        val task = TaskEntity(id = "task-3", title = "Read a chapter", createdAt = now)
        drive { container.taskRepository.insertTask(task) }
        startSession(FocusTargetSelection.of(FocusTargetType.TASK, task.id, task.title))

        FocusTimerManager.stopEvent.tryEmit(
            FocusTimer.StopInfo(elapsedFocusSeconds = 120, wasRestPhase = false, discard = false)
        )
        idle()
        assertTrue(
            "the two minutes are logged",
            container.focusRepository.allSessions.value().singleOrNull()?.totalSecondsFocused == 120,
        )
        idle()
        assertTrue("no focus phase finished: the task stays open", !isTaskCompleted(task.id))
    }

    @Test
    fun sessionIsLoggedWithTheTimersStartAndEnd_acrossMidnight() {
        startSession(null)
        val startedAt = Instant.parse("2026-10-20T23:00:00Z")
        val endedAt = Instant.parse("2026-10-21T02:00:00Z")

        FocusTimerManager.stopEvent.tryEmit(
            FocusTimer.StopInfo(
                elapsedFocusSeconds = 3 * 3600,
                wasRestPhase = false,
                discard = false,
                startedAt = startedAt,
                endedAt = endedAt,
            )
        )
        idle()
        assertTrue(
            "the session keeps the timer's own start and end",
            container.focusRepository.allSessions.value().singleOrNull()
            ?.let { it.startTime == startedAt && it.endTime == endedAt } == true,
        )
    }

    @Test
    fun deletedTargetsClear_andARenamedTagShowsItsNewName() {
        val task = TaskEntity(id = "task-gone", title = "Gone soon", createdAt = now)
        val tag = TagEntity("tag-gone", "Gone too", 0)
        drive {
            container.taskRepository.insertTask(task)
            container.tagRepository.getOrCreateTag(tag)
        }
        idle()
        focusViewModel.setSelectedTarget(FocusTargetSelection.of(FocusTargetType.TASK, task.id, task.title))
        idle()
        assertEquals(task.id, focusViewModel.selectedTarget.value?.id)

        drive { container.taskRepository.deleteTask(task) }
        idle()
        assertTrue("a deleted task is no longer the target", focusViewModel.selectedTarget.value == null)

        focusViewModel.setSelectedTarget(FocusTargetSelection.tag(tag))
        drive { container.tagRepository.updateTag(tag.copy(name = "Renamed")) }
        idle()
        assertTrue("a renamed tag updates", focusViewModel.selectedTarget.value?.label == "Renamed")

        drive { container.tagRepository.deleteTag(tag) }
        idle()
        assertTrue("a deleted tag is no longer the target", focusViewModel.selectedTarget.value == null)
    }

    @Test
    fun itemSession_copiesTheItemsTags_andKeepsThemWhenTheItemIsRetaggedOrTheSessionEdited() {
        val task = TaskEntity(id = "task-tags", title = "Standup", createdAt = now)
        val work = TagEntity("work", "Work", 0)
        val meeting = TagEntity("meeting", "Meeting", 0)
        drive {
            container.taskRepository.insertTask(task)
            container.tagRepository.getOrCreateTag(work)
            container.tagRepository.getOrCreateTag(meeting)
            container.tagRepository.setItemTags(TaggedItemType.TASK, task.id, setOf(work.id, meeting.id))
        }
        val target = FocusTargetSelection.of(FocusTargetType.TASK, task.id, task.title)
        startSession(target)
        logTwoMinutes()

        val session = awaitSingleSession()
        idle()
        assertTrue("the session has both tags", sessionTagIds(session.id) == setOf(work.id, meeting.id))
        assertEquals("Standup", session.displayName(emptyList()))

        drive { container.tagRepository.setItemTags(TaggedItemType.TASK, task.id, emptySet()) }
        focusViewModel.updateSession(session, mode, session.startTime, session.endTime!!, target)
        idle()
        assertEquals(setOf(work.id, meeting.id), sessionTagIds(session.id))
    }

    @Test
    fun sessionWithNothingSelected_isLoggedUntagged() {
        startSession(null)
        logTwoMinutes()

        val session = awaitSingleSession()
        assertNull(session.targetType)
        assertNull(session.targetId)
        idle()
        assertEquals(emptySet<String>(), sessionTagIds(session.id))
    }

    @Test
    fun tagSession_isStoredAsThatTagAlone_andEditsBackToIt() {
        val work = TagEntity("work", "Work", 0)
        drive { container.tagRepository.getOrCreateTag(work) }
        idle()
        startSession(FocusTargetSelection.tag(work))
        logTwoMinutes()

        val session = awaitSingleSession()
        idle()
        assertTrue(sessionTagIds(session.id) == setOf(work.id))
        assertNull(session.targetType)
        assertNull("a tag lives in session_tags only", session.targetId)
        assertNull(session.targetLabel)
        assertEquals("Work", session.displayName(listOf(work)))
        assertEquals(FocusTargetSelection.tag(work), FocusTargetSelection.fromSession(session, listOf(work)))
        assertNull(FocusTargetSelection.fromSession(session, emptyList()))
    }

    @Test
    fun retargetingALoggedSession_replacesItsTags() {
        val work = TagEntity("work", "Work", 0)
        val uni = TagEntity("uni", "University", 0)
        val habit = HabitEntity(id = "habit-1", name = "Read", colorValue = 0, iconCodePoint = 0, frequency = HabitFrequency.DAILY, createdAt = now)
        drive {
            container.tagRepository.getOrCreateTag(work)
            container.tagRepository.getOrCreateTag(uni)
            container.habitRepository.insertHabit(habit)
            container.tagRepository.setItemTags(TaggedItemType.HABIT, habit.id, setOf(uni.id))
        }
        idle()
        startSession(FocusTargetSelection.tag(work))
        logTwoMinutes()
        val session = awaitSingleSession()
        idle()
        assertTrue(sessionTagIds(session.id) == setOf(work.id))

        val end = session.endTime!!
        focusViewModel.updateSession(session, mode, session.startTime, end, FocusTargetSelection.of(FocusTargetType.HABIT, habit.id, habit.name))
        idle()
        assertTrue("the new item's tags replace them", sessionTagIds(session.id) == setOf(uni.id))

        focusViewModel.updateSession(session, mode, session.startTime, end, null)
        idle()
        assertTrue("no target means untagged", sessionTagIds(session.id).isEmpty())
    }

    @Test
    fun loggingFocusForACompletedTask_copiesItsTags() {
        val task = TaskEntity(id = "task-log", title = "Report", createdAt = now)
        val work = TagEntity("work", "Work", 0)
        drive {
            container.taskRepository.insertTask(task)
            container.tagRepository.getOrCreateTag(work)
            container.tagRepository.setItemTags(TaggedItemType.TASK, task.id, setOf(work.id))
        }

        focusViewModel.logSessionForTask(mode, now.minusSeconds(600), now, task.id, task.title, note = "")

        val session = awaitSingleSession()
        idle()
        assertTrue("the task's tags are copied", sessionTagIds(session.id) == setOf(work.id))
    }

    @Test
    fun theRunningSessionsMode_cannotBeDeleted() {
        startSession(null)
        var blocker: ModeDeleteBlocker? = null
        focusViewModel.deleteMode(mode) { blocker = it }

        assertEquals(ModeDeleteBlocker.SESSION_RUNNING, blocker)
        idle()
        assertTrue(
            "the mode is kept",
            container.focusRepository.allModes.value().any { it.id == mode.id },
        )
    }

    private fun startSession(target: FocusTargetSelection?) {
        focusViewModel.setSelectedTarget(target)
        assertTrue(focusViewModel.startSession(mode, modePhases, flexibleMinutes = 25, stopwatchLimitSeconds = 0))
    }

    private fun logTwoMinutes() {
        FocusTimerManager.stopEvent.tryEmit(
            FocusTimer.StopInfo(elapsedFocusSeconds = 120, wasRestPhase = false, discard = false)
        )
    }

    /** Runs [seconds] of virtual time; [idle] can't while a timer ticks, as its loop never ends. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun advanceSeconds(seconds: Long) {
        appRule.dispatcher.scheduler.advanceTimeBy(seconds * 1000)
        appRule.dispatcher.scheduler.runCurrent()
    }

    private fun awaitSingleSession(): FocusSessionEntity {
        idle()
        assertTrue(
            "the session should be logged",
            container.focusRepository.allSessions.value().size == 1,
        )
        return container.focusRepository.allSessions.value().single()
    }

    private fun sessionTagIds(sessionId: String): Set<String> =
        container.tagRepository.tagsByItem(TaggedItemType.SESSION).value()[sessionId].orEmpty()
            .mapTo(HashSet()) { it.id }

    /** Finishes the first, focus phase; the rest phase after it keeps the session going. */
    private fun finishFocusPhase() {
        FocusTimerManager.phaseCompleteEvent.tryEmit(false to PHASE_MINUTES * 60)
        idle()
    }

    private fun stopSession() {
        FocusTimerManager.stopEvent.tryEmit(
            FocusTimer.StopInfo(elapsedFocusSeconds = 0, wasRestPhase = false, discard = false)
        )
        // The stop is handled asynchronously; let it reset the session before the next one starts.
        idle()
    }

    private fun occurrenceCount(recurringTaskId: String): Int =
        container.recurringTaskRepository.allRecurringTasks.value()
            .single { it.task.id == recurringTaskId }.log.size

    private fun awaitOccurrences(recurringTaskId: String, expected: Int, step: String) {
        idle()
        assertTrue(
            "$step: expected $expected occurrences but was ${occurrenceCount(recurringTaskId)}",
            occurrenceCount(recurringTaskId) == expected,
        )
    }

    private fun isTaskCompleted(id: String): Boolean =
        drive { container.taskRepository.getTaskById(id)!!.isCompleted }

    private companion object {
        const val PHASE_MINUTES = 25
    }
}
