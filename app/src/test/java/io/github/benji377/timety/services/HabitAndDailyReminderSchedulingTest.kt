package io.github.benji377.timety.services

import android.app.Application
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.testutil.Fixtures
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.TestViewModels
import io.github.benji377.timety.testutil.armedReminder
import io.github.benji377.timety.testutil.armedReminders
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.get
import io.github.benji377.timety.testutil.idle
import io.github.benji377.timety.testutil.ring
import io.github.benji377.timety.testutil.shownNotification
import io.github.benji377.timety.testutil.value
import io.github.benji377.timety.ui.viewmodel.HabitViewModel
import io.github.benji377.timety.ui.viewmodel.QuickHabitViewModel
import io.github.benji377.timety.ui.viewmodel.SettingsViewModel
import io.github.benji377.timety.util.habit.QuickHabitScheduling
import io.github.benji377.timety.util.reminder.MoodSchedule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowAlarmManager
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * Habit, quick-habit, daily and mood alarms: each item keeps a single pending alarm at its next
 * ring, and the app-wide reminders ring daily at the times set in Settings.
 */
@RunWith(RobolectricTestRunner::class)
class HabitAndDailyReminderSchedulingTest {
    @get:Rule
    val appRule = TestApplicationRule(realReminders = true)
    private val clock get() = appRule.container.clock

    private val app get() = appRule.app
    private val habits get() = appRule.container.habitRepository
    private lateinit var viewModels: TestViewModels

    @Before
    fun setUp() {
        viewModels = TestViewModels(app as Application, appRule.container)
    }

    @After
    fun tearDown() = viewModels.clear()

    private fun scheduler() = drive { ReminderScheduler.create(app, appRule.container.clock) }

    /** A reminder time an hour from now, to the minute. */
    private val inAnHour: LocalTime get() = LocalTime.now(clock).plusHours(1).truncatedTo(ChronoUnit.MINUTES)

    @Test
    fun habitReminder_ringsAtItsNextTime_andMovesToTomorrowOnceDoneToday() {
        val time = inAnHour
        val habit = Fixtures.habit(name = "Stretch", reminderMinutes = listOf(Fixtures.minuteOfDay(time)))
        val id = NotificationService.habitReminderId(habit.id)
        val vm = viewModels.get<HabitViewModel>()

        vm.addHabit(habit)
        val expected = Fixtures.nextAt(time).toInstant()
        idle()
        assertTrue(app.armedReminder(id)?.triggerAt == expected)
        val reminder = app.armedReminder(id)!!
        assertEquals(NotificationService.CHANNEL_HABITS, reminder.channelId)
        assertEquals(app.getString(R.string.notificationHabitBody, "Stretch"), reminder.body)

        vm.toggleCompletionToday(habit.id)
        val tomorrow = ZonedDateTime.now(clock).toLocalDate().plusDays(1).atTime(time).atZone(ZonedDateTime.now(clock).zone)
        idle()
        assertTrue("done today: the next ring is tomorrow", app.armedReminder(id)?.triggerAt == tomorrow.toInstant())

        vm.deleteHabit(habit)
        idle()
        assertTrue(app.armedReminder(id) == null)
    }

    @Test
    fun habitWithoutReminderTimes_orMonthlyFlexible_armsNothing() {
        val plain = Fixtures.habit()
        val monthly = Fixtures.habit(
            frequency = HabitFrequency.MONTHLY_FLEXIBLE,
            targetCount = 4,
            reminderMinutes = listOf(Fixtures.minuteOfDay(inAnHour)),
        )
        drive {
            habits.insertHabit(plain)
            habits.insertHabit(monthly)
            appRule.container.reminders.refreshHabit(plain.id)
            appRule.container.reminders.refreshHabit(monthly.id)
        }

        assertNull(app.armedReminder(NotificationService.habitReminderId(plain.id)))
        assertNull(app.armedReminder(NotificationService.habitReminderId(monthly.id)))
    }

