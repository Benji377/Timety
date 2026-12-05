package io.github.benji377.timety.services

import android.app.NotificationManager
import android.content.Intent
import android.os.VibratorManager
import io.github.benji377.timety.MainActivity
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.testutil.Fixtures
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.armedReminder
import io.github.benji377.timety.testutil.bigText
import io.github.benji377.timety.testutil.contentText
import io.github.benji377.timety.testutil.dropReminder
import io.github.benji377.timety.testutil.ring
import io.github.benji377.timety.testutil.shownNotification
import io.github.benji377.timety.testutil.titleText
import io.github.benji377.timety.util.datetime.AppDateUtils
import io.github.benji377.timety.util.datetime.DeviceClock
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.idle
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * What the user sees when an alarm rings: [ReminderReceiver] shows the right notification, or
 * none when the item no longer needs it, and [DayRatingReceiver] and [TimerSoundReceiver] react
 * to their taps and alarms.
 */
@RunWith(RobolectricTestRunner::class)
class ReceiverTest {
    @get:Rule
    val appRule = TestApplicationRule(realReminders = true)
    private val clock get() = appRule.container.clock

    private val app get() = appRule.app
    private val container get() = appRule.container

    private val reminders get() = container.reminders

    private fun reminderIntent(id: Int, channel: String, title: String? = "Title", body: String = "Body") =
        Intent(app, ReminderReceiver::class.java)
            .putExtra(NotificationService.EXTRA_NOTIFICATION_ID, id)
            .putExtra(NotificationService.EXTRA_CHANNEL_ID, channel)
            .putExtra(NotificationService.EXTRA_BODY, body)
            .apply { title?.let { putExtra(NotificationService.EXTRA_TITLE, it) } }

    @Test
    fun taskReminder_showsTitleBodyAndOpensTheApp() {
        val task = Fixtures.task(title = "Pay rent", dueDate = Fixtures.inHours(2), description = "Bank transfer")
        drive { reminders.scheduleTask(task) }
        val reminder = app.armedReminder(task.id.hashCode())!!

        app.ring(reminder)

        idle()
        assertTrue(app.shownNotification(task.id.hashCode()) != null)
        val shown = app.shownNotification(task.id.hashCode())!!
        assertEquals(app.getString(R.string.taskReminderTitle, "Pay rent"), shown.titleText)
        assertEquals(reminder.body, shown.bigText)
        assertTrue(reminder.body!!.endsWith("\nBank transfer"))
        assertEquals(NotificationService.CHANNEL_TASKS, shown.channelId)
        assertTrue("tapping it dismisses it", shown.flags and android.app.Notification.FLAG_AUTO_CANCEL != 0)
        val opens = shadowOf(shown.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, opens.component?.className)
    }

    @Test
    fun brokenIntents_showNothing() {
        app.sendBroadcast(Intent(app, ReminderReceiver::class.java).putExtra(NotificationService.EXTRA_TITLE, "No id"))
        app.sendBroadcast(reminderIntent(42, NotificationService.CHANNEL_TASKS, title = null))
        idle()

        assertTrue(shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.isEmpty())
    }

    @Test
    fun habitReminder_showsWhileTheHabitIsOpen_andArmsTheNextOne() {
        val time = LocalTime.now(clock).plusHours(1).truncatedTo(ChronoUnit.MINUTES)
        val habit = Fixtures.habit(name = "Read", reminderMinutes = listOf(Fixtures.minuteOfDay(time)))
        drive {
            container.habitRepository.insertHabit(habit)
            appRule.container.reminders.refreshHabit(habit.id)
        }
        val id = NotificationService.habitReminderId(habit.id)
        val armed = app.armedReminder(id)!!

        app.ring(armed)

        idle()
        assertTrue(app.shownNotification(id) != null)
        assertEquals(app.getString(R.string.notificationHabitBody, "Read"), app.shownNotification(id)!!.contentText)
        assertNotNull("the chain continues", app.armedReminder(id))
    }

