package io.github.benji377.timety.uiflow

import android.app.Application
import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.focus.FocusModeEntity
import io.github.benji377.timety.data.model.focus.FocusModeType
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.testutil.TestAppContainer
import io.github.benji377.timety.testutil.TestViewModels
import io.github.benji377.timety.testutil.get
import io.github.benji377.timety.testutil.value
import io.github.benji377.timety.ui.components.focus.EditSessionDialog
import io.github.benji377.timety.ui.screens.habit.HabitListScreen
import io.github.benji377.timety.ui.theme.LocalSnackbarHostState
import io.github.benji377.timety.ui.theme.TimetyTheme
import io.github.benji377.timety.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * Notes in the real screens (#293): the opt-in pop-up after a check-in tap, adding a note later
 * from the habit's history, and the note field of the session editor.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w412dp-h2000dp-xxhdpi")
class CheckInNoteFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var container: TestAppContainer
    private lateinit var viewModels: TestViewModels

    private val habit = HabitEntity(
        id = "bike",
        name = "Bike ride",
        frequency = HabitFrequency.DAILY,
        createdAt = Instant.EPOCH,
        colorValue = 0,
    )

    @Before
    fun setUp() {
        container = TestAppContainer(context)
        viewModels = TestViewModels(context.applicationContext as Application, container)
        runBlocking { container.habitRepository.insertHabit(habit) }
    }

    @After
    fun tearDown() {
        // The settings store is shared by every test in this JVM.
        runBlocking { container.settingsRepository.saveAskHabitCheckInNote(false) }
        viewModels.clear()
        container.close()
    }

    private fun str(resId: Int, vararg args: Any) = context.getString(resId, *args)
    private fun completions() = container.habitRepository.getCompletionsForHabit(habit.id).value()

    private fun exists(text: String) =
        compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /**
     * Waits for a database condition. Unlike [waitUntil][androidx.compose.ui.test.ComposeUiTest.waitUntil],
     * this idles the main looper between checks, so the view model's write can finish.
     */
    private fun awaitDb(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + TIMEOUT
        while (true) {
            compose.waitForIdle()
            if (condition()) return
            check(System.currentTimeMillis() < end) { "condition not met within $TIMEOUT ms" }
            Thread.sleep(POLL_MS)
        }
    }

    /**
     * Sets the prompt and waits until the shown screen's view model has it. Written off the main
     * thread: the screen's own settings writes (an accordion opening) run there, and blocking it
     * would wedge the store.
     */
    private fun askForNote(ask: Boolean) {
        val write = CoroutineScope(Dispatchers.IO).launch { container.settingsRepository.saveAskHabitCheckInNote(ask) }
        val settings = viewModels.get<SettingsViewModel>()
        awaitDb { write.isCompleted && settings.askHabitCheckInNote.value == ask }
    }

    private fun showHabits() = compose.setContent {
        AppFrame {
            HabitListScreen(
                viewModel = viewModels.get(),
                settingsViewModel = viewModels.get(),
                onNavigateToHabitDetail = {},
                tagViewModel = viewModels.get(),
            )
        }
    }

    @Composable
    private fun AppFrame(content: @Composable () -> Unit) {
        TimetyTheme(darkTheme = false) {
            CompositionLocalProvider(LocalSnackbarHostState provides remember { SnackbarHostState() }, content = content)
        }
    }

    private fun checkIn() {
        compose.waitUntil(TIMEOUT) { exists(habit.name) }
        compose.onNodeWithContentDescription(habit.name).performClick()
        awaitDb { completions().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun typeInDialog(text: String) {
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement(text)
    }

    @Test
    fun withThePromptOff_aCheckInAsksNothing() {
        showHabits()
        askForNote(false)

        checkIn()

        assertFalse(exists(str(R.string.habitCheckInNoteTitle, habit.name)))
        assertEquals("", completions().single().note)
    }

    @Test
    fun withThePromptOn_aCheckInAsksForANote_andSavesIt() {
        showHabits()
        askForNote(true)

        checkIn()
        compose.waitUntil(TIMEOUT) { exists(str(R.string.habitCheckInNoteTitle, habit.name)) }
        typeInDialog("Outdoor, to the lake")
        compose.onNodeWithText(str(R.string.commonLabelSave)).performClick()

        awaitDb { completions().single().note == "Outdoor, to the lake" }
        assertFalse(exists(str(R.string.habitCheckInNoteTitle, habit.name)))
    }

    @Test
    fun skippingThePrompt_keepsTheCheckIn_withoutANote() {
        showHabits()
        askForNote(true)

        checkIn()
        compose.waitUntil(TIMEOUT) { exists(str(R.string.habitCheckInNoteTitle, habit.name)) }
        typeInDialog("Not saved")
        compose.onNodeWithText(str(R.string.habitCheckInNoteSkip)).performClick()
        compose.waitForIdle()

        assertFalse(exists(str(R.string.habitCheckInNoteTitle, habit.name)))
        assertEquals("", completions().single().note)
    }

    @Test
    fun uncheckingNeverAsks() {
        runBlocking {
            container.habitRepository.insertCompletion(HabitCompletionEntity(habitId = habit.id, completionDate = Instant.now()))
        }
        showHabits()
        // A habit done today sits in the collapsed Done section.
        compose.waitUntil(TIMEOUT) { exists("${str(R.string.taskListSectionDone)} (1)") }
        compose.onNodeWithText("${str(R.string.taskListSectionDone)} (1)").performClick()
        askForNote(true)

        compose.waitUntil(TIMEOUT) { exists(habit.name) }
        compose.onNodeWithContentDescription(habit.name).performClick()
        awaitDb { completions().isEmpty() }
        compose.waitForIdle()

        assertFalse(exists(str(R.string.habitCheckInNoteTitle, habit.name)))
    }

    @Test
    fun theHistory_showsANote_andAddsOneToACheckInWithout() {
        val yesterday = Instant.now().minus(1, ChronoUnit.DAYS)
        runBlocking {
            container.habitRepository.insertCompletion(
                HabitCompletionEntity(habitId = habit.id, completionDate = yesterday, note = "Indoor trainer")
            )
            container.habitRepository.insertCompletion(
                HabitCompletionEntity(habitId = habit.id, completionDate = yesterday.minus(1, ChronoUnit.DAYS))
            )
        }
        showHabits()
        compose.waitUntil(TIMEOUT) { exists(habit.name) }
        compose.onNodeWithContentDescription(str(R.string.habitMarkPastCompletionTooltip)).performClick()
        compose.waitUntil(TIMEOUT) { exists("Indoor trainer") }

        compose.onNodeWithContentDescription(str(R.string.habitHistoryAddNote)).performClick()
        compose.waitUntil(TIMEOUT) { exists(str(R.string.habitHistoryAddNote)) }
        typeInDialog("Hill loop")
        compose.onNodeWithText(str(R.string.commonLabelSave)).performClick()

        awaitDb { completions().map { it.note }.toSet() == setOf("Indoor trainer", "Hill loop") }
        compose.waitUntil(TIMEOUT) { exists("Hill loop") }
    }

    @Test
    fun theSessionEditor_showsTheNote_andSavesAnEditedOne() {
        val mode = FocusModeEntity("mode-1", "Deep work", FocusModeType.CUSTOM)
        val now = Instant.now().truncatedTo(ChronoUnit.MINUTES)
        val session = FocusSessionEntity(
            id = "session-1",
            modeId = mode.id,
            startTime = now.minusSeconds(1500),
            endTime = now,
            totalSecondsFocused = 1500,
            isCompleted = true,
            note = "Read two papers",
        )
        runBlocking {
            container.focusRepository.insertModeWithPhases(mode, emptyList())
            container.focusRepository.insertSession(session)
        }
        compose.setContent {
            AppFrame {
                EditSessionDialog(
                    session = session,
                    focusViewModel = viewModels.get(),
                    onDismiss = {},
                    tagViewModel = viewModels.get(),
                )
            }
        }
        compose.waitUntil(TIMEOUT) { exists("Read two papers") }

        // The editor's other fields are read-only pickers; pick the note by its text.
        compose.onNode(hasSetTextAction() and hasText("Read two papers")).performTextReplacement("Read three papers")
        compose.onNodeWithText(str(R.string.commonLabelSave)).performClick()

        awaitDb { container.focusRepository.allSessions.value().single().note == "Read three papers" }
    }

    private companion object {
        const val TIMEOUT = 5_000L
        const val POLL_MS = 50L
    }
}