    @Test
    fun weeklyHabit_ringsOnlyOnItsWeekdays() {
        val time = inAnHour
        val tomorrow = ZonedDateTime.now(clock).plusDays(1)
        val habit = Fixtures.habit(
            frequency = HabitFrequency.WEEKLY_EXACT,
            targetWeekdays = setOf(tomorrow.dayOfWeek.value),
            reminderMinutes = listOf(Fixtures.minuteOfDay(time)),
        )
        drive {
            habits.insertHabit(habit)
            appRule.container.reminders.refreshHabit(habit.id)
        }

        val ring = app.armedReminder(NotificationService.habitReminderId(habit.id))!!.triggerAt
        assertEquals(tomorrow.dayOfWeek, ring.atZone(tomorrow.zone).dayOfWeek)
        assertEquals(time, ring.atZone(tomorrow.zone).toLocalTime())
    }

    @Test
    fun backfillingAndRemovingTodaysCheckIn_movesTheReminderBothWays() {
        val time = LocalTime.now(clock).plusMinutes(90).truncatedTo(ChronoUnit.MINUTES)
        val habit = Fixtures.habit(reminderMinutes = listOf(Fixtures.minuteOfDay(time)))
        val id = NotificationService.habitReminderId(habit.id)
        val vm = viewModels.get<HabitViewModel>()
        vm.addHabit(habit)
        val first = Fixtures.nextAt(time).toInstant()
        idle()
        assertTrue(app.armedReminder(id)?.triggerAt == first)

        vm.markCompletionOnDate(habit.id, clock.instant())
        val tomorrow = ZonedDateTime.now(clock).toLocalDate().plusDays(1).atTime(time).atZone(ZonedDateTime.now(clock).zone)
        idle()
        assertTrue(app.armedReminder(id)?.triggerAt == tomorrow.toInstant())

        vm.unmarkCompletionOnDate(habit.id, ZonedDateTime.now(clock).toLocalDate())
        idle()
        assertTrue(app.armedReminder(id)?.triggerAt == first)
    }

    @Test
    fun scheduleThenCancel_leavesNoAlarm_forHabitsAndQuickHabits() {
        val reminders = appRule.container.reminders
        val habit = Fixtures.habit(reminderMinutes = listOf(Fixtures.minuteOfDay(inAnHour)))
        val quick = Fixtures.quickHabit()
        drive {
            habits.insertHabit(habit)
            reminders.refreshHabit(habit.id)
            reminders.scheduleQuickHabit(quick)
        }
        assertEquals(2, app.armedReminders().size)

        drive {
            reminders.cancelHabit(habit.id)
            reminders.cancelQuickHabit(quick.id)
        }

        assertTrue(app.armedReminders().isEmpty())
    }

    @Test
    fun refreshHabit_clearsAShowingReminder_onceTheHabitIsDone() {
        val habit = Fixtures.habit(reminderMinutes = listOf(Fixtures.minuteOfDay(inAnHour)))
        val id = NotificationService.habitReminderId(habit.id)
        drive { habits.insertHabit(habit) }
        NotificationService(app, appRule.container.clock).showNotification(id, NotificationService.CHANNEL_HABITS, "Habit", habit.name)

        drive { appRule.container.reminders.refreshHabit(habit.id) }
        assertNotNull("still open today, so it stays", app.shownNotification(id))

        drive {
            habits.insertCompletion(HabitCompletionEntity(habitId = habit.id, completionDate = clock.instant()))
            appRule.container.reminders.refreshHabit(habit.id)
        }
        assertNull(app.shownNotification(id))
    }

    @Test
    fun quickHabit_armsAnIntervalAlarm_thatStopsWhenSwitchedOffOrDeleted() {
        val vm = viewModels.get<QuickHabitViewModel>()
        val quick = Fixtures.quickHabit(name = "Drink water", intervalMinutes = 45)
        val id = NotificationService.quickHabitId(quick.id)

        vm.addQuickHabit(quick)
        idle()
        assertTrue(app.armedReminder(id) != null)
        val armed = app.armedReminder(id)!!
        assertEquals("the receiver arms the next one from the stored quick habit", "NONE", armed.repeat)
        assertEquals(NotificationService.CHANNEL_QUICK_HABITS, armed.channelId)
        assertEquals("Drink water", armed.body)
        val untilRing = Duration.between(clock.instant(), armed.triggerAt)
        assertTrue("rings within one interval: $untilRing", untilRing <= Duration.ofMinutes(45) && !untilRing.isNegative)

        vm.setEnabled(quick, false)
        idle()
        assertTrue(app.armedReminder(id) == null)

        vm.setEnabled(quick, true)
        idle()
        assertTrue(app.armedReminder(id) != null)

        vm.deleteQuickHabit(quick)
        idle()
        assertTrue(app.armedReminder(id) == null)
    }