    @Test
    fun habitReminder_forAHabitDoneToday_staysQuiet() {
        // The reminder has to ring today, the day the habit is done, so it can't pass midnight.
        val now = LocalTime.now(clock).truncatedTo(ChronoUnit.MINUTES)
        assumeTrue("no minute left today to ring in", now < LAST_MINUTE)
        val ringsAt = if (now.isBefore(LAST_MINUTE.minusHours(1))) now.plusHours(1) else LAST_MINUTE
        val habit = Fixtures.habit(reminderMinutes = listOf(Fixtures.minuteOfDay(ringsAt)))
        drive {
            container.habitRepository.insertHabit(habit)
            appRule.container.reminders.refreshHabit(habit.id)
        }
        val id = NotificationService.habitReminderId(habit.id)
        val armed = app.armedReminder(id)!!
        drive {
            container.habitRepository.insertCompletion(HabitCompletionEntity(habitId = habit.id, completionDate = clock.instant()))
        }

        app.ring(armed)

        idle()
        assertTrue(app.armedReminder(id)?.triggerAt?.isAfter(armed.triggerAt) == true)
        assertNull(app.shownNotification(id))
    }

    @Test
    fun habitReminder_forADeletedHabit_endsTheChain() {
        val habit = Fixtures.habit(reminderMinutes = listOf(Fixtures.minuteOfDay(LocalTime.now(clock).plusHours(1).truncatedTo(ChronoUnit.MINUTES))))
        drive {
            container.habitRepository.insertHabit(habit)
            appRule.container.reminders.refreshHabit(habit.id)
        }
        val id = NotificationService.habitReminderId(habit.id)
        val armed = app.armedReminder(id)!!
        drive { container.habitRepository.deleteHabit(habit) }
        app.dropReminder(id)

        app.ring(armed)
        idle()

        assertNull(app.shownNotification(id))
        assertNull(app.armedReminder(id))
    }

    @Test
    fun quickHabitReminder_showsAndChains_onlyWhileSwitchedOn() {
        val on = Fixtures.quickHabit(name = "Water")
        val off = Fixtures.quickHabit(name = "Posture", enabled = false)
        drive {
            container.quickHabitRepository.insert(on)
            container.quickHabitRepository.insert(off)
        }
        drive {
            reminders.scheduleQuickHabit(on)
            reminders.scheduleQuickHabit(off.copy(isEnabled = true))
        }
        val onId = NotificationService.quickHabitId(on.id)
        val offId = NotificationService.quickHabitId(off.id)
        val onAlarm = app.armedReminder(onId)!!
        val offAlarm = app.armedReminder(offId)!!

        app.ring(onAlarm)
        app.ring(offAlarm)

        idle()
        assertTrue(app.shownNotification(onId) != null)
        assertEquals("Water", app.shownNotification(onId)!!.contentText)
        idle()
        assertNull("a switched-off quick habit stays quiet", app.shownNotification(offId))
    }

    @Test
    fun morningMotivation_listsTodaysHabits_andReArmsForTomorrow() {
        drive {
            listOf("Run", "Meditate", "Journal").forEach { container.habitRepository.insertHabit(Fixtures.habit(name = it)) }
        }
        drive { reminders.scheduleDailyMotivation("07:30") }
        val armed = app.armedReminder(NotificationService.DAILY_MOTIVATION_ID)!!

        app.ring(armed)

        idle()
        assertTrue(app.shownNotification(NotificationService.DAILY_MOTIVATION_ID) != null)
        val body = app.shownNotification(NotificationService.DAILY_MOTIVATION_ID)!!.bigText!!
        assertTrue(body, body.contains(app.getString(R.string.notificationHabitListSuffix)))
        val rearmed = app.armedReminder(NotificationService.DAILY_MOTIVATION_ID)!!
        assertTrue(rearmed.triggerAt.isAfter(clock.instant()))
        assertEquals(LocalTime.of(7, 30), rearmed.triggerAt.atZone(java.time.ZoneId.systemDefault()).toLocalTime())
    }

