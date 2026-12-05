package io.github.benji377.timety.uiflow

import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.form.TaskInput
import io.github.benji377.timety.data.model.task.MonthlyMode
import io.github.benji377.timety.data.model.task.OccurrenceStatus
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.RecurringTaskWithOccurrences
import io.github.benji377.timety.data.model.task.TaskWindowUnit
import io.github.benji377.timety.data.repository.SettingsRepository
import io.github.benji377.timety.sweep.SweepTest
import io.github.benji377.timety.testutil.delete
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.edit
import io.github.benji377.timety.testutil.pickDate
import io.github.benji377.timety.testutil.pickTime
import io.github.benji377.timety.testutil.save
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Recurring tasks through the editor: a weekly one followed onto the list, Home and the calendar,
 * every repeat rule saved as picked, and one task through complete, skip, a past round, a rule
 * change and deletion.
 */
class RecurringEditorFlowTest : SweepTest() {
    private val zone = ZoneId.systemDefault()
    private val today get() = LocalDate.now(container.clock)

    /** Ten in the morning today, so a task due tonight is still ahead. */
    @Before
    fun morning() {
        container.clock.travelTo(LocalDate.now(container.clock).atTime(10, 0).atZone(zone).toInstant())
    }

    private fun recurring(title: String): RecurringTaskWithOccurrences? =
        drive { container.recurringTaskRepository.allRecurringTasks.first() }.firstOrNull { it.task.title == title }

    private fun openRecurringTasks() {
        openTab(BottomNavItem.Tasks)
        tapDesc(str(R.string.recurringTasksTitle))
    }

    private fun weekday(day: DayOfWeek) = day.getDisplayName(TextStyle.SHORT, Locale.getDefault())
    private fun shown(date: LocalDate) = AppDateFormatUtils.formatDate(date, SettingsRepository.DEFAULT_DATE_FORMAT)

    private fun startNew(title: String, due: LocalDate) {
        tapDesc(str(R.string.commonLabelAdd))
        typeInto(str(R.string.taskDetailsLabelTitle), title)
        tapDesc(str(R.string.recurringTaskLabelNextDue), substring = true)
        pickDate(due)
    }

    @Test
    fun weeklyOnTwoDays_showsOnTheListHomeAndCalendar() {
        val nextMonday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
        launch(seed = false)
        openRecurringTasks()
        startNew("Water the plants", nextMonday)
        tapDesc(str(R.string.taskDetailsLabelDueTime))
        pickTime(LocalTime.of(8, 0), use24Hour = true)
        tap(str(R.string.recurrenceWeekly))
        tapDesc(weekday(DayOfWeek.MONDAY))
        tapDesc(weekday(DayOfWeek.THURSDAY))
        tap(str(R.string.reminderFieldAdd))
        tap(str(R.string.taskDetailsReminderOptionOnce))
        if (exists(str(R.string.commonLabelClose))) tap(str(R.string.commonLabelClose))
        save()

        val task = recurring("Water the plants")!!.task
        assertEquals(RecurrenceUnit.WEEK, task.unit)
        assertTrue("Monday and Thursday: ${task.daysOfWeek}", task.daysOfWeek.orEmpty().let { "1" in it && "4" in it })
        assertTrue(task.hasDueTime)
        assertEquals(listOf(0), task.reminderOffsetsMinutes)
        expect(shown(nextMonday), "the card shows the next due date", substring = true)

        pressBack()
        openTab(BottomNavItem.Home)
        tap(str(R.string.homeSectionTasksUpcoming, 1))
        expect("Water the plants", "a round within the week shows on Home")

        tapDesc(str(R.string.commonTooltipCalendar))
        if (nextMonday.month != today.month) tapDesc(str(R.string.commonLabelNext))
        tapLast(nextMonday.dayOfMonth.toString())
        tap(str(R.string.calendarSectionTasks, 1))
        expect("Water the plants", "the calendar lists it on its day")
    }

