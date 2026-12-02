package io.github.benji377.timety.ui.viewmodel

import android.app.Application
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.tag.TaggedItemType
import io.github.benji377.timety.data.model.task.RecurringSubtaskEntity
import io.github.benji377.timety.data.model.task.SubtaskEntity
import io.github.benji377.timety.data.model.user.UserProfileEntity
import io.github.benji377.timety.data.repository.CheckInChange
import io.github.benji377.timety.data.repository.StackRenameResult
import io.github.benji377.timety.testutil.Fixtures
import io.github.benji377.timety.testutil.TestApplicationRule
import io.github.benji377.timety.testutil.TestViewModels
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.testutil.get
import io.github.benji377.timety.testutil.settle
import io.github.benji377.timety.testutil.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/**
 * The view models' own logic, checked through what ends up stored: goals completing and
 * reopening, tags reused by name, habit reorders and stacks, checklists, pins and backdated rounds.
 */
@RunWith(RobolectricTestRunner::class)
class ViewModelLogicTest {
    @get:Rule
    val appRule = TestApplicationRule()

    private val container get() = appRule.container
    private lateinit var viewModels: TestViewModels
    private val collectors = mutableListOf<Job>()

    @Before
    fun setUp() {
        viewModels = TestViewModels(appRule.app as Application, appRule.container)
    }

    @After
    fun tearDown() {
        collectors.forEach { it.cancel() }
        viewModels.clear()
    }

    /** Keeps a `WhileSubscribed` flow hot, the way a screen collecting it does. */
    private fun keepHot(flow: Flow<*>) {
        collectors += CoroutineScope(Dispatchers.IO).launch { flow.collect {} }
    }

    // Goals.

    @Test
    fun goal_completesWhenEntriesReachTheTarget_andReopensWhenOneIsDeleted() {
        val vm = viewModels.get<GoalViewModel>()
        val goal = Fixtures.goal(target = 5)
        vm.addGoal(goal)
        assertTrue(awaitTrue { goalOf(goal.id) != null })

        vm.addEntry(goal.id, 3, Instant.now().minus(Duration.ofDays(2)))
        vm.addEntry(goal.id, 0, Instant.now())
        assertTrue(awaitTrue { goalOf(goal.id)!!.entries.size == 1 })
        settle()
        assertNull("3 of 5 is not done", goalOf(goal.id)!!.goal.completedAt)

        vm.addEntry(goal.id, 2, Instant.now())
        assertTrue("5 of 5 completes it", awaitTrue { goalOf(goal.id)!!.goal.completedAt != null })

        vm.deleteEntry(goalOf(goal.id)!!.entries.maxBy { it.timestamp })
        assertTrue("back below target reopens it", awaitTrue { goalOf(goal.id)!!.goal.completedAt == null })
    }

    @Test
    fun goal_raisingTheTarget_reopensIt_andTagsAndDeleteStick() {
        val vm = viewModels.get<GoalViewModel>()
        val tag = runBlocking { container.tagRepository.getOrCreateTag(io.github.benji377.timety.data.model.tag.TagEntity(Fixtures.id(), "Health", 0)) }
        val goal = Fixtures.goal(target = 2)
        vm.addGoal(goal, setOf(tag.id))
        assertTrue(awaitTrue { goalOf(goal.id) != null })
        vm.addEntry(goal.id, 2, Instant.now())
        assertTrue(awaitTrue { goalOf(goal.id)!!.goal.completedAt != null })

        vm.updateGoal(goalOf(goal.id)!!.goal.copy(targetValue = 10))
        assertTrue(awaitTrue { goalOf(goal.id)!!.goal.completedAt == null && goalOf(goal.id)!!.goal.targetValue == 10 })
        assertTrue(awaitTrue { tagsOf(TaggedItemType.GOAL, goal.id) == listOf("Health") })

        vm.deleteGoal(goal)
        assertTrue(awaitTrue { goalOf(goal.id) == null })
    }

