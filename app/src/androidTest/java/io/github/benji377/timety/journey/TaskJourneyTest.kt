package io.github.benji377.timety.journey

import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.form.TaskInput
import io.github.benji377.timety.data.model.task.Priority
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.task.TaskSize
import io.github.benji377.timety.data.model.task.TaskWithSubtasks
import io.github.benji377.timety.data.repository.SettingsRepository
import io.github.benji377.timety.services.ReminderScheduler
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Journey 1: a task from creation to deletion, with everything the editor offers, under 12- and
 * 24-hour time, different date formats, and the Forms presets on and off.
 */
@RunWith(Parameterized::class)
class TaskJourneyTest(private val config: Config) : JourneyTest() {
    data class Config(val use24Hour: Boolean, val datePattern: String, val allInputs: Boolean) {
        override fun toString() = "${if (use24Hour) "24h" else "12h"}, $datePattern, ${if (allInputs) "all inputs" else "default inputs"}"
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun configs() = listOf(
            Config(use24Hour = true, datePattern = SettingsRepository.DEFAULT_DATE_FORMAT, allInputs = false),
            Config(use24Hour = false, datePattern = "yyyy-MM-dd", allInputs = true),
            Config(use24Hour = true, datePattern = "dd.MM.yyyy", allInputs = true),
        )
    }

    override suspend fun configure() {
        settings.saveUse24HourFormat(config.use24Hour)
        settings.saveDateFormat(config.datePattern)
        if (config.allInputs) TaskInput.entries.forEach { settings.setTaskInputOn(it, true) }
    }

    private val tomorrow = LocalDate.now().plusDays(1)
    private val dueTime = LocalTime.of(18, 30)
    private val due get() = tomorrow.atTime(dueTime).atZone(ZoneId.systemDefault()).toInstant()

    private fun task(title: String): TaskWithSubtasks? =
        runBlocking { container.taskRepository.allTasks.first() }.firstOrNull { it.task.title == title }

    private fun date(date: LocalDate) = AppDateFormatUtils.formatDate(date, config.datePattern)
    private fun time(time: LocalTime) = AppDateFormatUtils.formatTime(time, config.use24Hour)

    @Test
    fun createWithEverything_thenViewIt() {
        openTab(BottomNavItem.Tasks)
        startNewTask("Pack for the trip")
        typeInto(str(R.string.taskDetailsLabelDescription), "Passport and charger")

        tapDesc(str(R.string.tagPickerChoose))
        tap(str(R.string.focusTagsLabelAdd))
        typeInto(str(R.string.focusTagsLabelName), "Travel")
        tapLast(str(R.string.focusTagsLabelAdd))
        expect("Travel")
        dismiss()

        if (config.allInputs) {
            tapDesc(str(R.string.taskPriorityHigh))
            tapDesc(str(R.string.taskSizeLarge))
        }

        tapDesc(str(R.string.taskDetailsLabelDueDateSet))
        pickDate(tomorrow)
        tapDesc(str(R.string.taskDetailsLabelDueTime))
        pickTime(dueTime, config.use24Hour)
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

        assertTrue("the task is saved", awaitTrue { task("Pack for the trip") != null })
        val saved = task("Pack for the trip")!!
        assertEquals("Passport and charger", saved.task.description)
        assertEquals(due, saved.task.dueDate)
        assertTrue(saved.task.hasDueTime)
        assertEquals(listOf("Passport", "Charger"), saved.subtasks.sortedBy { it.sortOrder }.map { it.title })
        assertEquals(
            setOf(due.minus(Duration.ofHours(1)), due.minus(Duration.ofMinutes(30))),
            saved.task.reminders.toSet(),
        )
        if (config.allInputs) {
            assertEquals(Priority.HIGH, saved.task.priority)
            assertEquals(TaskSize.LARGE, saved.task.size)
        }
        assertTrue("both reminders are armed", awaitTrue {
            DeviceAlarms.hasReminderAt(due.minus(Duration.ofHours(1))) && DeviceAlarms.hasReminderAt(due.minus(Duration.ofMinutes(30)))
        })

        tap("Pack for the trip")
        expect(str(R.string.taskDetailsTitleDetails), "a saved task opens in view mode")
        expect("Passport and charger")
        expect("Travel")
        expect(date(tomorrow))
        expect(time(dueTime))

        pressBack()
        expect(str(R.string.taskListSectionUpcoming), substring = true)
        expect("0/2", "the list shows the checklist progress")
        expect(date(tomorrow), "the list shows the due date in the chosen format")
    }

    @Test
    fun editToAllDay_checkOff_reopen_andDelete() {
        val created = TaskEntity(
            id = "journey-task",
            title = "Renew passport",
            createdAt = Instant.now(),
            dueDate = due,
            hasDueTime = true,
            reminders = listOf(due.minus(Duration.ofHours(1))),
        )
        runBlocking {
            container.taskRepository.insertTask(created)
            ReminderScheduler.create(context).scheduleTaskReminders(created)
        }
        openTab(BottomNavItem.Tasks)
        tap("Renew passport")
        edit()
        typeInto("Renew passport", "Renew the passport")
        // The second clear button, in the time field.
        tapDesc(str(R.string.commonClear), last = true)
        expect(str(R.string.reminderShifted), "a reminder the all-day task can't keep is dropped, and the user is told")
        // The message covers the bottom of the form until it goes.
        expectGone(str(R.string.reminderShifted))
        tap(str(R.string.reminderFieldAdd))
        expect(str(R.string.reminderSheetDueAllDay, date(tomorrow), time(LocalTime.of(9, 0))), "the sheet says when day reminders arrive")
        tap(str(R.string.taskDetailsReminderOptionOnTheDay))
        if (exists(str(R.string.commonLabelClose))) tap(str(R.string.commonLabelClose))
        save()
        assertTrue("clearing the time makes it all day", awaitTrue { task("Renew the passport")?.task?.hasDueTime == false })
        expect(str(R.string.taskDetailsLabelAllDay))

        val reminders = task("Renew the passport")!!.task.reminders
        assertEquals(
            "an all-day reminder rings at nine on the day",
            listOf(tomorrow.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant()),
            reminders,
        )
        assertTrue("its reminders are armed", awaitTrue { reminders.all(DeviceAlarms::hasReminderAt) })

        pressBack()
        checkOff("Renew the passport")
        expect(str(R.string.taskFocusLogTitle), "checking off asks to log focus time")
        tap(str(R.string.taskFocusLogSkip))
        assertTrue(awaitTrue { task("Renew the passport")?.task?.isCompleted == true })
        assertTrue("a done task rings no more", awaitTrue { reminders.none(DeviceAlarms::hasReminderAt) })

        tap(str(R.string.taskListSectionDone), substring = true)
        checkOff("Renew the passport")
        assertTrue("unchecking reopens it", awaitTrue { task("Renew the passport")?.task?.isCompleted == false })

        tap("Renew the passport")
        delete()
        assertTrue(awaitTrue { task("Renew the passport") == null })
        assertNull(task("Renew passport"))
        expect(str(R.string.taskListEmpty), "the list is empty again")
    }
}