    @Test
    fun everyRule_isSavedAsPicked_andItsCardShowsTheFirstDate() {
        drive { container.settingsRepository.setTaskInputOn(TaskInput.WINDOW, true) }
        launch(seed = false)
        openRecurringTasks()

        val daily = today.plusDays(2)
        startNew("Water the garden", daily)
        tap(str(R.string.recurrenceDaily))
        tap(str(R.string.recurringTaskWindowCustom))
        typeInto(str(R.string.recurringTaskWindowAmount), "2")
        save()
        recurring("Water the garden")!!.task.let {
            assertEquals(daily, it.dueDate.atZone(zone).toLocalDate())
            assertEquals(RecurrenceUnit.DAY, it.unit)
            assertEquals("a window of its own", TaskWindowUnit.DAY to 2, it.windowUnit to it.windowAmount)
        }
        expect(shown(daily), substring = true)

        val fifteenth = today.plusMonths(1).withDayOfMonth(15)
        startNew("Pay rent", fifteenth)
        tap(str(R.string.recurrenceMonthly))
        tap(str(R.string.recurringTaskMonthlyOnDay, 15))
        save()
        recurring("Pay rent")!!.task.let {
            assertEquals(fifteenth, it.dueDate.atZone(zone).toLocalDate())
            assertEquals(RecurrenceUnit.MONTH to MonthlyMode.DAY_OF_MONTH, it.unit to it.monthlyMode)
        }
        expect(shown(fifteenth), substring = true)

        val lastFriday = today.plusMonths(1).with(TemporalAdjusters.lastInMonth(DayOfWeek.FRIDAY))
        startNew("Team lunch", lastFriday)
        tap(str(R.string.recurrenceMonthly))
        tap(str(R.string.recurringTaskMonthlyOnNth, str(R.string.recurrenceOrdinalLast), str(R.string.commonWeekdayFri)))
        save()
        recurring("Team lunch")!!.task.let {
            assertEquals(lastFriday, it.dueDate.atZone(zone).toLocalDate())
            assertEquals(RecurrenceUnit.MONTH to MonthlyMode.NTH_WEEKDAY, it.unit to it.monthlyMode)
            assertEquals(RecurringTaskEntity.LAST_ORDINAL to DayOfWeek.FRIDAY.value, it.monthlyOrdinal to it.monthlyWeekday)
        }
        expect(shown(lastFriday), substring = true)

        val yearly = today.plusDays(30)
        startNew("Renew insurance", yearly)
        tap(str(R.string.recurrenceYearly))
        save()
        recurring("Renew insurance")!!.task.let {
            assertEquals(yearly, it.dueDate.atZone(zone).toLocalDate())
            assertEquals(RecurrenceUnit.YEAR, it.unit)
        }
        expect(shown(yearly), substring = true)
    }

    @Test
    fun completeSkipAPastRoundEditToMonthlyAndDelete() {
        drive {
            container.recurringTaskRepository.insertTask(
                RecurringTaskEntity(
                    id = "bins",
                    title = BINS,
                    dueDate = today.atTime(23, 0).atZone(zone).toInstant(),
                    unit = RecurrenceUnit.DAY,
                    reminderOffsetsMinutes = listOf(0),
                    createdAt = container.clock.instant(),
                ),
            )
        }
        launch(seed = false)
        openRecurringTasks()

        tapDesc(str(R.string.recurringTaskCompleteNow))
        expect(str(R.string.recurringTaskCompletedSnackbar, ""), "completing says when it's next", substring = true)
        assertEquals("completing moves it to tomorrow", today.plusDays(1), recurring(BINS)!!.task.dueDate.atZone(zone).toLocalDate())
        tapDesc(str(R.string.recurringTaskSkipDescription))
        expect(str(R.string.recurringTaskSkippedSnackbar, ""), "skipping says when it's next", substring = true)
        assertEquals("skipping moves it on once more", today.plusDays(2), recurring(BINS)!!.task.dueDate.atZone(zone).toLocalDate())

        tap(BINS)
        tap(str(R.string.recurringTaskHistoryAddPast))
        pickDate(today.minusDays(3))
        if (exists(str(R.string.commonLabelConfirm))) tapLast(str(R.string.commonLabelConfirm))
        val log = recurring(BINS)!!.log
        assertEquals("the past round is logged", 3, log.size)
        assertEquals(1, log.count { it.status == OccurrenceStatus.SKIPPED })

        edit()
        tap(str(R.string.recurrenceMonthly))
        tap(str(R.string.recurringTaskMonthlyOnNth, "", "").trim(), substring = true)
        save()
        recurring(BINS)!!.task.let {
            assertEquals("the rule is now monthly on a weekday", RecurrenceUnit.MONTH to MonthlyMode.NTH_WEEKDAY, it.unit to it.monthlyMode)
        }

        delete()
        assertNull("deleting removes the task and its history", recurring(BINS))
    }

    private companion object {
        const val BINS = "Take out the bins"
    }
}