    private fun goalOf(id: String) = runBlocking { container.goalRepository.getGoalWithEntriesById(id) }

    private fun tagsOf(type: TaggedItemType, id: String) =
        container.tagRepository.tagsByItem(type).value()[id].orEmpty().map { it.name }

    // Tags.

    @Test
    fun tags_areReusedByName_trimmedOnRename_andCountedPerUse() {
        val vm = viewModels.get<TagViewModel>()
        keepHot(vm.usageCounts)
        var first: io.github.benji377.timety.data.model.tag.TagEntity? = null
        var second: io.github.benji377.timety.data.model.tag.TagEntity? = null

        vm.createTag("  Work ", 1) { first = it }
        assertTrue(awaitTrue { first != null })
        vm.createTag("work", 2) { second = it }
        assertTrue(awaitTrue { second != null })
        assertEquals("the same name, any case, is the same tag", first!!.id, second!!.id)
        assertEquals("Work", first!!.name)

        val task = Fixtures.task()
        runBlocking {
            container.taskRepository.insertTask(task)
            container.tagRepository.setItemTags(TaggedItemType.TASK, task.id, setOf(first!!.id))
        }
        assertTrue(awaitTrue { vm.usageCounts.value[first!!.id] == 1 })

        vm.updateTag(first!!.copy(name = " Office  "))
        assertTrue(awaitTrue { container.tagRepository.allTags.value().single().name == "Office" })

        vm.deleteTag(first!!)
        assertTrue(awaitTrue { container.tagRepository.allTags.value().isEmpty() })
        assertTrue(tagsOf(TaggedItemType.TASK, task.id).isEmpty())
    }

    // Tasks.

    @Test
    fun taskChecklist_addTickReorderDelete_andPin() {
        val vm = viewModels.get<TaskViewModel>()
        val task = Fixtures.task()
        val a = SubtaskEntity(id = Fixtures.id(), taskId = task.id, title = "A", sortOrder = 0)
        val b = SubtaskEntity(id = Fixtures.id(), taskId = task.id, title = "B", sortOrder = 1)
        vm.addTask(task, listOf(a))
        assertTrue(awaitTrue { subtasksOf(task.id).size == 1 })

        vm.addSubtask(b)
        vm.updateSubtask(a.copy(isCompleted = true))
        assertTrue(awaitTrue { subtasksOf(task.id).map { it.title to it.isCompleted } == listOf("A" to true, "B" to false) })

        vm.updateSubtasks(listOf(b.copy(sortOrder = 0), a.copy(isCompleted = true, sortOrder = 1)))
        assertTrue(awaitTrue { subtasksOf(task.id).map { it.title } == listOf("B", "A") })

        vm.deleteSubtask(b)
        assertTrue(awaitTrue { subtasksOf(task.id).map { it.title } == listOf("A") })

        vm.setPinned(task.id, true)
        assertTrue(awaitTrue { runBlocking { container.taskRepository.getTaskById(task.id) }!!.pinnedAt != null })
        vm.toggleTaskCompletion(runBlocking { container.taskRepository.getTaskById(task.id) }!!)
        assertTrue("checking it off unpins it", awaitTrue { runBlocking { container.taskRepository.getTaskById(task.id) }!!.let { it.isCompleted && it.pinnedAt == null } })
    }

    private fun subtasksOf(taskId: String) =
        container.taskRepository.observeTask(taskId).value()?.subtasks.orEmpty().sortedBy { it.sortOrder }

    // Recurring tasks.

