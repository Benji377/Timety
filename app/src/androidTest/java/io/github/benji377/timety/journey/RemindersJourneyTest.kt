package io.github.benji377.timety.journey

import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.form.HabitInput
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.QuickHabitEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.task.TaskWithSubtasks
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.testutil.delete
import io.github.benji377.timety.testutil.edit
import io.github.benji377.timety.testutil.pickTime
import io.github.benji377.timety.testutil.save
import io.github.benji377.timety.testutil.setSlider
import io.github.benji377.timety.ui.navigation.BottomNavItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Journey A: the alarms on the device follow what the user does. A task's reminder through an
 * edit to all day, checking off, reopening and deleting; a habit done twice a day with a reminder;
 * a quick habit switched off, on and deleted. Afterwards only the app-wide alarms are left.
 * The clock stands at nine in the morning ([JourneyTest]).
 */
@RunWith(AndroidJUnit4::class)
class RemindersJourneyTest : JourneyTest() {
    private val zone = ZoneId.systemDefault()
    private val today get() = LocalDate.now()
    private val tomorrow get() = today.plusDays(1)

    private fun at(date: LocalDate, time: LocalTime): Instant = date.atTime(time).atZone(zone).toInstant()

    override suspend fun configure() {
        settings.saveUse24HourFormat(true)
        settings.setHabitInputOn(HabitInput.TIMES_PER_DAY, true)
        val due = at(LocalDate.now().plusDays(1), LocalTime.of(18, 30))
        val task = TaskEntity(
            id = "journey-task",
            title = TASK,
            createdAt = Instant.now(),
            dueAt = due,
            reminders = listOf(due.minus(Duration.ofHours(1))),
        )
        container.taskRepository.insertTask(task)
        container.reminders.scheduleTask(task)
    }

    private fun task(title: String): TaskWithSubtasks? =
        runBlocking { container.taskRepository.allTasks.first() }.firstOrNull { it.task.title == title }

    private fun habit(name: String): HabitEntity? =
        runBlocking { container.habitRepository.allHabits.first() }.firstOrNull { it.name == name }

    private fun quickHabit(): QuickHabitEntity? = runBlocking { container.quickHabitRepository.allQuickHabits.first() }.firstOrNull()

    private fun checkInsToday(name: String): Int {
        val id = habit(name)?.id ?: return 0
        return runBlocking { container.habitRepository.allCompletions.first() }
            .count { it.habitId == id && it.completionDate.atZone(zone).toLocalDate() == today }
    }

    private fun armed(at: Instant, what: String) =
        assertTrue("$what: ${DeviceAlarms.describe()}", awaitTrue { DeviceAlarms.hasReminderAt(at) })

    private fun notArmed(at: Instant, what: String) =
        assertTrue("$what: ${DeviceAlarms.describe()}", awaitTrue { !DeviceAlarms.hasReminderAt(at) })

