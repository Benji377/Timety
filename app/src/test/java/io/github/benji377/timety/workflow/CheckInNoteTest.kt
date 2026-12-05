package io.github.benji377.timety.workflow

import android.app.Application
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.data.model.focus.FocusModeEntity
import io.github.benji377.timety.data.model.focus.FocusModeType
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.data.repository.CheckInChange
import io.github.benji377.timety.testutil.TestViewModels
import io.github.benji377.timety.testutil.get
import io.github.benji377.timety.testutil.value
import io.github.benji377.timety.ui.viewmodel.FocusViewModel
import io.github.benji377.timety.ui.viewmodel.HabitViewModel
import kotlinx.coroutines.flow.first
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.idle
import io.github.benji377.timety.testutil.TestApplicationRule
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
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Notes on habit check-ins and focus sessions (#293), below the UI. */
@RunWith(AndroidJUnit4::class)
class CheckInNoteTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule
    val appRule = TestApplicationRule()
    private val clock get() = appRule.container.clock

    private val container get() = appRule.container
    private lateinit var viewModels: TestViewModels

    private val habit = HabitEntity(
        id = "bike",
        name = "Bike ride",
        frequency = HabitFrequency.DAILY,
        timesPerDay = 2,
        createdAt = Instant.EPOCH,
        colorValue = 0,
    )
    private val mode = FocusModeEntity("mode-1", "Deep work", FocusModeType.CUSTOM)

    // Mid-day, so the taps a minute apart never cross midnight.
    private val noon by lazy { LocalDate.now(clock).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant() }
    private val now: Instant by lazy { clock.instant().truncatedTo(ChronoUnit.MINUTES) }

    @Before
    fun setUp() {
        viewModels = TestViewModels(context.applicationContext as Application, container)
        drive {
            container.habitRepository.insertHabit(habit)
            container.focusRepository.insertModeWithPhases(mode, emptyList())
        }
    }

    @After
    fun tearDown() {
        // The settings store is shared by every test in this JVM.
        drive { container.settingsRepository.saveAskHabitCheckInNote(false) }
        viewModels.clear()
    }

    private fun completions() = container.habitRepository.getCompletionsForHabit(habit.id).value()
    private fun sessions() = container.focusRepository.allSessions.value()

    private fun tap(seconds: Long) = drive {
        container.habitRepository.tapCheckIn(habit.id, noon.plusSeconds(seconds))!!
    }

    @Test
    fun aNewCheckIn_hasNoNote_andSettingOneTrimsIt_whileBlankClearsIt() = drive {
        val added = tap(0)
        assertEquals("", added.completion.note)

        container.habitRepository.setCompletionNote(added.completion.id, "  Outdoor, to the lake \n")
        assertEquals("Outdoor, to the lake", completions().single().note)

        container.habitRepository.setCompletionNote(added.completion.id, "   ")
        assertEquals("", completions().single().note)
    }

    @Test
    fun aNoteStaysOnItsOwnCheckIn() = drive {
        val first = tap(0)
        tap(60)
        container.habitRepository.setCompletionNote(first.completion.id, "Morning")

        assertEquals(listOf("Morning", ""), completions().sortedBy { it.completionDate }.map { it.note })
    }

    @Test
    fun undoingTheRemovalOfANotedCheckIn_bringsItsNoteBack() = drive {
        val added = tap(0)
        container.habitRepository.setCompletionNote(added.completion.id, "Indoor trainer")
        tap(60)

        // At the target, a tap removes the latest check-in; delete the noted one directly instead.
        val noted = completions().single { it.note.isNotEmpty() }
        container.habitRepository.deleteCompletion(noted)
        container.habitRepository.undoCheckIn(CheckInChange.Removed(noted, 1))

        assertEquals("Indoor trainer", completions().single { it.id == noted.id }.note)
    }

    @Test
    fun thePendingNote_isHeldUntilCleared() {
        val viewModel = viewModels.get<HabitViewModel>()
        val change = tap(0)
        assertNull(viewModel.pendingNote.value)

        viewModel.askForNote(habit, change)
        assertEquals(habit, viewModel.pendingNote.value?.habit)
        assertEquals(change, viewModel.pendingNote.value?.change)

        viewModel.clearPendingNote()
        assertNull(viewModel.pendingNote.value)
    }

    @Test
    fun aLoggedPastSession_keepsItsTrimmedNote() {
        val focusViewModel = viewModels.get<FocusViewModel>()
        focusViewModel.logPastSession(mode, now.minusSeconds(1500), now, null, " Chapter 3 draft ")

        idle()
        assertTrue(sessions().size == 1)
        assertEquals("Chapter 3 draft", sessions().single().note)
    }

    @Test
    fun editingASession_changesItsNote_onlyWhenANoteIsGiven() {
        val session = FocusSessionEntity(
            id = "session-1",
            modeId = mode.id,
            startTime = now.minusSeconds(1500),
            endTime = now,
            totalSecondsFocused = 1500,
            isCompleted = true,
            note = "Read two papers",
        )
        drive { container.focusRepository.insertSession(session) }
        val focusViewModel = viewModels.get<FocusViewModel>()

        focusViewModel.updateSession(session, mode, session.startTime, now.plusSeconds(300), null)
        idle()
        assertTrue(sessions().single().endTime == now.plusSeconds(300))
        assertEquals("Read two papers", sessions().single().note)

        focusViewModel.updateSession(sessions().single(), mode, session.startTime, now.plusSeconds(300), null, "")
        idle()
        assertTrue(sessions().single().note.isEmpty())
    }

    @Test
    fun theNotePrompt_isOffByDefault_andComesWithABackup() = drive {
        val settings = container.settingsRepository
        assertFalse(settings.askHabitCheckInNoteFlow.first())

        settings.saveAskHabitCheckInNote(true)
        val exported = settings.exportAll()
        assertEquals(true, exported["askHabitCheckInNote"])

        settings.restoreAll(emptyMap())
        assertFalse("not in the backup, so back to its default", settings.askHabitCheckInNoteFlow.first())
        settings.restoreAll(exported)
        assertTrue(settings.askHabitCheckInNoteFlow.first())
    }
}