    @Test
    fun recurring_pastRoundsLeaveTheDueDate_andUncheckingTheLastCompletionRestoresIt() {
        val vm = viewModels.get<RecurringTaskViewModel>()
        val task = Fixtures.recurring(dueDate = Fixtures.inHours(2))
        val item = RecurringSubtaskEntity(id = Fixtures.id(), recurringTaskId = task.id, title = "Water plants")
        vm.addTask(task, listOf(item))
        assertTrue(awaitTrue { recurringOf(task.id) != null })

        val lastWeek = Instant.now().minus(Duration.ofDays(7))
        vm.addPastOccurrence(task.id, lastWeek)
        assertTrue(awaitTrue { recurringOf(task.id)!!.log.size == 1 })
        assertEquals("a backdated round leaves the schedule", task.dueDate, recurringOf(task.id)!!.task.dueDate)

        vm.updateSubtask(item.copy(isCompleted = true))
        assertTrue(awaitTrue { recurringOf(task.id)!!.subtasks.single().isCompleted })
        vm.completeOccurrence(task)
        assertTrue(awaitTrue { recurringOf(task.id)!!.log.size == 2 })
        assertTrue("the checklist starts fresh", awaitTrue { !recurringOf(task.id)!!.subtasks.single().isCompleted })
        val completion = recurringOf(task.id)!!.log.single { it.previousDueDate != null }
        assertEquals(1, completion.subtasksDone)
        assertEquals(1, completion.subtasksTotal)

        vm.uncheckOccurrence(completion)
        assertTrue(awaitTrue { recurringOf(task.id)!!.task.dueDate == task.dueDate && recurringOf(task.id)!!.log.size == 1 })

        vm.deleteOccurrence(recurringOf(task.id)!!.log.single())
        assertTrue(awaitTrue { recurringOf(task.id)!!.log.isEmpty() })
        assertEquals(task.dueDate, recurringOf(task.id)!!.task.dueDate)
    }

    @Test
    fun recurring_checklistEditsPinAndTags() {
        val vm = viewModels.get<RecurringTaskViewModel>()
        val tag = runBlocking { container.tagRepository.getOrCreateTag(io.github.benji377.timety.data.model.tag.TagEntity(Fixtures.id(), "Home", 0)) }
        val task = Fixtures.recurring()
        vm.addTask(task, tagIds = setOf(tag.id))
        assertTrue(awaitTrue { tagsOf(TaggedItemType.RECURRING_TASK, task.id) == listOf("Home") })

        val a = RecurringSubtaskEntity(Fixtures.id(), task.id, "A", sortOrder = 0)
        val b = RecurringSubtaskEntity(Fixtures.id(), task.id, "B", sortOrder = 1)
        vm.addSubtask(a)
        vm.addSubtask(b)
        assertTrue(awaitTrue { recurringOf(task.id)!!.subtasks.size == 2 })
        vm.updateSubtasks(listOf(a.copy(sortOrder = 1), b.copy(sortOrder = 0)))
        assertTrue(awaitTrue { recurringOf(task.id)!!.subtasks.sortedBy { it.sortOrder }.map { it.title } == listOf("B", "A") })
        vm.deleteSubtask(a)
        assertTrue(awaitTrue { recurringOf(task.id)!!.subtasks.map { it.title } == listOf("B") })

        vm.updateTask(task.copy(title = "Renamed"), tagIds = emptySet())
        assertTrue(awaitTrue { recurringOf(task.id)!!.task.title == "Renamed" && tagsOf(TaggedItemType.RECURRING_TASK, task.id).isEmpty() })

        vm.setPinned(task.id, true)
        assertTrue(awaitTrue { recurringOf(task.id)!!.task.pinnedAt != null })
        vm.completeOccurrence(recurringOf(task.id)!!.task)
        assertTrue(awaitTrue { recurringOf(task.id)!!.task.dueDate != task.dueDate })
        assertNotNull("a recurring task stays pinned across rounds", recurringOf(task.id)!!.task.pinnedAt)
        vm.setPinned(task.id, false)
        assertTrue(awaitTrue { recurringOf(task.id)!!.task.pinnedAt == null })
    }

