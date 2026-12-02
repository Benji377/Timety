package io.github.benji377.timety.journey

import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.task.MonthlyMode
import io.github.benji377.timety.data.model.task.OccurrenceStatus
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.RecurringTaskWithOccurrences
import io.github.benji377.timety.data.repository.SettingsRepository
import io.github.benji377.timety.services.ReminderScheduler
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Journey 2: recurring tasks, with and without a due time. One is created weekly on two days and
 * followed onto the list, Home and the calendar; another goes through complete, skip, a past
 * round, a rule change to monthly, and deletion.
 */
@RunWith(Parameterized::class)
class RecurringJourneyTest(private val timed: Boolean) : JourneyTest() {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "timed={0}")
        fun configs() = listOf(true, false)
    }

    private val zone = ZoneId.systemDefault()
    private val dueTime = LocalTime.of(8, 0)

    // The reminder time: the due time, or nine o'clock for a task due all day.
    private fun ringsAt(date: LocalDate, time: LocalTime = dueTime): Instant =
        date.atTime(if (timed) time else LocalTime.of(9, 0)).atZone(zone).toInstant()

    private fun recurring(title: String): RecurringTaskWithOccurrences? =
        runBlocking { container.recurringTaskRepository.allRecurringTasks.first() }.firstOrNull { it.task.title == title }

    private fun openRecurringTasks() {
        openTab(BottomNavItem.Tasks)
        tapDesc(str(R.string.recurringTasksTitle))
    }

    private fun weekday(day: DayOfWeek) = day.getDisplayName(TextStyle.SHORT, Locale.getDefault())

    @Test
    fun weeklyOnTwoDays_showsOnTheListHomeAndCalendar() {
        val nextMonday = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY))
        openRecurringTasks()
        tapDesc(str(R.string.commonLabelAdd))
        typeInto(str(R.string.taskDetailsLabelTitle), "Water the plants")
        tapDesc(str(R.string.recurringTaskLabelNextDue), substring = true)
        pickDate(nextMonday)
        if (timed) {
            tapDesc(str(R.string.taskDetailsLabelDueTime))
            pickTime(dueTime, use24Hour = true)
        }
        tap(str(R.string.recurrenceWeekly))
        tapDesc(weekday(DayOfWeek.MONDAY))
        tapDesc(weekday(DayOfWeek.THURSDAY))
        tap(str(R.string.reminderFieldAdd))
        tap(str(if (timed) R.string.taskDetailsReminderOptionOnce else R.string.taskDetailsReminderOptionOnTheDay))
        if (exists(str(R.string.commonLabelClose))) tap(str(R.string.commonLabelClose))
        save()

        assertTrue("the task is saved", awaitTrue { recurring("Water the plants") != null })
        val task = recurring("Water the plants")!!.task
        assertEquals(RecurrenceUnit.WEEK, task.unit)
        assertTrue("Monday and Thursday: ${task.daysOfWeek}", task.daysOfWeek.orEmpty().let { "1" in it && "4" in it })
        assertEquals(timed, task.hasDueTime)
        assertTrue("its reminder is armed for Monday", awaitTrue { DeviceAlarms.hasReminderAt(ringsAt(nextMonday)) })

        expect("Water the plants")
        expect(AppDateFormatUtils.formatDate(nextMonday, SettingsRepository.DEFAULT_DATE_FORMAT), "the card shows the next due date", substring = true)

        pressBack()
        openTab(BottomNavItem.Home)
        tap(str(R.string.homeSectionTasksUpcoming, 1))
        expect("Water the plants", "a round within the week shows on Home")

        tapDesc(str(R.string.commonTooltipCalendar))
        if (nextMonday.month != LocalDate.now().month) tapDesc(str(R.string.commonLabelNext))
        tapLast(nextMonday.dayOfMonth.toString())
        tap(str(R.string.calendarSectionTasks, 1))
        expect("Water the plants", "the calendar lists it on its day")
    }

    @Test
    fun completeSkipAddPastEditAndDelete() {
        val today = LocalDate.now()
        val seeded = RecurringTaskEntity(
            id = "journey-recurring",
            title = "Take out the bins",
            dueDate = if (timed) today.atTime(23, 0).atZone(zone).toInstant() else today.atStartOfDay(zone).toInstant(),
            hasDueTime = timed,
            unit = RecurrenceUnit.DAY,
            reminderOffsetsMinutes = listOf(0),
            createdAt = Instant.now(),
        )
        runBlocking {
            container.recurringTaskRepository.insertTask(seeded)
            ReminderScheduler.create(context).scheduleRecurringTaskReminders(seeded)
        }
        openRecurringTasks()

        tapDesc(str(R.string.recurringTaskCompleteNow))
        expect(str(R.string.recurringTaskCompletedSnackbar, ""), "completing says when it's next", substring = true)
        assertTrue("completing moves it to tomorrow", awaitTrue {
            recurring("Take out the bins")!!.task.dueDate.atZone(zone).toLocalDate() == today.plusDays(1)
        })

        tapDesc(str(R.string.recurringTaskSkipDescription))
        expect(str(R.string.recurringTaskSkippedSnackbar, ""), "skipping says when it's next", substring = true)
        assertTrue("skipping moves it on once more", awaitTrue {
            recurring("Take out the bins")!!.task.dueDate.atZone(zone).toLocalDate() == today.plusDays(2)
        })
        assertTrue("the next round's reminder is armed", awaitTrue { DeviceAlarms.hasReminderAt(ringsAt(today.plusDays(2), LocalTime.of(23, 0))) })

        tap("Take out the bins")
        tap(str(R.string.recurringTaskHistoryAddPast))
        pickDate(today.minusDays(3))
        if (exists(str(R.string.commonLabelConfirm))) tapLast(str(R.string.commonLabelConfirm))
        assertTrue("the past round is logged", awaitTrue { recurring("Take out the bins")!!.log.size == 3 })
        val log = recurring("Take out the bins")!!.log
        assertEquals(1, log.count { it.status == OccurrenceStatus.SKIPPED })

        edit()
        tap(str(R.string.recurrenceMonthly))
        tap(str(R.string.recurringTaskMonthlyOnNth, "", "").trim(), substring = true)
        save()
        assertTrue("the rule is now monthly on a weekday", awaitTrue {
            recurring("Take out the bins")!!.task.let { it.unit == RecurrenceUnit.MONTH && it.monthlyMode == MonthlyMode.NTH_WEEKDAY }
        })

        val armedBefore = recurring("Take out the bins")!!.task.dueDate
        val ring = ringsAt(armedBefore.atZone(zone).toLocalDate(), LocalTime.of(23, 0))
        assertTrue("the monthly round's reminder is armed", awaitTrue { DeviceAlarms.hasReminderAt(ring) })
        delete()
        assertTrue("deleting removes the task and its history", awaitTrue { recurring("Take out the bins") == null })
        assertTrue("and its reminder", awaitTrue {
            !DeviceAlarms.hasReminderAt(ring)
        })
    }
}
