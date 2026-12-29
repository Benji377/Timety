package io.github.benji377.timety.services

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Intent
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.task.TaskStatus
import io.github.benji377.timety.testutil.CappedAlarmManager
import io.github.benji377.timety.testutil.Fixtures
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.allAlarms
import io.github.benji377.timety.testutil.intent
import io.github.benji377.timety.testutil.armedReminder
import io.github.benji377.timety.testutil.armedReminderIds
import io.github.benji377.timety.testutil.armedReminders
import io.github.benji377.timety.widget.MidnightWidgetRefresh
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.idle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * After a reboot, an app update or a force-stop the system has dropped every alarm; the resync
 * gives each live item its alarm back and leaves finished ones alone, and the app-wide alarms
 * survive even at Android's 500-alarm limit.
 */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [CappedAlarmManager::class])
class ResyncAllTest {
    @get:Rule
    val appRule = TestApplicationRule(realReminders = true)
    private val clock get() = appRule.container.clock

    private val app get() = appRule.app
    private val container get() = appRule.container

    @After
    fun tearDown() {
        CappedAlarmManager.cap = CappedAlarmManager.ANDROID_ALARM_CAP
    }

    /** What the system has after a reboot: no alarms at all. */
    private fun wipeAlarms() {
        val manager = app.getSystemService(AlarmManager::class.java)
        app.allAlarms().forEach { alarm -> manager.cancel(alarm.operation) }
        assertTrue(app.allAlarms().isEmpty())
    }

    private val reminderTime by lazy { LocalTime.now(clock).plusHours(1).truncatedTo(ChronoUnit.MINUTES) }

    @Test
    fun everyLiveItemGetsItsAlarmBack_andFinishedOnesStayQuiet() {
        val live = Fixtures.task(dueDate = Fixtures.inHours(3), reminders = listOf(Fixtures.inHours(1)))
        val dueOnly = Fixtures.task(dueDate = Fixtures.inHours(2))
        val done = Fixtures.task(dueDate = Fixtures.inHours(3), reminders = listOf(Fixtures.inHours(1)), status = TaskStatus.DONE)
        val past = Fixtures.task(dueDate = Fixtures.inHours(-3), reminders = listOf(Fixtures.inHours(-4)))
        val recurring = Fixtures.recurring(dueDate = Fixtures.inHours(5))
        val habit = Fixtures.habit(reminderMinutes = listOf(Fixtures.minuteOfDay(reminderTime)))
        val silentHabit = Fixtures.habit()
        val quick = Fixtures.quickHabit()
        val pausedQuick = Fixtures.quickHabit(enabled = false)
        drive {
            listOf(live, dueOnly, done, past).forEach { container.taskRepository.insertTask(it) }
            container.recurringTaskRepository.insertTask(recurring)
            container.habitRepository.insertHabit(habit)
            container.habitRepository.insertHabit(silentHabit)
            container.quickHabitRepository.insert(quick)
            container.quickHabitRepository.insert(pausedQuick)
        }
        wipeAlarms()

        drive { container.reminders.resyncAll() }

        val ids = app.armedReminderIds()
        assertTrue(live.id.hashCode() in ids)
        assertTrue(dueOnly.id.hashCode() in ids)
        assertTrue(done.id.hashCode() !in ids)
        assertTrue(past.id.hashCode() !in ids)
        assertTrue(NotificationService.recurringTaskReminderBaseId(recurring.id) in ids)
        assertTrue(NotificationService.habitReminderId(habit.id) in ids)
        assertTrue(NotificationService.habitReminderId(silentHabit.id) !in ids)
        assertTrue(NotificationService.quickHabitId(quick.id) in ids)
        assertTrue(NotificationService.quickHabitId(pausedQuick.id) !in ids)
        assertTrue(NotificationService.DAILY_MOTIVATION_ID in ids)
        assertTrue(NotificationService.END_OF_DAY_CHECKUP_ID in ids)
        assertTrue("the midnight widget refresh is back", isMidnightRefreshArmed())
    }

    @Test
    fun aHabitDoneToday_resyncsToTomorrow() {
        val habit = Fixtures.habit(reminderMinutes = listOf(Fixtures.minuteOfDay(reminderTime)))
        drive {
            container.habitRepository.insertHabit(habit)
            container.habitRepository.insertCompletion(
                HabitCompletionEntity(habitId = habit.id, completionDate = clock.instant()),
            )
        }
        wipeAlarms()

        drive { container.reminders.resyncAll() }

        val ring = app.armedReminder(NotificationService.habitReminderId(habit.id))!!.triggerAt
        val tomorrow = LocalDate.now(clock).plusDays(1)
        assertEquals(tomorrow, ring.atZone(java.time.ZoneId.systemDefault()).toLocalDate())
    }