    @Test
    fun recurring_aSecondTapFromAStaleList_doesNotCompleteTwice() {
        val vm = viewModels.get<RecurringTaskViewModel>()
        val task = Fixtures.recurring(dueDate = Fixtures.inHours(2))
        vm.addTask(task)
        assertTrue(awaitTrue { recurringOf(task.id) != null })

        var undos = 0
        vm.completeOccurrence(task) { undos++ }
        vm.completeOccurrence(task) { undos++ }

        assertTrue(awaitTrue { recurringOf(task.id)!!.log.size == 1 })
        settle()
        assertEquals(1, recurringOf(task.id)!!.log.size)
        assertEquals(1, undos)
    }

    private fun recurringOf(id: String) = container.recurringTaskRepository.observeTask(id).value()

    // Habits.

    @Test
    fun habits_reorderStandalone_reorderStackMembers_andWholeStacks() {
        val vm = viewModels.get<HabitViewModel>()
        keepHot(vm.habitsWithCompletions)
        val a = Fixtures.habit(name = "A").copy(sortOrder = 0)
        val b = Fixtures.habit(name = "B").copy(sortOrder = 1)
        val c = Fixtures.habit(name = "C").copy(sortOrder = 2)
        val s1 = Fixtures.habit(name = "S1", stackName = "Morning", stackOrder = 0)
        val s2 = Fixtures.habit(name = "S2", stackName = "Morning", stackOrder = 1)
        val t1 = Fixtures.habit(name = "T1", stackName = "Evening", stackOrder = 0).copy(sortOrder = 5)
        runBlocking { listOf(a, b, c, s1, s2, t1).forEach { container.habitRepository.insertHabit(it) } }
        assertTrue(awaitTrue { vm.habitsWithCompletions.value.size == 6 })

        vm.commitStandaloneReorder(listOf(c, a))
        assertTrue("only the dragged ones move; B keeps its slot", awaitTrue { standaloneOrder() == listOf("C", "B", "A") })

        assertTrue(awaitTrue { vm.habitsWithCompletions.value.map { it.habit }.first { it.id == c.id }.sortOrder == 0 })
        vm.commitStackReorder("Morning", listOf(s2, s1))
        assertTrue(awaitTrue { stackOrder("Morning") == listOf("S2", "S1") })

        vm.commitStacksReorder(listOf("Evening", "Morning"))
        assertTrue(awaitTrue {
            val all = container.habitRepository.allHabits.value()
            all.first { it.id == t1.id }.sortOrder < all.first { it.id == s1.id }.sortOrder
        })
    }

    private fun standaloneOrder() = container.habitRepository.allHabits.value()
        .filter { it.stackName == null }.sortedBy { it.sortOrder }.map { it.name }

    private fun stackOrder(stack: String) = container.habitRepository.allHabits.value()
        .filter { it.stackName == stack }.sortedBy { it.stackOrder }.map { it.name }

    @Test
    fun habitStack_renameRejectsEmptyAndTakenNames() {
        val vm = viewModels.get<HabitViewModel>()
        runBlocking {
            container.habitRepository.insertHabit(Fixtures.habit(stackName = "Morning", stackOrder = 0))
            container.habitRepository.insertHabit(Fixtures.habit(stackName = "Evening", stackOrder = 0))
        }
        val results = mutableListOf<StackRenameResult>()

        vm.saveStack("Morning", " ", inOrder = true) { results += it }
        vm.saveStack("Morning", "Evening", inOrder = true) { results += it }
        vm.saveStack("Morning", "Sunrise", inOrder = false) { results += it }

        assertTrue(awaitTrue { results.size == 3 })
        assertEquals(listOf(StackRenameResult.NAME_EMPTY, StackRenameResult.NAME_TAKEN, StackRenameResult.SAVED), results)
        assertTrue(container.habitRepository.allHabits.value().any { it.stackName == "Sunrise" })
        assertTrue(runBlocking { container.habitRepository.getStacks() }.single { it.name == "Sunrise" }.inOrder.not())
    }