    @Test
    fun quickHabitEdit_isWhatTheNextRingArmsFrom() {
        val vm = viewModels.get<QuickHabitViewModel>()
        val quick = Fixtures.quickHabit(intervalMinutes = 30, start = 8 * 60, end = 20 * 60, weekdays = setOf(1, 3))
        vm.addQuickHabit(quick)
        val id = NotificationService.quickHabitId(quick.id)
        idle()
        assertTrue(app.armedReminder(id) != null)

        vm.updateQuickHabit(quick.copy(intervalMinutes = 120, targetWeekdays = null))
        idle()
        app.ring(app.armedReminder(id)!!)
        idle()
        val expected = QuickHabitScheduling.nextTrigger(
            now = clock.instant(),
            intervalMinutes = 120,
            startMinuteOfDay = 8 * 60,
            endMinuteOfDay = 20 * 60,
            allowedWeekdays = emptySet(),
        )
        assertEquals(expected, app.armedReminder(id)?.triggerAt)
        assertEquals(1, appRule.container.quickHabitRepository.allQuickHabits.value().size)
    }

    @Test
    fun dailyMotivationAndEveningCheckIn_ringAtTheirSetTimes() {
        val motivation = inAnHour
        val evening = LocalTime.now(clock).minusHours(1).truncatedTo(ChronoUnit.MINUTES)
        val fmt = { t: LocalTime -> "%02d:%02d".format(t.hour, t.minute) }

        scheduler().scheduleDailyMotivation(fmt(motivation))
        scheduler().scheduleEndOfDayCheckup(fmt(evening))

        val morning = app.armedReminder(NotificationService.DAILY_MOTIVATION_ID)!!
        assertEquals(Fixtures.nextAt(motivation).toInstant(), morning.triggerAt)
        assertEquals("DAILY", morning.repeat)
        assertEquals(NotificationService.CHANNEL_MOTIVATION, morning.channelId)
        val checkup = app.armedReminder(NotificationService.END_OF_DAY_CHECKUP_ID)!!
        assertEquals("a time already passed today rings tomorrow", Fixtures.nextAt(evening).toInstant(), checkup.triggerAt)
        assertEquals(app.getString(R.string.notificationEveningTitle), checkup.title)
    }

    @Test
    fun changingTheTimesInSettings_movesTheAlarms() {
        val vm = viewModels.get<SettingsViewModel>()
        val time = LocalTime.now(clock).plusHours(2).truncatedTo(ChronoUnit.MINUTES)
        val text = "%02d:%02d".format(time.hour, time.minute)

        vm.setDailyMotivationTime(text)
        vm.setEndOfDayCheckupTime(text)

        val expected = Fixtures.nextAt(time).toInstant()
        idle()
        assertTrue(app.armedReminder(NotificationService.DAILY_MOTIVATION_ID)?.triggerAt == expected)
        idle()
        assertTrue(app.armedReminder(NotificationService.END_OF_DAY_CHECKUP_ID)?.triggerAt == expected)
    }

    @Test
    fun moodPrompt_armsTheNextSetTime_andGoesWhenCheckInsAreOff() {
        val now = ZonedDateTime.now(clock)
        val schedule = MoodSchedule(
            enabled = true,
            frequency = MoodFrequency.SET_TIMES,
            times = listOf(LocalTime.of(9, 0), LocalTime.of(13, 0)),
            weekdays = (1..7).toSet(),
            checkup = LocalTime.of(20, 0),
        )

        scheduler().scheduleMoodPrompt(schedule, now)
        val prompt = app.armedReminder(NotificationService.MOOD_PROMPT_ID)
        assertNotNull(prompt)
        assertEquals(schedule.nextPrompt(now)!!.toInstant(), prompt!!.triggerAt)
        assertEquals(NotificationService.CHANNEL_MOOD, prompt.channelId)

        scheduler().scheduleMoodPrompt(schedule.copy(enabled = false), now)
        assertNull(app.armedReminder(NotificationService.MOOD_PROMPT_ID))

        scheduler().scheduleMoodPrompt(schedule, now)
        scheduler().scheduleMoodPrompt(schedule.copy(frequency = MoodFrequency.END_OF_DAY), now)
        assertNull("once a day is asked by the evening check-in", app.armedReminder(NotificationService.MOOD_PROMPT_ID))
    }