    @Test
    fun eveningCheckIn_listsWhatIsOpen_withMoodButtons() {
        drive {
            container.habitRepository.insertHabit(Fixtures.habit(name = "Floss"))
            container.taskRepository.insertTask(Fixtures.task(title = "Laundry", dueDate = Fixtures.startOfDay(0), hasDueTime = false))
        }

        app.sendBroadcast(reminderIntent(NotificationService.END_OF_DAY_CHECKUP_ID, NotificationService.CHANNEL_EVENING))

        idle()
        assertTrue(app.shownNotification(NotificationService.END_OF_DAY_CHECKUP_ID) != null)
        val shown = app.shownNotification(NotificationService.END_OF_DAY_CHECKUP_ID)!!
        assertEquals(app.resources.getQuantityString(R.plurals.nNotificationEveningOpen, 2, 2), shown.contentText)
        val lines = shown.extras.getCharSequenceArray(androidx.core.app.NotificationCompat.EXTRA_TEXT_LINES)!!.map { it.toString() }
        assertTrue(lines.toString(), lines.contains(app.getString(R.string.notificationEveningLineTask, "Laundry")))
        assertTrue(lines.toString(), lines.contains(app.getString(R.string.notificationEveningLineHabit, "Floss")))
        assertEquals(
            listOf(R.string.dayRatingBad, R.string.dayRatingOk, R.string.dayRatingGreat).map(app::getString),
            shown.actions.map { it.title.toString() },
        )
    }

    @Test
    fun eveningCheckIn_whenAllIsDoneAndTheMoodIsLogged_saysSo_withoutButtons() {
        drive {
            container.moodCheckInRepository.log(
                MoodCheckInEntity(dayKey = AppDateUtils.dayKey(LocalDate.now(clock)), rating = DayRating.OK.value, createdAt = clock.instant()),
                MoodFrequency.END_OF_DAY,
            )
        }

        app.sendBroadcast(reminderIntent(NotificationService.END_OF_DAY_CHECKUP_ID, NotificationService.CHANNEL_EVENING))

        idle()
        assertTrue(app.shownNotification(NotificationService.END_OF_DAY_CHECKUP_ID) != null)
        val shown = app.shownNotification(NotificationService.END_OF_DAY_CHECKUP_ID)!!
        assertEquals(app.getString(R.string.notificationEveningAllDone), shown.contentText)
        assertTrue(shown.actions.isNullOrEmpty())
    }

    @Test
    fun tappingAMoodButton_storesTheRatingForThatDay_andDismissesTheNotification() {
        app.sendBroadcast(reminderIntent(NotificationService.END_OF_DAY_CHECKUP_ID, NotificationService.CHANNEL_EVENING))
        idle()
        assertTrue(app.shownNotification(NotificationService.END_OF_DAY_CHECKUP_ID) != null)
        val great = app.shownNotification(NotificationService.END_OF_DAY_CHECKUP_ID)!!.actions.last()

        great.actionIntent.send()

        val today = AppDateUtils.dayKey(LocalDate.now(clock))
        idle()
        assertTrue(drive { container.moodCheckInRepository.getForDay(today) }.isNotEmpty())
        assertEquals(DayRating.GREAT.value, drive { container.moodCheckInRepository.getForDay(today) }.single().rating)
        idle()
        assertTrue(app.shownNotification(NotificationService.END_OF_DAY_CHECKUP_ID) == null)
    }

    @Test
    fun aRatingForAnEarlierDay_isStoredOnThatDay_andNonsenseIsIgnored() {
        val yesterday = AppDateUtils.dayKey(LocalDate.now(clock).minusDays(1))
        fun rate(day: String?, rating: Int) = app.sendBroadcast(
            Intent(app, DayRatingReceiver::class.java)
                .apply { day?.let { putExtra(DayRatingReceiver.EXTRA_DAY_KEY, it) } }
                .putExtra(DayRatingReceiver.EXTRA_RATING, rating),
        )

        rate(yesterday, DayRating.BAD.value)
        rate(yesterday, 99)
        rate(null, DayRating.OK.value)

        idle()
        assertTrue(drive { container.moodCheckInRepository.getForDay(yesterday) }.isNotEmpty())
        idle()
        assertEquals(listOf(DayRating.BAD.value), drive { container.moodCheckInRepository.getForDay(yesterday) }.map { it.rating })
        assertTrue(drive { container.moodCheckInRepository.getForDay(AppDateUtils.dayKey(LocalDate.now(clock))) }.isEmpty())
    }