    @Test
    fun habitCheckIn_noteUndoAndHistoryDelete() {
        val vm = viewModels.get<HabitViewModel>()
        val habit = Fixtures.habit(timesPerDay = 2)
        vm.addHabit(habit)
        assertTrue(awaitTrue { runBlocking { container.habitRepository.getHabitById(habit.id) } != null })

        var change: CheckInChange? = null
        vm.toggleCompletionToday(habit.id) { change = it }
        assertTrue(awaitTrue { change != null })
        assertTrue(change is CheckInChange.Added)

        vm.askForNote(habit, change!!)
        assertEquals(habit.id, vm.pendingNote.value!!.habit.id)
        vm.setCompletionNote(change!!.completion, "Felt good")
        assertTrue(awaitTrue { completions(habit.id).singleOrNull()?.note == "Felt good" })
        vm.clearPendingNote()
        assertNull(vm.pendingNote.value)

        vm.undoCheckIn(change!!)
        assertTrue(awaitTrue { completions(habit.id).isEmpty() })

        vm.markCompletionOnDate(habit.id, Instant.now().minus(Duration.ofDays(3)))
        assertTrue(awaitTrue { completions(habit.id).size == 1 })
        vm.markCompletionOnDate(habit.id, Instant.now().plus(Duration.ofDays(2)))
        settle()
        assertEquals("a habit can't be done ahead of time", 1, completions(habit.id).size)

        vm.deleteCompletion(completions(habit.id).single())
        assertTrue(awaitTrue { completions(habit.id).isEmpty() })
    }

    @Test
    fun habitEdit_pinAndTags() {
        val vm = viewModels.get<HabitViewModel>()
        val tag = runBlocking { container.tagRepository.getOrCreateTag(io.github.benji377.timety.data.model.tag.TagEntity(Fixtures.id(), "Body", 0)) }
        val habit = Fixtures.habit()
        vm.addHabit(habit, setOf(tag.id))
        assertTrue(awaitTrue { tagsOf(TaggedItemType.HABIT, habit.id) == listOf("Body") })

        vm.updateHabit(habit.copy(name = "Renamed"))
        assertTrue(awaitTrue { runBlocking { container.habitRepository.getHabitById(habit.id) }!!.name == "Renamed" })
        assertEquals("null tags leave them", listOf("Body"), tagsOf(TaggedItemType.HABIT, habit.id))

        vm.setPinned(habit.id, true)
        assertTrue(awaitTrue { runBlocking { container.habitRepository.getHabitById(habit.id) }!!.pinnedAt != null })
    }

    private fun completions(habitId: String): List<HabitCompletionEntity> =
        container.habitRepository.getCompletionsForHabit(habitId).value()

    // User.

    @Test
    fun user_profileIsCreatedOnFirstLaunch_andRenamed() {
        val vm = viewModels.get<UserViewModel>()
        keepHot(vm.userProfile)
        assertTrue(awaitTrue { container.userRepository.userProfile.value()?.name == UserProfileEntity.DEFAULT_NAME })

        assertTrue(awaitTrue { vm.userProfile.value != null })
        vm.updateName("Alex")
        assertTrue(awaitTrue { container.userRepository.userProfile.value()?.name == "Alex" })
    }

    @Test
    fun aDayIsComparedByDate_notByTheInstant() {
        // markCompletionOnDate takes an instant on the day; unmark takes the day itself.
        val vm = viewModels.get<HabitViewModel>()
        val habit = Fixtures.habit()
        runBlocking { container.habitRepository.insertHabit(habit) }
        val yesterday = LocalDate.now().minusDays(1)
        vm.markCompletionOnDate(habit.id, yesterday.atTime(23, 30).atZone(java.time.ZoneId.systemDefault()).toInstant())
        assertTrue(awaitTrue { completions(habit.id).size == 1 })

        vm.unmarkCompletionOnDate(habit.id, yesterday)
        assertTrue(awaitTrue { completions(habit.id).isEmpty() })
    }
}
