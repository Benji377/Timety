package io.github.benji377.timety.journey

import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.form.TaskInput
import io.github.benji377.timety.data.model.task.MonthlyMode
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.TaskWindowUnit
import io.github.benji377.timety.data.repository.SettingsRepository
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
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * Journey 2, every rule: each repeat the editor offers is saved as picked, and the list shows the
 * first due date. The daily one also gets a window of its own.
 */
@RunWith(Parameterized::class)
class RecurrenceRuleJourneyTest(private val rule: Rule) : JourneyTest() {
    /** A rule the user picks, with a first due date that offers it. */
    enum class Rule(val firstDue: () -> LocalDate) {
        DAILY_WITH_WINDOW({ LocalDate.now().plusDays(2) }),
        MONTHLY_ON_A_DAY({ LocalDate.now().plusMonths(1).withDayOfMonth(15) }),
        MONTHLY_ON_THE_LAST_FRIDAY({ LocalDate.now().plusMonths(1).with(TemporalAdjusters.lastInMonth(DayOfWeek.FRIDAY)) }),
        YEARLY({ LocalDate.now().plusDays(30) }),
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun configs() = Rule.entries.toList()
    }

    override suspend fun configure() {
        settings.setTaskInputOn(TaskInput.WINDOW, true)
    }

    private fun saved(): RecurringTaskEntity? =
        runBlocking { container.recurringTaskRepository.allRecurringTasks.first() }.firstOrNull()?.task

    @Test
    fun theRuleIsSavedAsPicked_andTheListShowsTheFirstDate() {
        val due = rule.firstDue()
        openTab(BottomNavItem.Tasks)
        tapDesc(str(R.string.recurringTasksTitle))
        tapDesc(str(R.string.commonLabelAdd))
        typeInto(str(R.string.taskDetailsLabelTitle), "Repeat ${rule.name.lowercase()}")
        tapDesc(str(R.string.recurringTaskLabelNextDue), substring = true)
        pickDate(due)

        when (rule) {
            Rule.DAILY_WITH_WINDOW -> {
                tap(str(R.string.recurrenceDaily))
                tap(str(R.string.recurringTaskWindowCustom))
                typeInto(str(R.string.recurringTaskWindowAmount), "2")
            }
            Rule.MONTHLY_ON_A_DAY -> {
                tap(str(R.string.recurrenceMonthly))
                tap(str(R.string.recurringTaskMonthlyOnDay, 15))
            }
            Rule.MONTHLY_ON_THE_LAST_FRIDAY -> {
                tap(str(R.string.recurrenceMonthly))
                tap(str(R.string.recurringTaskMonthlyOnNth, str(R.string.recurrenceOrdinalLast), str(R.string.commonWeekdayFri)))
            }
            Rule.YEARLY -> tap(str(R.string.recurrenceYearly))
        }
        save()

        assertTrue("the task is saved", awaitTrue { saved() != null })
        val task = saved()!!
        assertEquals(due, task.dueDate.atZone(ZoneId.systemDefault()).toLocalDate())
        when (rule) {
            Rule.DAILY_WITH_WINDOW -> {
                assertEquals(RecurrenceUnit.DAY, task.unit)
                assertEquals("a window of its own", TaskWindowUnit.DAY to 2, task.windowUnit to task.windowAmount)
            }
            Rule.MONTHLY_ON_A_DAY -> {
                assertEquals(RecurrenceUnit.MONTH, task.unit)
                assertEquals(MonthlyMode.DAY_OF_MONTH, task.monthlyMode)
            }
            Rule.MONTHLY_ON_THE_LAST_FRIDAY -> {
                assertEquals(RecurrenceUnit.MONTH, task.unit)
                assertEquals(MonthlyMode.NTH_WEEKDAY, task.monthlyMode)
                assertEquals(RecurringTaskEntity.LAST_ORDINAL, task.monthlyOrdinal)
                assertEquals(DayOfWeek.FRIDAY.value, task.monthlyWeekday)
            }
            Rule.YEARLY -> assertEquals(RecurrenceUnit.YEAR, task.unit)
        }
        expect(AppDateFormatUtils.formatDate(due, SettingsRepository.DEFAULT_DATE_FORMAT), "the card shows the first due date", substring = true)
    }
}
