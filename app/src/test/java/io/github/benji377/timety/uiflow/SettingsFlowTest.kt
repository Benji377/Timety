package io.github.benji377.timety.uiflow

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.onNodeWithText
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.sweep.SweepTest
import io.github.benji377.timety.testutil.confirm
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.setSlider
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.ui.screens.settings.SettingsPage
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.reminder.MoodSchedule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Settings where they show: formats on the task cards, the greeting, the upcoming window and the
 * daily focus target on Home, the Focus badge that opens its page, and the mood times.
 */
class SettingsFlowTest : SweepTest() {
    private val settings get() = container.settingsRepository
    private val zone = ZoneId.systemDefault()
    private val today get() = LocalDate.now(container.clock)

    private fun <T> stored(flow: Flow<T>): T = drive { flow.first() }

    private fun openPage(page: SettingsPage) {
        openTab(BottomNavItem.Settings)
        tap(str(page.summaryRes))
    }

    /** A task due tomorrow at 18:30 and one in five days. */
    private fun seedTasks() = drive {
        val now = container.clock.instant()
        container.taskRepository.insertTask(
            TaskEntity(id = "soon", title = SOON, dueAt = today.plusDays(1).atTime(18, 30).atZone(zone).toInstant(), createdAt = now),
        )
        container.taskRepository.insertTask(
            TaskEntity(id = "later", title = LATER, dueAt = today.plusDays(5).atTime(9, 0).atZone(zone).toInstant(), createdAt = now),
        )
    }

    @Test
    fun formatsShowOnTheCards_andTheGreetingSwitchHidesTheName() {
        seedTasks()
        val use24Before = stored(settings.use24HourFormat.flow)
        launch(seed = false)
        expect(DEFAULT_NAME, "Home greets the user by name", substring = true)

        openPage(SettingsPage.GENERAL)
        tap(str(R.string.settingsLabelTimeFormat))
        tap(str(R.string.settingsLabelDateFormat))
        tap(str(R.string.settingsLabelDateFormatSystemDotDMY))
        tap(str(R.string.settingsLabelShowGreeting))
        assertEquals("dd.MM.yyyy", stored(settings.dateFormat.flow))
        assertFalse(stored(settings.showHomeGreeting.flow))
        // Leaving and coming back shows the stored value, not a reset default.
        pressBack()
        tap(str(SettingsPage.GENERAL.summaryRes))
        compose.onNodeWithText(str(R.string.settingsLabelShowGreeting)).assertIsOff()
        pressBack()

        openTab(BottomNavItem.Tasks)
        expect(AppDateFormatUtils.formatDate(today.plusDays(1), "dd.MM.yyyy"), "the card uses the new date format", substring = true)
        expect(AppDateFormatUtils.formatTime(LocalTime.of(18, 30), !use24Before), "and the other time format", substring = true)

        openTab(BottomNavItem.Home)
        expect(str(R.string.homeFocusToday).uppercase(), "Home is open")
        assertFalse("the greeting is switched off", exists(DEFAULT_NAME, substring = true))
    }

    @Test
    fun theUpcomingWindowAndTheDailyFocusTarget_applyOnHome_andTheBadgeOpensItsPage() {
        seedTasks()
        launch(seed = false)
        tap(str(R.string.homeSectionTasksUpcoming, 2))
        expect(LATER, "within the default week, a task in five days is upcoming")

        openPage(SettingsPage.TASKS)
        tap(str(R.string.settingsLabelUpcomingTask))
        setSlider(3f)
        confirm()
        assertEquals(3, stored(settings.upcomingTasksHorizon.flow))
        pressBack()
        openTab(BottomNavItem.Home)
        // The section stays open from before.
        expect(str(R.string.homeSectionTasksUpcoming, 1))
        expect(SOON)
        assertFalse("with three days, it's no longer upcoming", exists(LATER))

        expect(str(R.string.homeFocusToday).uppercase(), "a new install has a daily target")
        openPage(SettingsPage.FOCUS)
        tap(str(R.string.settingsLabelFocusGoal))
        // The dialog's hour and minute fields.
        typeIntoField(0, "0")
        typeIntoField(1, "0")
        confirm()
        assertEquals(0, stored(settings.dailyFocusTarget.flow).minutes)
        pressBack()
        openTab(BottomNavItem.Home)
        expectGone(str(R.string.homeFocusToday).uppercase())

        openPage(SettingsPage.FOCUS)
        tap(str(R.string.settingsLabelFocusGoal))
        typeIntoField(0, "1")
        typeIntoField(1, "15")
        confirm()
        pressBack()
        openTab(BottomNavItem.Home)
        expect(str(R.string.homeFocusToday).uppercase(), "switched on again, it's back")
        expect("0 / 75 m", "with the new target", substring = true)

        openTab(BottomNavItem.Focus)
        tap("/ 75 m", substring = true)
        expect(str(R.string.settingsLabelFocusGoal), "the badge opens the Focus page")
        pressBack()
        expect("/ 75 m", "back returns to the Focus screen, not the settings landing page", substring = true)
    }

    @Test
    fun moodPage_editsTimesAndWeekdays_butKeepsTheLastOfEach() {
        launch(seed = false)
        openPage(SettingsPage.MOOD)
        tap(str(R.string.settingsMoodEndOfDay))
        tap(str(R.string.settingsMoodSetTimes))
        val use24HourFormat = stored(settings.use24HourFormat.flow)
        val labels = listOf(9, 13, 17).map { AppDateFormatUtils.formatTime(LocalTime.of(it, 0), use24HourFormat) }
        expect(labels.last())
        tap(labels[0])
        tap(labels[1])
        assertEquals(listOf(LocalTime.of(17, 0)), mood().times)

        drive {
            settings.removeMoodTime(17 * 60)
            (1..7).forEach { settings.toggleMoodWeekday(it) }
        }
        assertEquals("the last time stays", listOf(LocalTime.of(17, 0)), mood().times)
        assertEquals("the last weekday stays", setOf(7), mood().weekdays)
        assertEquals(MoodFrequency.SET_TIMES, mood().frequency)
    }

    @Test
    fun moodTimes_areSortedDistinct_andLimited() {
        drive {
            (0 until MoodSchedule.MAX_TIMES + 2).forEach { settings.addMoodTime(it) }
            settings.addMoodTime(9 * 60)
        }
        val times = mood().times
        assertEquals(MoodSchedule.MAX_TIMES, times.size)
        assertEquals(times.distinct().sorted(), times)
    }

    private fun mood(): MoodSchedule = stored(settings.moodSchedule.flow)

    private companion object {
        const val SOON = "Call the plumber"
        const val LATER = "Pick up the parcel"
        const val DEFAULT_NAME = "Bobert"
    }
}
