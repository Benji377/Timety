package io.github.benji377.timety.ui.viewmodel

import android.app.Application
import android.net.Uri
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.data.repository.AccordionKey
import io.github.benji377.timety.data.repository.ThemeMode
import io.github.benji377.timety.testutil.Fixtures
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.TestViewModels
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.testutil.get
import io.github.benji377.timety.testutil.value
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.LocalTime

/** Every Settings control stores what the user picked, and the backup restore reports its outcome. */
@RunWith(RobolectricTestRunner::class)
class SettingsViewModelTest {
    @get:Rule
    val appRule = TestApplicationRule()

    private val settings get() = appRule.container.settingsRepository
    private lateinit var viewModels: TestViewModels
    private val vm get() = viewModels.get<SettingsViewModel>()

    @Before
    fun setUp() {
        viewModels = TestViewModels(appRule.app as Application, appRule.container)
    }

    @After
    fun tearDown() = viewModels.clear()

    private fun <T> stores(expected: T, read: () -> T) =
        assertTrue("expected $expected, got ${read()}", awaitTrue { read() == expected })

    @Test
    fun generalAndTaskSettings_areStored() {
        vm.setThemePref(ThemeMode.DARK)
        vm.setUse24HourFormat(false)
        vm.setDateFormat("dd.MM.yyyy")
        vm.setShowHomeGreeting(false)
        vm.setUpcomingTasksHorizon(14)
        vm.setRecurringAutoSkipHours(48)
        vm.setAskFocusOnTaskComplete(false)
        vm.setAskHabitCheckInNote(true)
        vm.setBlockScreenCapture(true)
        vm.setLocationApiEndpoint("https://example.org/api/")

        stores(ThemeMode.DARK) { settings.themePrefFlow.value() }
        stores(false) { settings.use24HourFormatFlow.value() }
        stores("dd.MM.yyyy") { settings.dateFormatFlow.value() }
        stores(false) { settings.showHomeGreetingFlow.value() }
        stores(14) { settings.upcomingTasksHorizonFlow.value() }
        stores(48) { settings.recurringAutoSkipHoursFlow.value() }
        stores(java.time.Duration.ofHours(48)) { runBlocking { settings.recurringAutoSkipWindow() } }
        stores(false) { settings.askFocusOnTaskCompleteFlow.value() }
        stores(true) { settings.askHabitCheckInNoteFlow.value() }
        stores(true) { settings.blockScreenCaptureFlow.value() }
        stores("https://example.org/api/") { settings.locationApiEndpointFlow.value() }
    }

    @Test
    fun focusSettings_areStored() {
        vm.setAutoCompleteFocus(true)
        vm.setDailyGoalMins(90)
        vm.toggleDailyGoalWeekday(7)
        vm.setMaxStopwatchMins(60)
        vm.setMaxNodeMins(45)
        vm.setKeepScreenOnDuringFocus(true)
        vm.setAutoDndEnabled(true)
        vm.setAutoDndLiftDuringBreaks(true)

        stores(true) { settings.autoCompleteFocusFlow.value() }
        stores(90) { settings.dailyFocusTargetFlow.value().minutes }
        stores(false) { 7 in settings.dailyFocusTargetFlow.value().weekdays }
        stores(60) { settings.maxStopwatchMinsFlow.value() }
        stores(45) { settings.maxNodeMinsFlow.value() }
        stores(true) { settings.keepScreenOnDuringFocusFlow.value() }
        stores(true) { settings.autoDndEnabledFlow.value() }
        stores(true) { settings.autoDndLiftDuringBreaksFlow.value() }
    }

    @Test
    fun moodSettings_timesAndDays() {
        vm.setMoodFrequency(MoodFrequency.SET_TIMES)
        vm.addMoodTime(LocalTime.of(11, 15))
        stores(true) { LocalTime.of(11, 15) in settings.moodScheduleFlow.value().times }

        vm.removeMoodTime(LocalTime.of(11, 15))
        vm.toggleMoodWeekday(3)
        stores(false) { LocalTime.of(11, 15) in settings.moodScheduleFlow.value().times }
        stores(false) { 3 in settings.moodScheduleFlow.value().weekdays }
        stores(MoodFrequency.SET_TIMES) { settings.moodScheduleFlow.value().frequency }
    }

    @Test
    fun formInputsAccordionsAndLanguage_areStored() {
        vm.setTaskInputOn(io.github.benji377.timety.data.model.form.TaskInput.entries.first(), false)
        vm.setHabitInputOn(io.github.benji377.timety.data.model.form.HabitInput.entries.first(), false)
        vm.setAccordionExpanded(AccordionKey.TASKS_DONE, true)
        vm.setAppLocaleCode("de")

        stores(false) { io.github.benji377.timety.data.model.form.TaskInput.entries.first() in settings.taskSkeletonFlow.value().on }
        stores(false) { io.github.benji377.timety.data.model.form.HabitInput.entries.first() in settings.habitSkeletonFlow.value().on }
        stores(true) { settings.accordionExpandedFlow(AccordionKey.TASKS_DONE).value() }
        stores("de") { settings.appLocaleCodeFlow.value() }
        assertTrue("the same key gives the same state", vm.accordionExpanded(AccordionKey.HOME_PINNED) === vm.accordionExpanded(AccordionKey.HOME_PINNED))
    }

    @Test
    fun exactAlarmPrompt_asksUntilDeclined() {
        assertTrue(runBlocking { vm.isExactAlarmPromptAllowed() })

        vm.declineExactAlarmPrompt()

        assertTrue(awaitTrue { !runBlocking { vm.isExactAlarmPromptAllowed() } })
    }

    @Test
    fun locationEndpoint_mustBeAReachableHttpUrl() {
        assertFalse(runBlocking { vm.validateLocationApiEndpoint("") })
        assertFalse(runBlocking { vm.validateLocationApiEndpoint("ftp://example.org") })
        assertFalse(runBlocking { vm.validateLocationApiEndpoint("http://127.0.0.1:1") })
    }

    @Test
    fun restore_reportsSuccessForAnExport_andTheErrorForAnythingElse() {
        val task = Fixtures.task(title = "Kept")
        runBlocking { appRule.container.taskRepository.insertTask(task) }
        val file = File(appRule.app.cacheDir, "backup-test.json")
        runBlocking { appRule.container.backupService.exportToUri(Uri.fromFile(file)) }.getOrThrow()
        runBlocking { appRule.container.taskRepository.deleteTask(task) }

        vm.restoreBackup(Uri.fromFile(file))
        assertTrue(awaitTrue { vm.restoreOutcome.value != null })
        assertEquals(RestoreOutcome.Success, vm.restoreOutcome.value)
        assertEquals("Kept", runBlocking { appRule.container.taskRepository.getTaskById(task.id) }?.title)
        vm.consumeRestoreOutcome()
        assertEquals(null, vm.restoreOutcome.value)

        val junk = File(appRule.app.cacheDir, "junk.json").apply { writeText("not a backup") }
        vm.restoreBackup(Uri.fromFile(junk))
        assertTrue(awaitTrue { vm.restoreOutcome.value != null })
        val failure = vm.restoreOutcome.value as RestoreOutcome.Failure
        assertTrue(failure.message.isNotBlank() && failure.message.length <= 300)
        file.delete()
        junk.delete()
    }
}
