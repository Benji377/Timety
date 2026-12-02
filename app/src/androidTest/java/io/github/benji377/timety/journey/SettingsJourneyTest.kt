package io.github.benji377.timety.journey

import android.content.res.Configuration
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.form.TaskInput
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.repository.ThemeMode
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.ui.screens.settings.SettingsPage
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/**
 * Journey 8: settings, each change followed to where it shows. Time and date formats on a task's
 * card, the greeting and theme, the language, the upcoming-tasks window on Home, a Forms switch in
 * the task editor, and the daily motivation time on its alarm.
 */
@RunWith(AndroidJUnit4::class)
class SettingsJourneyTest : JourneyTest() {
    private val zone = ZoneId.systemDefault()
    private val tomorrow = LocalDate.now().plusDays(1)
    private val inFiveDays = LocalDate.now().plusDays(5)

    override suspend fun configure() {
        val now = Instant.now()
        container.taskRepository.insertTask(
            TaskEntity(id = "journey-soon", title = SOON, dueDate = tomorrow.atTime(18, 30).atZone(zone).toInstant(), createdAt = now),
        )
        container.taskRepository.insertTask(
            TaskEntity(id = "journey-later", title = LATER, dueDate = inFiveDays.atTime(9, 0).atZone(zone).toInstant(), createdAt = now),
        )
    }

    private fun openPage(page: SettingsPage) {
        openTab(BottomNavItem.Settings)
        tap(str(page.summaryRes))
    }

    @Test
    fun formatsAndGreeting_showOnTheCardsAndHome_andTheThemeIsSaved() {
        val use24Before = runBlocking { settings.use24HourFormatFlow.first() }
        expect(DEFAULT_NAME, "Home greets the user by name", substring = true)
        openPage(SettingsPage.GENERAL)
        tap(str(R.string.settingsLabelTimeFormat))
        tap(str(R.string.settingsLabelDateFormat))
        tap(str(R.string.settingsLabelDateFormatSystemDotDMY))
        tap(str(R.string.settingsLabelShowGreeting))
        tap(str(R.string.settingsLabelTheme))
        tap(str(R.string.settingsLabelThemeDark))
        assertTrue(awaitTrue { runBlocking { settings.themePrefFlow.first() } == ThemeMode.DARK })
        assertTrue(awaitTrue { runBlocking { settings.dateFormatFlow.first() } == "dd.MM.yyyy" })
        pressBack()

        openTab(BottomNavItem.Tasks)
        expect(AppDateFormatUtils.formatDate(tomorrow, "dd.MM.yyyy"), "the card uses the new date format", substring = true)
        expect(AppDateFormatUtils.formatTime(LocalTime.of(18, 30), !use24Before), "and the other time format", substring = true)

        openTab(BottomNavItem.Home)
        expect(str(R.string.homeFocusToday).uppercase(), "Home is open")
        assertFalse("the greeting is switched off", exists(DEFAULT_NAME, substring = true))
    }

    @Test
    fun language_switchesTheWholeApp_andBack() {
        val german = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale.GERMAN) },
        )
        openPage(SettingsPage.GENERAL)
        tap(str(R.string.settingsLabelLanguage))
        tap("Deutsch")
        assertTrue(awaitTrue { runBlocking { settings.appLocaleCodeFlow.first() } == "de" })
        expect(german.getString(R.string.settingsLabelLanguageSystem), "the page is in German")
        pressBack()
        expect(german.getString(R.string.globalLabelTasks), "and so is the bottom bar")

        tap(german.getString(SettingsPage.GENERAL.summaryRes))
        tap(german.getString(R.string.settingsLabelLanguage))
        // The list's entry; the theme row above shows the same words as its value.
        tapLast(german.getString(R.string.settingsLabelLanguageSystem))
        assertTrue(awaitTrue { runBlocking { settings.appLocaleCodeFlow.first() } != "de" })
        pressBack()
        expect(str(R.string.globalLabelTasks), "and back in the device's language")
    }

    @Test
    fun upcomingWindowFormsAndMotivationTime_applyWhereTheyShow() {
        openTab(BottomNavItem.Home)
        tap(str(R.string.homeSectionTasksUpcoming, 2))
        expect(LATER, "within the default week, a task in five days is upcoming")

        openPage(SettingsPage.TASKS)
        tap(str(R.string.settingsLabelUpcomingTask))
        setSlider(3f)
        confirm()
        assertTrue(awaitTrue { runBlocking { settings.upcomingTasksHorizonFlow.first() } == 3 })
        pressBack()
        openTab(BottomNavItem.Home)
        // The section stays open from before.
        expect(str(R.string.homeSectionTasksUpcoming, 1))
        expect(SOON)
        assertFalse("with three days, it's no longer upcoming", exists(LATER))

        openPage(SettingsPage.FORMS)
        tap(str(R.string.globalLabelTasks))
        tap(str(R.string.taskDetailsSectionPriorityAndEffort))
        assertTrue(awaitTrue { runBlocking { settings.taskSkeletonFlow.first() }.isOn(TaskInput.PRIORITY_EFFORT) })
        pressBack()
        openTab(BottomNavItem.Tasks)
        startNewTask("Anything")
        expect(str(R.string.taskDetailsSectionPriorityAndEffort).uppercase(), "the editor shows the input switched on")
        pressBack()

        openPage(SettingsPage.NOTIFICATIONS)
        tap(str(R.string.settingsLabelDailyMotivation))
        pickTime(LocalTime.of(7, 30), use24Hour = true, confirm = str(R.string.commonLabelSave))
        assertTrue(awaitTrue { runBlocking { settings.dailyMotivationTimeFlow.first() } == "07:30" })
        val next = LocalDate.now().plusDays(1).atTime(7, 30).atZone(zone).toInstant()
            .let { tomorrowAt -> if (LocalTime.now().isBefore(LocalTime.of(7, 30))) tomorrowAt.minusSeconds(86_400) else tomorrowAt }
        assertTrue("the motivation reminder moves to 07:30: ${DeviceAlarms.describe()}", awaitTrue { DeviceAlarms.hasReminderAt(next) })
    }

    private companion object {
        const val SOON = "Call the plumber"
        const val LATER = "Pick up the parcel"
        const val DEFAULT_NAME = "Bobert"
    }
}
