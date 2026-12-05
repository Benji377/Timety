package io.github.benji377.timety.uiflow

import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.form.TaskInput
import io.github.benji377.timety.data.model.task.Priority
import io.github.benji377.timety.data.model.task.TaskSize
import io.github.benji377.timety.data.model.task.TaskWithSubtasks
import io.github.benji377.timety.sweep.SweepTest
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.edit
import io.github.benji377.timety.testutil.pickDate
import io.github.benji377.timety.testutil.pickTime
import io.github.benji377.timety.testutil.save
import io.github.benji377.timety.testutil.startNewTask
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * A task through the editor with everything it offers, in 12- and 24-hour time and two date
 * formats: created through the pickers, seen in view mode and on its tile, then made all day.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
class TaskEditorFlowTest(private val use24Hour: Boolean, private val datePattern: String) : SweepTest() {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "24h={0}, {1}")
        fun formats() = listOf(arrayOf<Any>(true, "dd.MM.yyyy"), arrayOf<Any>(false, "yyyy-MM-dd"))
    }

    private val zone = ZoneId.systemDefault()
    private val tomorrow get() = LocalDate.now(container.clock).plusDays(1)
    private val dueTime = LocalTime.of(18, 30)

    private fun task(title: String): TaskWithSubtasks? =
        drive { container.taskRepository.allTasks.first() }.firstOrNull { it.task.title == title }

    private fun date(date: LocalDate) = AppDateFormatUtils.formatDate(date, datePattern)
    private fun time(time: LocalTime) = AppDateFormatUtils.formatTime(time, use24Hour)

    @Test
    fun createWithEverything_viewIt_thenMakeItAllDay() {
        val due = tomorrow.atTime(dueTime).atZone(zone).toInstant()
        drive {
            container.settingsRepository.saveUse24HourFormat(use24Hour)
            container.settingsRepository.saveDateFormat(datePattern)
            TaskInput.entries.forEach { container.settingsRepository.setTaskInputOn(it, true) }
        }
        launch(seed = false)
        openTab(BottomNavItem.Tasks)
        startNewTask("Pack for the trip")
        typeInto(str(R.string.taskDetailsLabelDescription), "Passport and charger")

        tapDesc(str(R.string.tagPickerChoose))
        tap(str(R.string.focusTagsLabelAdd))
        typeInto(str(R.string.focusTagsLabelName), "Travel")
        tapLast(str(R.string.focusTagsLabelAdd))
        expect("Travel")
        dismiss()

        tapDesc(str(R.string.taskPriorityHigh))
        tapDesc(str(R.string.taskSizeLarge))

        tap(str(R.string.taskDetailsLabelDueDateSet))
        pickDate(tomorrow)
        tapDesc(str(R.string.taskDetailsLabelDueTime))
        pickTime(dueTime, use24Hour)
        expect(time(dueTime), "the due time shows in its field")

        tap(str(R.string.reminderFieldAdd))
        tap(str(R.string.taskDetailsReminderOptionHour))
        if (exists(str(R.string.commonLabelClose))) tap(str(R.string.commonLabelClose))
        tapDesc(str(R.string.reminderFieldLabel))
        tap(str(R.string.taskDetailsReminderOptionHalfHour))
        if (exists(str(R.string.commonLabelClose))) tap(str(R.string.commonLabelClose))

        typeInto(str(R.string.taskDetailsLabelSubtaskHint), "Passport")
        tapDesc(str(R.string.commonLabelAdd))
        typeInto(str(R.string.taskDetailsLabelSubtaskHint), "Charger")
        tapDesc(str(R.string.commonLabelAdd))
        save()

        val saved = task("Pack for the trip")!!
        assertEquals("Passport and charger", saved.task.description)
        assertEquals(due, saved.task.dueDate)
        assertTrue(saved.task.hasDueTime)
        assertEquals(Priority.HIGH, saved.task.priority)
        assertEquals(TaskSize.LARGE, saved.task.size)
        assertEquals(listOf("Passport", "Charger"), saved.subtasks.sortedBy { it.sortOrder }.map { it.title })
        assertEquals(
            setOf(due.minus(Duration.ofHours(1)), due.minus(Duration.ofMinutes(30))),
            saved.task.reminders.toSet(),
        )

        tap("Pack for the trip")
        expect(str(R.string.taskDetailsTitleDetails), "a saved task opens in view mode")
        expect("Passport and charger")
        expect("Travel")
        expect(date(tomorrow), substring = true)
        expect(time(dueTime), substring = true)
        pressBack()
        expect(str(R.string.taskListSectionUpcoming), substring = true)
        expect("0/2", "the tile shows the checklist progress")
        expect(date(tomorrow), "the tile shows the due date in the chosen format", substring = true)

        tap("Pack for the trip")
        edit()
        // The second clear button, in the time field.
        tapDesc(str(R.string.commonClear), last = true)
        expect(str(R.string.reminderShifted), "reminders the all-day task can't keep are dropped, and the user is told")
        tap(str(R.string.reminderFieldAdd))
        expect(
            str(R.string.reminderSheetDueAllDay, date(tomorrow), time(LocalTime.of(9, 0))),
            "the sheet says when day reminders arrive",
        )
        tap(str(R.string.taskDetailsReminderOptionOnTheDay))
        if (exists(str(R.string.commonLabelClose))) tap(str(R.string.commonLabelClose))
        save()
        val allDay = task("Pack for the trip")!!.task
        assertFalse("clearing the time makes it all day", allDay.hasDueTime)
        assertEquals(
            "an all-day reminder rings at nine on the day",
            listOf(tomorrow.atTime(9, 0).atZone(zone).toInstant()),
            allDay.reminders,
        )
        expect(str(R.string.taskDetailsLabelAllDay))
    }
}
