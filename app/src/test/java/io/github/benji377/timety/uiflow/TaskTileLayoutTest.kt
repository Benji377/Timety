package io.github.benji377.timety.uiflow

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.data.model.form.FormSkeleton
import io.github.benji377.timety.data.model.form.TaskInput
import io.github.benji377.timety.data.model.tag.TagEntity
import io.github.benji377.timety.data.model.task.Priority
import io.github.benji377.timety.data.model.task.RecurrenceUnit
import io.github.benji377.timety.data.model.task.RecurringTaskEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.data.model.task.TaskSize
import io.github.benji377.timety.ui.components.task.RecurringTaskListTile
import io.github.benji377.timety.ui.components.task.TaskListTile
import io.github.benji377.timety.ui.theme.TimetyTheme
import io.github.benji377.timety.ui.utils.AppUtils
import io.github.benji377.timety.ui.utils.DateFormatSettings
import io.github.benji377.timety.ui.utils.LocalTaskSkeleton
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import io.github.benji377.timety.util.task.Due
import io.github.benji377.timety.util.task.RecurringStatus
import io.github.benji377.timety.util.task.withDue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The task tiles' layout across Settings > Forms: priority and effort chips follow the input's
 * switch and the task's values, the due date and time sit in the corner, the checklist bar only
 * shows when it has the line to itself, and tags stop at three.
 */
@RunWith(AndroidJUnit4::class)
class TaskTileLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone = ZoneId.systemDefault()
    private val dateFmt = DateFormatSettings()

    // A fixed day far from today, so the tile shows the plain task color and the test doesn't
    // depend on the clock.
    private val dueAt = LocalDateTime.of(2030, 3, 14, 18, 30).atZone(zone).toInstant()
    private val allDay = LocalDate.of(2030, 3, 14).atStartOfDay(zone).toInstant()

    private val inputsOn = FormSkeleton(TaskInput.entries.toSet())
    private val priorityEffortOff = FormSkeleton(TaskInput.entries.toSet() - TaskInput.PRIORITY_EFFORT)

    private fun str(resId: Int) = context.getString(resId)
    private fun priority(p: Priority) = str(AppUtils.priorityLabel(p))
    private fun size(s: TaskSize) = str(AppUtils.sizeLabel(s))
    private fun date(at: Instant) = AppDateFormatUtils.formatDate(at, dateFmt.dateFormatCode)
    private fun time(at: Instant) = AppDateFormatUtils.formatTime(at, dateFmt.use24HourFormat)

    private fun count(text: String) =
        compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().size

    private fun progressBars() = compose.onAllNodes(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),
        useUnmergedTree = true,
    ).fetchSemanticsNodes().size

    private fun task(
        priority: Priority = Priority.MEDIUM,
        size: TaskSize = TaskSize.MEDIUM,
        due: Instant? = dueAt,
        hasDueTime: Boolean = true,
    ) = TaskEntity(
        id = "task",
        title = "Errand",
        priority = priority,
        size = size,
        createdAt = Instant.EPOCH,
    ).withDue(due?.let { Due(it, hasDueTime) })

    private fun show(skeleton: FormSkeleton<TaskInput>, content: @Composable () -> Unit) {
        compose.setContent {
            TimetyTheme(darkTheme = false) {
                CompositionLocalProvider(LocalTaskSkeleton provides skeleton, content = content)
            }
        }
        compose.waitForIdle()
    }

    private fun showTask(
        task: TaskEntity,
        skeleton: FormSkeleton<TaskInput> = inputsOn,
        subtasksDone: Int = 0,
        subtasksTotal: Int = 0,
        tags: List<TagEntity> = emptyList(),
    ) = show(skeleton) {
        TaskListTile(
            task = task,
            onToggleCompleted = {},
            onTap = {},
            subtasksCompleted = subtasksDone,
            subtasksTotal = subtasksTotal,
            tags = tags,
            use24HourFormat = dateFmt.use24HourFormat,
            dateFormatCode = dateFmt.dateFormatCode,
        )
    }

    @Test
    fun priorityEffortOn_showsTheChipsEvenAtTheirDefaults() {
        showTask(task(), inputsOn)
        // Medium is both the priority and the effort label.
        assertEquals(2, count(priority(Priority.MEDIUM)))
        assertEquals(1, count(AppUtils.getSizeEmoji(TaskSize.MEDIUM)))
    }

    @Test
    fun priorityEffortOff_hidesTheChipsAtTheirDefaults() {
        showTask(task(), priorityEffortOff)
        assertEquals(0, count(priority(Priority.MEDIUM)))
        assertEquals(0, count(AppUtils.getSizeEmoji(TaskSize.MEDIUM)))
    }

    @Test
    fun priorityEffortOff_stillShowsChipsForATaskThatHasThem() {
        showTask(task(priority = Priority.VERY_HIGH, size = TaskSize.SMALL), priorityEffortOff)
        assertEquals(1, count(priority(Priority.VERY_HIGH)))
        assertEquals(1, count(size(TaskSize.SMALL)))
    }

    @Test
    fun dueCorner_showsTheDateAndTimeOnTwoLines() {
        showTask(task())
        assertEquals(1, count(date(dueAt)))
        assertEquals(1, count(time(dueAt)))
    }

    @Test
    fun dueCorner_allDayTask_showsOnlyTheDate() {
        showTask(task(due = allDay, hasDueTime = false))
        assertEquals(1, count(date(allDay)))
        assertEquals(0, count(time(allDay)))
    }

    @Test
    fun noDueDate_showsNoCorner() {
        showTask(task(due = null))
        assertEquals(0, count(date(dueAt)))
    }

    @Test
    fun checklistAlone_getsTheFullBar() {
        showTask(task(), priorityEffortOff, subtasksDone = 2, subtasksTotal = 5)
        assertEquals(1, count("2/5"))
        assertEquals(1, progressBars())
    }

    @Test
    fun checklistBesideTheChips_showsOnlyTheCount() {
        showTask(task(), inputsOn, subtasksDone = 2, subtasksTotal = 5)
        assertEquals(1, count("2/5"))
        assertEquals(0, progressBars())
    }

    @Test
    fun tags_showTheFirstThreeAndCountTheRest() {
        val tags = (1..5).map { TagEntity(id = "t$it", name = "Tag $it", colorValue = 0xFF2196F3.toInt()) }
        showTask(task(), tags = tags)
        (1..3).forEach { assertEquals(1, count("Tag $it")) }
        assertEquals(0, count("Tag 4"))
        assertEquals(1, count("+2"))
    }

    @Test
    fun recurringTile_followsTheSameRules() {
        val recurring = RecurringTaskEntity(
            id = "rent",
            title = "Pay rent",
            priority = Priority.HIGH,
            size = TaskSize.LARGE,
            dueDate = allDay,
            hasDueTime = false,
            unit = RecurrenceUnit.MONTH,
            createdAt = Instant.EPOCH,
        )
        show(priorityEffortOff) {
            RecurringTaskListTile(task = recurring, status = RecurringStatus.UPCOMING, onComplete = {}, onTap = {})
        }
        assertEquals(1, count(priority(Priority.HIGH)))
        assertEquals(1, count(size(TaskSize.LARGE)))
        assertEquals(1, count(date(allDay)))
        assertEquals(0, count(time(allDay)))
    }
}
