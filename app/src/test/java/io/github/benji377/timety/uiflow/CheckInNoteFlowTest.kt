package io.github.benji377.timety.uiflow

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.ComposeUiTestConfig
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
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.focus.FocusModeEntity
import io.github.benji377.timety.data.model.focus.FocusModeType
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.testutil.CurrentTestDispatcher
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.TestViewModels
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.get
import io.github.benji377.timety.testutil.value
import io.github.benji377.timety.ui.components.common.LocalSnackbars
import io.github.benji377.timety.ui.components.common.rememberSnackbars
import io.github.benji377.timety.ui.components.focus.EditSessionDialog
import io.github.benji377.timety.ui.screens.habit.HabitListScreen
import io.github.benji377.timety.ui.theme.TimetyTheme
import io.github.benji377.timety.ui.utils.LocalClock
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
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
    private val appRule = TestApplicationRule()
    private val compose = createComposeRule(ComposeUiTestConfig(effectContext = appRule.dispatcher))

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(appRule).around(compose)

    private val context: Context get() = appRule.app
    private val container get() = appRule.container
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
        viewModels = TestViewModels(appRule.app as Application, container)
        drive { container.habitRepository.insertHabit(habit) }
    }

    @After
    fun tearDown() {
        viewModels.clear()
    }

    private fun str(resId: Int, vararg args: Any) = context.getString(resId, *args)
    private fun completions() = container.habitRepository.getCompletionsForHabit(habit.id).value()

    private fun exists(text: String) =
        compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun askForNote(ask: Boolean) = drive { container.settingsRepository.saveAskHabitCheckInNote(ask) }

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
        // Once a screen is up, the test dispatcher idles through Compose; before, there is nothing to wait for.
        SideEffect { CurrentTestDispatcher.idler = compose::waitForIdle }
        TimetyTheme(darkTheme = false) {
            CompositionLocalProvider(
                LocalSnackbars provides rememberSnackbars(),
                LocalClock provides container.clock,
                content = content,
            )
        }
    }

    private fun checkIn() {
        compose.onNodeWithContentDescription(habit.name).performClick()
        assertTrue(completions().isNotEmpty())
    }

    private fun typeInDialog(text: String) {
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextReplacement(text)
    }

    @Test
    fun withThePromptOff_aCheckInAsksNothing() {
        askForNote(false)
        showHabits()

        checkIn()

        assertFalse(exists(str(R.string.habitCheckInNoteTitle, habit.name)))
        assertEquals("", completions().single().note)
    }

    @Test
    fun withThePromptOn_aCheckInAsksForANote_andSavesIt() {
        askForNote(true)
        showHabits()

        checkIn()
        assertTrue(exists(str(R.string.habitCheckInNoteTitle, habit.name)))
        typeInDialog("Outdoor, to the lake")
        compose.onNodeWithText(str(R.string.commonLabelSave)).performClick()

        assertEquals("Outdoor, to the lake", completions().single().note)
        assertFalse(exists(str(R.string.habitCheckInNoteTitle, habit.name)))
    }

    @Test
    fun skippingThePrompt_keepsTheCheckIn_withoutANote() {
        askForNote(true)
        showHabits()

        checkIn()
        assertTrue(exists(str(R.string.habitCheckInNoteTitle, habit.name)))
        typeInDialog("Not saved")
        compose.onNodeWithText(str(R.string.habitCheckInNoteSkip)).performClick()

        assertFalse(exists(str(R.string.habitCheckInNoteTitle, habit.name)))
        assertEquals("", completions().single().note)
    }

    @Test
    fun uncheckingNeverAsks() {
        drive {
            container.habitRepository.insertCompletion(HabitCompletionEntity(habitId = habit.id, completionDate = container.clock.instant()))
        }
        askForNote(true)
        showHabits()
        // A habit done today sits in the collapsed Done section.
        compose.onNodeWithText("${str(R.string.taskListSectionDone)} (1)").performClick()
        compose.onNodeWithContentDescription(habit.name).performClick()
        assertTrue(completions().isEmpty())

        assertFalse(exists(str(R.string.habitCheckInNoteTitle, habit.name)))
    }

    @Test
    fun theHistory_showsANote_andAddsOneToACheckInWithout() {
        val yesterday = container.clock.instant().minus(1, ChronoUnit.DAYS)
        drive {
            container.habitRepository.insertCompletion(
                HabitCompletionEntity(habitId = habit.id, completionDate = yesterday, note = "Indoor trainer")
            )
            container.habitRepository.insertCompletion(
                HabitCompletionEntity(habitId = habit.id, completionDate = yesterday.minus(1, ChronoUnit.DAYS))
            )
        }
        showHabits()
        compose.onNodeWithContentDescription(str(R.string.habitMarkPastCompletionTooltip)).performClick()
        assertTrue(exists("Indoor trainer"))

        compose.onNodeWithContentDescription(str(R.string.habitHistoryAddNote)).performClick()
        typeInDialog("Hill loop")
        compose.onNodeWithText(str(R.string.commonLabelSave)).performClick()

        assertEquals(setOf("Indoor trainer", "Hill loop"), completions().map { it.note }.toSet())
        assertTrue(exists("Hill loop"))
    }

    @Test
    fun theSessionEditor_showsTheNote_andSavesAnEditedOne() {
        val mode = FocusModeEntity("mode-1", "Deep work", FocusModeType.CUSTOM)
        val now = container.clock.instant().truncatedTo(ChronoUnit.MINUTES)
        val session = FocusSessionEntity(
            id = "session-1",
            modeId = mode.id,
            startTime = now.minusSeconds(1500),
            endTime = now,
            totalSecondsFocused = 1500,
            isCompleted = true,
            note = "Read two papers",
        )
        drive {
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

        // The editor's other fields are read-only pickers; pick the note by its text.
        compose.onNode(hasSetTextAction() and hasText("Read two papers")).performTextReplacement("Read three papers")
        compose.onNodeWithText(str(R.string.commonLabelSave)).performClick()

        assertEquals("Read three papers", container.focusRepository.allSessions.value().single().note)
    }
}