    @Test
    fun moodSettings_rescheduleThePrompt() {
        val vm = viewModels.get<SettingsViewModel>()
        vm.setMoodFrequency(MoodFrequency.SET_TIMES)
        idle()
        assertTrue(app.armedReminder(NotificationService.MOOD_PROMPT_ID) != null)

        vm.setMoodCheckIns(false)
        idle()
        assertTrue(app.armedReminder(NotificationService.MOOD_PROMPT_ID) == null)
    }

    @Test
    fun aFiredDailyAlarm_reArmsForTomorrow_andAFiredOneShotDoesNot() {
        val time = LocalTime.now(clock).truncatedTo(ChronoUnit.MINUTES)
        val text = "%02d:%02d".format(time.hour, time.minute)
        scheduler().scheduleDailyMotivation(text)
        val fired = app.armedReminder(NotificationService.DAILY_MOTIVATION_ID)!!

        NotificationService(app, appRule.container.clock).rescheduleIfRepeating(fired.intent)

        val rearmed = app.armedReminder(NotificationService.DAILY_MOTIVATION_ID)!!.triggerAt
        val expected = ZonedDateTime.now(clock).toLocalDate().plusDays(1).atTime(time).atZone(ZonedDateTime.now(clock).zone)
        assertEquals("a just-fired alarm never re-arms the same minute", expected.toInstant(), rearmed)

        val task = Fixtures.task(dueDate = Fixtures.inHours(1))
        scheduler().scheduleTaskReminders(task)
        val before = app.armedReminders()
        NotificationService(app, appRule.container.clock).rescheduleIfRepeating(app.armedReminder(task.id.hashCode())!!.intent)
        assertEquals("a one-shot reminder is not re-armed", before, app.armedReminders())
    }

    @Test
    fun aFiredQuickHabitAlarm_chainsTheNextInterval() {
        val quick = Fixtures.quickHabit(intervalMinutes = 15)
        scheduler().scheduleQuickHabit(quick)
        val id = NotificationService.quickHabitId(quick.id)
        val fired = app.armedReminder(id)!!

        NotificationService(app, appRule.container.clock).rescheduleIfRepeating(fired.intent)

        val next = app.armedReminder(id)!!.triggerAt
        assertTrue(!next.isBefore(clock.instant()) && next <= clock.instant().plus(Duration.ofMinutes(15)))
    }

    @Test
    fun withoutExactAlarmAccess_remindersStillRing_inexactly() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val task = Fixtures.task(dueDate = Fixtures.inHours(1))

        scheduler().scheduleTaskReminders(task)

        val reminder = app.armedReminder(task.id.hashCode())
        assertNotNull(reminder)
        assertFalse(reminder!!.isExact)
    }

    @Test
    fun aCheckInFromTheWidgetOrFocus_refreshesTheReminderToo() {
        val time = inAnHour
        val habit = Fixtures.habit(reminderMinutes = listOf(Fixtures.minuteOfDay(time)))
        drive {
            habits.insertHabit(habit)
            appRule.container.reminders.refreshHabit(habit.id)
            habits.insertCompletion(HabitCompletionEntity(habitId = habit.id, completionDate = clock.instant()))
            appRule.container.reminders.refreshHabit(habit.id)
        }

        val ring = app.armedReminder(NotificationService.habitReminderId(habit.id))!!.triggerAt
        assertEquals(
            ZonedDateTime.now(clock).toLocalDate().plusDays(1).atTime(time).atZone(ZonedDateTime.now(clock).zone).toInstant(),
            ring,
        )
    }
}