    @Test
    fun moodPrompt_answersAdd_aRecentAnswerQuietsIt_andSwitchingMoodOffSilencesItButNotTheCheckup() {
        // Ten in the morning, after the midnight set time and before the late checkup.
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(container.clock)
        val dayKey = AppDateUtils.dayKey(today)
        container.clock.travelTo(today.atTime(10, 0).atZone(zone).toInstant())
        drive {
            container.settingsRepository.saveMoodFrequency(MoodFrequency.SET_TIMES)
            container.settingsRepository.addMoodTime(0)
            container.settingsRepository.saveEndOfDayCheckupTime("23:59")
            container.moodCheckInRepository.log(
                MoodCheckInEntity(dayKey = dayKey, rating = DayRating.BAD.value, createdAt = container.clock.instant().minusSeconds(2 * 3600L)),
                MoodFrequency.SET_TIMES,
            )
        }
        fun firePrompt() {
            app.sendBroadcast(reminderIntent(NotificationService.MOOD_PROMPT_ID, NotificationService.CHANNEL_MOOD))
            idle()
        }
        fun prompt() = app.shownNotification(NotificationService.MOOD_PROMPT_ID)
        fun ratings() = drive { container.moodCheckInRepository.getForDay(dayKey) }.map { DayRating.fromValue(it.rating) }

        firePrompt()
        assertEquals("the prompt asks with three moods", 3, prompt()!!.actions.size)
        assertNotNull("and arms the next one", app.armedReminder(NotificationService.MOOD_PROMPT_ID))
        prompt()!!.actions.last().actionIntent.send()
        idle()
        assertEquals("the answer adds to the day", setOf(DayRating.BAD, DayRating.GREAT), ratings().toSet())
        assertNull("and the prompt goes", prompt())

        app.dropReminder(NotificationService.MOOD_PROMPT_ID)
        firePrompt()
        assertNull("just answered: no prompt", prompt())
        assertNotNull("but the next one is armed", app.armedReminder(NotificationService.MOOD_PROMPT_ID))

        container.clock.advanceBy(Duration.ofHours(2))
        firePrompt()
        assertNotNull(prompt())
        drive {
            container.settingsRepository.saveMoodCheckIns(false)
            reminders.scheduleMoodPrompt(container.settingsRepository.moodScheduleFlow.first(), ZonedDateTime.now(container.clock))
        }
        idle()
        assertNull("turning mood off dismisses the showing prompt", prompt())
        assertNull("and drops the armed one", app.armedReminder(NotificationService.MOOD_PROMPT_ID))

        firePrompt()
        assertNull("an alarm left over must not ask", prompt())
        assertNull("nor arm another one", app.armedReminder(NotificationService.MOOD_PROMPT_ID))

        app.sendBroadcast(reminderIntent(NotificationService.END_OF_DAY_CHECKUP_ID, NotificationService.CHANNEL_EVENING))
        idle()
        val checkup = app.shownNotification(NotificationService.END_OF_DAY_CHECKUP_ID)
        assertNotNull("with mood off the checkup still comes", checkup)
        assertTrue("but has no rating actions", checkup!!.actions.isNullOrEmpty())
        assertEquals("the check-ins are kept", 2, ratings().size)
    }

    @Test
    fun phaseChime_onlyPlaysForARunningSession() {
        val vibrator = shadowOf(app.getSystemService(VibratorManager::class.java).defaultVibrator)
        FocusTimerManager.stopTimer(discard = true)
        // A session that just ended may still chime its last phase; a stray alarm later may not.
        val muchLater = DeviceClock.millis() + 60_000
        assertFalse("a stray alarm from a killed session stays silent", FocusTimerManager.isPhaseChimeExpected(muchLater))

        FocusTimerManager.setMode("Focus", totalPhaseSeconds = 60, isRestPhase = false)
        FocusTimerManager.startTimer()
        try {
            app.sendBroadcast(Intent(app, TimerSoundReceiver::class.java))
            idle()
            assertTrue("a running session chimes and buzzes", vibrator.isVibrating)
        } finally {
            FocusTimerManager.stopTimer(discard = true)
        }
    }

    private companion object {
        val LAST_MINUTE: LocalTime = LocalTime.of(23, 59)
    }
}