    @Test
    fun alarmsFollowATaskAHabitAndAQuickHabit_untilOnlyTheAppWideOnesAreLeft() {
        val renamed = "Renew the passport"
        val hourBefore = at(tomorrow, LocalTime.of(17, 30))
        val dayReminder = at(tomorrow, LocalTime.of(9, 0))
        armed(hourBefore, "the seeded reminder is armed")

        openTab(BottomNavItem.Tasks)
        tap(TASK)
        edit()
        typeInto(TASK, renamed)
        // The second clear button, in the time field.
        tapDesc(str(R.string.commonClear), last = true)
        expect(str(R.string.reminderShifted), "a reminder the all-day task can't keep is dropped, and the user is told")
        // The message covers the bottom of the form until it goes.
        expectGone(str(R.string.reminderShifted))
        tap(str(R.string.reminderFieldAdd))
        tap(str(R.string.taskDetailsReminderOptionOnTheDay))
        if (exists(str(R.string.commonLabelClose))) tap(str(R.string.commonLabelClose))
        save()
        assertTrue("clearing the time makes it all day", awaitTrue { task(renamed)?.task?.dueDay != null })
        assertEquals("an all-day reminder rings at nine on the day", listOf(dayReminder), task(renamed)!!.task.reminders)
        armed(dayReminder, "the day reminder is armed")
        notArmed(hourBefore, "the timed one is gone")

        pressBack()
        checkOff(renamed)
        expect(str(R.string.taskFocusLogTitle), "checking off asks to log focus time")
        tap(str(R.string.taskFocusLogSkip))
        assertTrue(awaitTrue { task(renamed)?.task?.isCompleted == true })
        notArmed(dayReminder, "a done task rings no more")

        tap(str(R.string.taskListSectionDone), substring = true)
        checkOff(renamed)
        assertTrue("unchecking reopens it", awaitTrue { task(renamed)?.task?.isCompleted == false })
        armed(dayReminder, "a reopened task rings again")
        tap(renamed)
        delete()
        assertTrue(awaitTrue { task(renamed) == null })
        notArmed(dayReminder, "a deleted task rings no more")
        expect(str(R.string.taskListEmpty), "the list is empty again")

        val eleven = LocalTime.of(11, 0)
        // The Undo of checking off the task would otherwise sit over the Habits + button.
        waitOutSnackbars()
        openTab(BottomNavItem.Habits)
        tapDesc(str(R.string.commonLabelAdd))
        typeInto(str(R.string.habitDetailLabelName), HABIT)
        setSlider(2f)
        tap(str(R.string.reminderFieldAdd))
        tap(str(R.string.habitDetailReminderAddTime))
        pickTime(eleven, use24Hour = true)
        if (exists(str(R.string.commonLabelClose))) tap(str(R.string.commonLabelClose))
        save()
        assertTrue("the habit is saved", awaitTrue { habit(HABIT) != null })
        assertEquals(2, habit(HABIT)!!.timesPerDay)
        armed(at(today, eleven), "today's reminder is armed")

        checkOff(HABIT)
        assertTrue(awaitTrue { checkInsToday(HABIT) == 1 })
        armed(at(today, eleven), "with one check-in left, today still rings")
        checkOff(HABIT)
        assertTrue("the second check-in completes the day", awaitTrue { checkInsToday(HABIT) == 2 })
        armed(at(tomorrow, eleven), "a day that's done rings tomorrow")
        notArmed(at(today, eleven), "not today")

        // Tapping a finished habit takes one check-in back; a new check-in can be undone.
        tap(str(R.string.commonTimeDone), substring = true)
        checkOff(HABIT)
        assertTrue(awaitTrue { checkInsToday(HABIT) == 1 })
        armed(at(today, eleven), "taking a check-in back brings today's reminder back")
        checkOff(HABIT)
        tap(str(R.string.commonLabelUndo))
        assertTrue("undo takes the check-in back", awaitTrue { checkInsToday(HABIT) == 1 })

        tap(HABIT)
        delete(confirm = str(R.string.commonLabelRemove))
        assertTrue(awaitTrue { habit(HABIT) == null })
        notArmed(at(today, eleven), "a deleted habit rings no more")
        notArmed(at(tomorrow, eleven), "not tomorrow either")

        val before = DeviceAlarms.reminders()
        tapDesc(str(R.string.quickHabitsTitle))
        tap(str(R.string.quickHabitAddLabel))
        typeInto(str(R.string.quickHabitNameLabel), "Stand up")
        // The interval field is the second; its label sits above it.
        typeIntoField(1, "2")
        tap(str(R.string.quickHabitUnitHours))
        // The switch next to "All day"; the words alone don't toggle it.
        compose.onAllNodes(isToggleable() and hasAnySibling(hasText(str(R.string.quickHabitAllDayLabel)))).onFirst().performClick()
        tapLast(str(R.string.quickHabitAddLabel))
        assertTrue("the quick habit is saved", awaitTrue { quickHabit() != null })
        assertTrue("its next reminder is armed: ${DeviceAlarms.describe()}", awaitTrue { DeviceAlarms.remindersSince(before).isNotEmpty() })
        assertTrue("within two hours", DeviceAlarms.remindersSince(before).first().isBefore(Instant.now().plusSeconds(2 * 3600L + 60)))

        compose.onAllNodes(isToggleable()).onFirst().performClick()
        assertTrue(awaitTrue { quickHabit()?.isEnabled == false })
        assertTrue("switched off, it doesn't ring", awaitTrue { DeviceAlarms.remindersSince(before).isEmpty() })
        compose.onAllNodes(isToggleable()).onFirst().performClick()
        assertTrue("switched on again, it rings again", awaitTrue { DeviceAlarms.remindersSince(before).isNotEmpty() })
        tapDesc(str(R.string.commonLabelDelete))
        tapLast(str(R.string.commonLabelDelete))
        assertTrue(awaitTrue { quickHabit() == null })
        assertTrue("deleted, it doesn't ring", awaitTrue { DeviceAlarms.remindersSince(before).isEmpty() })
        expect(str(R.string.quickHabitsScreenEmpty))

        val appWide = runBlocking {
            setOf(settings.dailyMotivationTime.get(), settings.endOfDayCheckupTime.get()).map(LocalTime::parse).toSet()
        }
        val left = DeviceAlarms.reminders().map { it.atZone(zone).toLocalTime().withSecond(0).withNano(0) }
        assertTrue("only the app-wide alarms are left: ${DeviceAlarms.describe()}", left.all { it in appWide })
    }

    private companion object {
        const val TASK = "Renew passport"
        const val HABIT = "Floss"
    }
}
