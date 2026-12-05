package io.github.benji377.timety.ui.viewmodel

import android.app.Application
import android.net.Uri
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.data.repository.AccordionKey
import io.github.benji377.timety.data.repository.ThemeMode
import io.github.benji377.timety.testutil.Fixtures
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.TestViewModels
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.get
import io.github.benji377.timety.testutil.idle
import io.github.benji377.timety.testutil.value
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

    private fun <T> stores(expected: T, read: () -> T) {
        idle()
        assertEquals(expected, read())
    }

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

        stores(ThemeMode.DARK) { settings.themePref.flow.value() }
        stores(false) { settings.use24HourFormat.flow.value() }
        stores("dd.MM.yyyy") { settings.dateFormat.flow.value() }
        stores(false) { settings.showHomeGreeting.flow.value() }
        stores(14) { settings.upcomingTasksHorizon.flow.value() }
        stores(48) { settings.recurringAutoSkipHours.flow.value() }
        stores(java.time.Duration.ofHours(48)) { drive { settings.recurringAutoSkipWindow() } }
        stores(false) { settings.askFocusOnTaskComplete.flow.value() }
        stores(true) { settings.askHabitCheckInNote.flow.value() }
        stores(true) { settings.blockScreenCapture.flow.value() }
        stores("https://example.org/api/") { settings.locationApiEndpoint.flow.value() }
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

        stores(true) { settings.autoCompleteFocus.flow.value() }
        stores(90) { settings.dailyFocusTarget.flow.value().minutes }
        stores(false) { 7 in settings.dailyFocusTarget.flow.value().weekdays }
        stores(60) { settings.maxStopwatchMins.flow.value() }
        stores(45) { settings.maxNodeMins.flow.value() }
        stores(true) { settings.keepScreenOnDuringFocus.flow.value() }
        stores(true) { settings.autoDndEnabled.flow.value() }
        stores(true) { settings.autoDndLiftDuringBreaks.flow.value() }
    }

    @Test
    fun moodSettings_timesAndDays() {
        vm.setMoodFrequency(MoodFrequency.SET_TIMES)
        vm.addMoodTime(LocalTime.of(11, 15))
        stores(true) { LocalTime.of(11, 15) in settings.moodSchedule.flow.value().times }

        vm.removeMoodTime(LocalTime.of(11, 15))
        vm.toggleMoodWeekday(3)
        stores(false) { LocalTime.of(11, 15) in settings.moodSchedule.flow.value().times }
        stores(false) { 3 in settings.moodSchedule.flow.value().weekdays }
        stores(MoodFrequency.SET_TIMES) { settings.moodSchedule.flow.value().frequency }
    }

    @Test
    fun formInputsAccordionsAndLanguage_areStored() {
        vm.setTaskInputOn(io.github.benji377.timety.data.model.form.TaskInput.entries.first(), false)
        vm.setHabitInputOn(io.github.benji377.timety.data.model.form.HabitInput.entries.first(), false)
        vm.setAccordionExpanded(AccordionKey.TASKS_DONE, true)
        vm.setAppLocaleCode("de")

        stores(false) { io.github.benji377.timety.data.model.form.TaskInput.entries.first() in settings.taskSkeleton.flow.value().on }
        stores(false) { io.github.benji377.timety.data.model.form.HabitInput.entries.first() in settings.habitSkeleton.flow.value().on }
        stores(true) { settings.accordionExpanded(AccordionKey.TASKS_DONE).flow.value() }
        stores("de") { settings.appLocaleCode.flow.value() }
        assertTrue("the same key gives the same state", vm.accordionExpanded(AccordionKey.HOME_PINNED) === vm.accordionExpanded(AccordionKey.HOME_PINNED))
    }

    @Test
    fun exactAlarmPrompt_asksUntilDeclined() {
        assertTrue(drive { vm.isExactAlarmPromptAllowed() })

        vm.declineExactAlarmPrompt()

        idle()
        assertTrue(!drive { vm.isExactAlarmPromptAllowed() })
    }

    @Test
    fun locationEndpoint_mustBeAReachableHttpUrl() {
        assertFalse(drive { vm.validateLocationApiEndpoint("") })
        assertFalse(drive { vm.validateLocationApiEndpoint("ftp://example.org") })
        assertFalse(drive { vm.validateLocationApiEndpoint("http://127.0.0.1:1") })
    }

    @Test
    fun restore_reportsSuccessForAnExport_andTheErrorForAnythingElse() {
        val task = Fixtures.task(title = "Kept")
        drive { appRule.container.taskRepository.insertTask(task) }
        val file = File(appRule.app.cacheDir, "backup-test.json")
        drive { appRule.container.backupService.exportToUri(Uri.fromFile(file)) }.getOrThrow()
        drive { appRule.container.taskRepository.deleteTask(task) }

        vm.restoreBackup(Uri.fromFile(file))
        idle()
        assertTrue(vm.restoreOutcome.value != null)
        assertEquals(RestoreOutcome.Success, vm.restoreOutcome.value)
        assertEquals("Kept", drive { appRule.container.taskRepository.getTaskById(task.id) }?.title)
        vm.consumeRestoreOutcome()
        assertEquals(null, vm.restoreOutcome.value)

        val junk = File(appRule.app.cacheDir, "junk.json").apply { writeText("not a backup") }
        vm.restoreBackup(Uri.fromFile(junk))
        idle()
        assertTrue(vm.restoreOutcome.value != null)
        val failure = vm.restoreOutcome.value as RestoreOutcome.Failure
        assertTrue(failure.message.isNotBlank() && failure.message.length <= 300)
        file.delete()
        junk.delete()
    }
}
