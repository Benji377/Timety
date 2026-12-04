package io.github.benji377.timety.journey

import android.app.NotificationManager
import android.content.Intent
import android.service.notification.StatusBarNotification
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.services.NotificationService
import io.github.benji377.timety.services.ReminderReceiver
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.ui.components.mood.labelRes
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.ui.screens.settings.SettingsPage
import io.github.benji377.timety.util.datetime.AppDateUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.UUID

/**
 * Journey 7: mood. The user asks to be asked at set times, adds a time and removes one; the next prompt is armed for the
 * schedule. They rate the day on Home, answer a prompt on its notification, and the Calendar shows
 * the day's average.
 */
@RunWith(AndroidJUnit4::class)
class MoodJourneyTest : JourneyTest() {
    // Midnight is a check-in time that has always passed, and the checkup moves to the last
    // minute so set times are allowed and asked at any hour the test runs.
    override suspend fun configure() {
        settings.saveEndOfDayCheckupTime(LAST_MINUTE)
        settings.addMoodTime(0)
    }
    private val notifications get() = context.getSystemService(NotificationManager::class.java)
    private val todayKey get() = AppDateUtils.dayKey(LocalDate.now())

    private fun ratingsToday(): List<DayRating> =
        runBlocking { container.moodCheckInRepository.getForDay(todayKey) }.mapNotNull { DayRating.fromValue(it.rating) }

    private fun shownPrompt(): StatusBarNotification? =
        notifications.activeNotifications.firstOrNull { it.id == NotificationService.MOOD_PROMPT_ID }

    // What the armed alarm does when its time comes.
    private fun firePrompt() = context.sendBroadcast(
        Intent(context, ReminderReceiver::class.java)
            .putExtra(NotificationService.EXTRA_NOTIFICATION_ID, NotificationService.MOOD_PROMPT_ID)
            .putExtra(NotificationService.EXTRA_TITLE, str(R.string.moodCheckInTitle))
            .putExtra(NotificationService.EXTRA_CHANNEL_ID, NotificationService.CHANNEL_MOOD),
    )

    @Test
    fun setTimes_rateOnHome_answerTheNotification_andSeeTheDayInTheCalendar() {
        val early = LocalTime.of(0, 5)
        openTab(BottomNavItem.Settings)
        tap(str(SettingsPage.MOOD.summaryRes))
        tap(str(R.string.settingsLabelMoodFrequency))
        tap(str(R.string.settingsMoodSetTimes))
        expect("13:00", "set times start with the defaults")
        tap(str(R.string.habitDetailReminderAddTime))
        pickTime(early, use24Hour = true)
        tap("13:00")
        expectGone("13:00")

        val schedule = runBlocking { settings.moodScheduleFlow.first() }
        assertEquals(MoodFrequency.SET_TIMES, schedule.frequency)
        assertTrue("00:05 is added and 13:00 removed: ${schedule.times}", early in schedule.times && LocalTime.of(13, 0) !in schedule.times)
        val next = schedule.nextPrompt(ZonedDateTime.now())!!.toInstant()
        assertTrue("the next check-in is armed for $next: ${DeviceAlarms.describe()}", awaitTrue { DeviceAlarms.hasReminderAt(next) })

        pressBack()
        openTab(BottomNavItem.Home)
        expect(str(R.string.moodCheckInTitle), "a check-in time has passed, so Home asks")
        tap(str(DayRating.BAD.labelRes))
        assertTrue(awaitTrue { ratingsToday() == listOf(DayRating.BAD) })
        expectGone(str(R.string.moodCheckInTitle))

        // An hour later the next prompt comes; the user answers on the notification.
        runBlocking {
            val checkIn = container.moodCheckInRepository.getForDay(todayKey).single()
            container.moodCheckInRepository.delete(checkIn.id)
            container.moodCheckInRepository.log(checkIn.copy(id = UUID.randomUUID().toString(), createdAt = checkIn.createdAt.minusSeconds(2 * 3600L)), MoodFrequency.SET_TIMES)
        }
        firePrompt()
        assertTrue("the prompt is posted", awaitTrue { shownPrompt() != null })
        val great = shownPrompt()!!.notification.actions.first { it.title == str(DayRating.GREAT.labelRes) }
        great.actionIntent.send()
        assertTrue("the answer adds to the day", awaitTrue { ratingsToday().sorted() == listOf(DayRating.BAD, DayRating.GREAT).sorted() })
        assertTrue("the prompt goes once answered", awaitTrue { shownPrompt() == null })

        tapDesc(str(R.string.commonTooltipCalendar))
        expect("50%", "the calendar shows the day's average of bad and great", substring = true)
    }

    @Test
    fun turningMoodOff_hidesTheCardAndTheCalendarRow_butKeepsTheCheckIns() {
        runBlocking { settings.saveMoodFrequency(MoodFrequency.SET_TIMES) }
        relaunch()
        expect(str(R.string.moodCheckInTitle))
        tap(str(DayRating.OK.labelRes))
        assertTrue(awaitTrue { ratingsToday() == listOf(DayRating.OK) })

        openTab(BottomNavItem.Settings)
        tap(str(SettingsPage.MOOD.summaryRes))
        tap(str(R.string.settingsLabelMoodCheckIns))
        assertTrue(awaitTrue { runBlocking { !settings.moodScheduleFlow.first().enabled } })
        pressBack()
        openTab(BottomNavItem.Home)
        tapDesc(str(R.string.commonTooltipCalendar))
        expect(str(R.string.calendarSectionTasks, 0), "the calendar is open")
        assertFalse("the mood row is hidden", exists("50%", substring = true))
        assertEquals("the check-in is kept", listOf(DayRating.OK), ratingsToday())
    }

    private companion object {
        const val LAST_MINUTE = "23:59"
    }
}