    @Test
    fun resyncingTwice_keepsOneAlarmPerReminder() {
        drive {
            repeat(3) {
                container.taskRepository.insertTask(
                    Fixtures.task(dueDate = Fixtures.inHours(4), reminders = listOf(Fixtures.inHours(1), Fixtures.inHours(2))),
                )
            }
            container.habitRepository.insertHabit(Fixtures.habit(reminderMinutes = listOf(480, 1200)))
        }
        wipeAlarms()

        drive { container.reminders.resyncAll() }
        val first = app.armedReminders().size
        drive { container.reminders.resyncAll() }

        assertEquals(first, app.armedReminders().size)
        // 3 tasks × 2 reminders, one habit alarm (not one per time), morning and evening.
        assertTrue("got $first", first in 9..10)
    }

    // Kept while phones updating from versions that armed one alarm per weekday and time can
    // still have those alarms pending.
    @Test
    fun legacyPerWeekdayHabitAlarms_areCancelledOnce() {
        val habit = Fixtures.habit(reminderMinutes = listOf(Fixtures.minuteOfDay(reminderTime)))
        drive { container.habitRepository.insertHabit(habit) }
        val legacyId = "habit_time_${habit.id}_weekday_3".hashCode()
        val legacy = PendingIntent.getBroadcast(
            app, legacyId, Intent(app, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        app.getSystemService(AlarmManager::class.java)
            .set(AlarmManager.RTC_WAKEUP, clock.millis() + 60_000, legacy)
        assertNotNull(app.armedReminder(legacyId))

        drive { container.reminders.resyncAll() }

        assertNull(app.armedReminder(legacyId))
        assertTrue(drive { container.settingsRepository.isLegacyHabitAlarmsCleared() })
        assertNotNull(app.armedReminder(NotificationService.habitReminderId(habit.id)))
    }

    @Test
    fun atTheAlarmLimit_theAppWideAlarmsStillHold_andNothingCrashes() {
        CappedAlarmManager.cap = 50
        wipeAlarms()
        drive {
            repeat(80) {
                container.taskRepository.insertTask(
                    Fixtures.task(dueDate = Fixtures.inHours(4), reminders = listOf(Fixtures.inHours(1))),
                )
            }
        }

        drive { container.reminders.resyncAll() }

        assertEquals(50, app.allAlarms().size)
        val ids = app.armedReminderIds()
        assertTrue(NotificationService.DAILY_MOTIVATION_ID in ids)
        assertTrue(NotificationService.END_OF_DAY_CHECKUP_ID in ids)
        assertTrue(isMidnightRefreshArmed())
    }

    @Test
    fun bootAndTimezoneBroadcasts_reArmEverything_andOtherBroadcastsDoNothing() {
        val task = Fixtures.task(dueDate = Fixtures.inHours(3), reminders = listOf(Fixtures.inHours(1)))
        drive { container.taskRepository.insertTask(task) }

        listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIMEZONE_CHANGED).forEach { action ->
            wipeAlarms()
            app.sendBroadcast(Intent(action).setClass(app, AlarmReceiver::class.java))
            idle()
            assertTrue("$action re-arms the task", task.id.hashCode() in app.armedReminderIds())
            idle()
            assertTrue(isMidnightRefreshArmed())
        }

        wipeAlarms()
        app.sendBroadcast(Intent("some.other.ACTION").setClass(app, AlarmReceiver::class.java))
        idle()
        assertTrue(app.allAlarms().isEmpty())
    }

    @Test
    fun theMidnightRefresh_armsTheNextOne() {
        wipeAlarms()

        app.sendBroadcast(Intent(MidnightWidgetRefresh.ACTION).setClass(app, AlarmReceiver::class.java))

        idle()
        assertTrue(isMidnightRefreshArmed())
        val alarm = app.allAlarms().single()
        val trigger = java.time.Instant.ofEpochMilli(alarm.triggerAtMs).atZone(java.time.ZoneId.systemDefault())
        assertEquals(LocalDate.now(clock).plusDays(1), trigger.toLocalDate())
        assertEquals(LocalTime.of(0, 0, 30), trigger.toLocalTime())
    }

    private fun isMidnightRefreshArmed() = app.allAlarms().any { it.intent.action == MidnightWidgetRefresh.ACTION }
}
