package io.github.benji377.timety.services

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Intent
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.testutil.CappedAlarmManager
import io.github.benji377.timety.testutil.Fixtures
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.allAlarms
import io.github.benji377.timety.testutil.armedReminder
import io.github.benji377.timety.testutil.armedReminderIds
import io.github.benji377.timety.testutil.armedReminders
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.widget.MidnightWidgetRefresh
import kotlinx.coroutines.runBlocking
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
    val appRule = TestApplicationRule()

    private val app get() = appRule.app
    private val container get() = appRule.container

    @After
    fun tearDown() {
        CappedAlarmManager.cap = CappedAlarmManager.ANDROID_ALARM_CAP
    }

    /** What the system has after a reboot: no alarms at all. */
    private fun wipeAlarms() {
        val manager = app.getSystemService(AlarmManager::class.java)
        app.allAlarms().forEach { alarm -> alarm.operation?.let(manager::cancel) }
        assertTrue(app.allAlarms().isEmpty())
    }

    private val reminderTime = LocalTime.now().plusHours(1).truncatedTo(ChronoUnit.MINUTES)

    @Test
    fun everyLiveItemGetsItsAlarmBack_andFinishedOnesStayQuiet() {
        val live = Fixtures.task(dueDate = Fixtures.inHours(3), reminders = listOf(Fixtures.inHours(1)))
        val dueOnly = Fixtures.task(dueDate = Fixtures.inHours(2))
        val done = Fixtures.task(dueDate = Fixtures.inHours(3), reminders = listOf(Fixtures.inHours(1)), isCompleted = true)
        val past = Fixtures.task(dueDate = Fixtures.inHours(-3), reminders = listOf(Fixtures.inHours(-4)))
        val recurring = Fixtures.recurring(dueDate = Fixtures.inHours(5))
        val habit = Fixtures.habit(reminderMinutes = listOf(Fixtures.minuteOfDay(reminderTime)))
        val silentHabit = Fixtures.habit()
        val quick = Fixtures.quickHabit()
        val pausedQuick = Fixtures.quickHabit(enabled = false)
        runBlocking {
            listOf(live, dueOnly, done, past).forEach { container.taskRepository.insertTask(it) }
            container.recurringTaskRepository.insertTask(recurring)
            container.habitRepository.insertHabit(habit)
            container.habitRepository.insertHabit(silentHabit)
            container.quickHabitRepository.insert(quick)
            container.quickHabitRepository.insert(pausedQuick)
        }
        wipeAlarms()

        runBlocking { ReminderScheduler.resyncAll(app) }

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
        runBlocking {
            container.habitRepository.insertHabit(habit)
            container.habitRepository.insertCompletion(
                HabitCompletionEntity(habitId = habit.id, completionDate = java.time.Instant.now()),
            )
        }
        wipeAlarms()

        runBlocking { ReminderScheduler.resyncAll(app) }

        val ring = app.armedReminder(NotificationService.habitReminderId(habit.id))!!.triggerAt
        val tomorrow = java.time.LocalDate.now().plusDays(1)
        assertEquals(tomorrow, ring.atZone(java.time.ZoneId.systemDefault()).toLocalDate())
    }

    @Test
    fun resyncingTwice_keepsOneAlarmPerReminder() {
        runBlocking {
            repeat(3) {
                container.taskRepository.insertTask(
                    Fixtures.task(dueDate = Fixtures.inHours(4), reminders = listOf(Fixtures.inHours(1), Fixtures.inHours(2))),
                )
            }
            container.habitRepository.insertHabit(Fixtures.habit(reminderMinutes = listOf(480, 1200)))
        }
        wipeAlarms()

        runBlocking { ReminderScheduler.resyncAll(app) }
        val first = app.armedReminders().size
        runBlocking { ReminderScheduler.resyncAll(app) }

        assertEquals(first, app.armedReminders().size)
        // 3 tasks × 2 reminders, one habit alarm (not one per time), morning and evening.
        assertTrue("got $first", first in 9..10)
    }

    // Kept while phones updating from versions that armed one alarm per weekday and time can
    // still have those alarms pending.
    @Test
    fun legacyPerWeekdayHabitAlarms_areCancelledOnce() {
        val habit = Fixtures.habit(reminderMinutes = listOf(Fixtures.minuteOfDay(reminderTime)))
        runBlocking { container.habitRepository.insertHabit(habit) }
        val legacyId = "habit_time_${habit.id}_weekday_3".hashCode()
        val legacy = PendingIntent.getBroadcast(
            app, legacyId, Intent(app, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        app.getSystemService(AlarmManager::class.java)
            .set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 60_000, legacy)
        assertNotNull(app.armedReminder(legacyId))

        runBlocking { ReminderScheduler.resyncAll(app) }

        assertNull(app.armedReminder(legacyId))
        assertTrue(runBlocking { container.settingsRepository.isLegacyHabitAlarmsCleared() })
        assertNotNull(app.armedReminder(NotificationService.habitReminderId(habit.id)))
    }

    @Test
    fun atTheAlarmLimit_theAppWideAlarmsStillHold_andNothingCrashes() {
        CappedAlarmManager.cap = 50
        wipeAlarms()
        runBlocking {
            repeat(80) {
                container.taskRepository.insertTask(
                    Fixtures.task(dueDate = Fixtures.inHours(4), reminders = listOf(Fixtures.inHours(1))),
                )
            }
        }

        runBlocking { ReminderScheduler.resyncAll(app) }

        assertEquals(50, app.allAlarms().size)
        val ids = app.armedReminderIds()
        assertTrue(NotificationService.DAILY_MOTIVATION_ID in ids)
        assertTrue(NotificationService.END_OF_DAY_CHECKUP_ID in ids)
        assertTrue(isMidnightRefreshArmed())
    }

    @Test
    fun bootAndTimezoneBroadcasts_reArmEverything_andOtherBroadcastsDoNothing() {
        val task = Fixtures.task(dueDate = Fixtures.inHours(3), reminders = listOf(Fixtures.inHours(1)))
        runBlocking { container.taskRepository.insertTask(task) }

        listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIMEZONE_CHANGED).forEach { action ->
            wipeAlarms()
            app.sendBroadcast(Intent(action).setClass(app, AlarmReceiver::class.java))
            assertTrue("$action re-arms the task", awaitTrue { task.id.hashCode() in app.armedReminderIds() })
            assertTrue(awaitTrue { isMidnightRefreshArmed() })
        }

        wipeAlarms()
        app.sendBroadcast(Intent("some.other.ACTION").setClass(app, AlarmReceiver::class.java))
        io.github.benji377.timety.testutil.settle(500)
        assertTrue(app.allAlarms().isEmpty())
    }

    @Test
    fun theMidnightRefresh_armsTheNextOne() {
        wipeAlarms()

        app.sendBroadcast(Intent(MidnightWidgetRefresh.ACTION).setClass(app, AlarmReceiver::class.java))

        assertTrue(awaitTrue { isMidnightRefreshArmed() })
        val alarm = app.allAlarms().single()
        val trigger = java.time.Instant.ofEpochMilli(alarm.triggerAtMs).atZone(java.time.ZoneId.systemDefault())
        assertEquals(java.time.LocalDate.now().plusDays(1), trigger.toLocalDate())
        assertEquals(LocalTime.of(0, 0, 30), trigger.toLocalTime())
    }

    private fun isMidnightRefreshArmed() = app.allAlarms().any {
        shadowOf(it.operation ?: return@any false).savedIntent.action == MidnightWidgetRefresh.ACTION
    }
}
