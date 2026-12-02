package io.github.benji377.timety.ui.viewmodel

import androidx.glance.appwidget.updateAll
import androidx.lifecycle.viewModelScope
import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.tag.TaggedItemType
import io.github.benji377.timety.data.repository.CheckInChange
import io.github.benji377.timety.data.repository.HabitRepository
import io.github.benji377.timety.data.repository.StackRenameResult
import io.github.benji377.timety.data.repository.TagRepository
import io.github.benji377.timety.services.ReminderScheduler
import io.github.benji377.timety.util.habit.HabitUtils
import io.github.benji377.timety.util.habit.spliceOrder
import io.github.benji377.timety.widget.HabitWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A check-in tap that added [change] to [habit] and now asks for a note. */
data class PendingCheckInNote(val habit: HabitEntity, val change: CheckInChange)

/** Exposes habits and their completions, and applies reminder/widget side effects for changes to them. */
class HabitViewModel(
    private val application: android.app.Application,
    private val habitRepository: HabitRepository,
    private val tagRepository: TagRepository
) : androidx.lifecycle.AndroidViewModel(application) {
    val allHabits: StateFlow<List<HabitEntity>> = habitRepository.allHabits
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val habitsWithCompletions: StateFlow<List<HabitWithCompletions>> =
        kotlinx.coroutines.flow.combine(
            habitRepository.allHabits,
            habitRepository.allCompletions
        ) { habits, completions ->
            val completionsByHabit = completions.groupBy { it.habitId }
            habits.map { habit ->
                HabitWithCompletions(
                    habit = habit,
                    completions = completionsByHabit[habit.id].orEmpty()
                )
            }
        }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private fun updateWidgets() {
        viewModelScope.launch {
            HabitWidget().updateAll(application)
        }
    }

    fun addHabit(habit: HabitEntity, tagIds: Set<String> = emptySet()) {
        launchToCompletion {
            habitRepository.insertHabit(habit)
            tagRepository.setItemTags(TaggedItemType.HABIT, habit.id, tagIds)
            refreshHabitReminder(habit.id)
            HabitWidget().updateAll(application)
        }
    }

    /** Pins the habit to the top of Home's habits on its due days, or unpins it. */
    fun setPinned(habitId: String, pinned: Boolean) {
        viewModelScope.launch {
            habitRepository.setPinnedAt(habitId, if (pinned) Instant.now() else null)
        }
    }

    /** The stacks that aren't done in order; every other stack locks its habits in order. */
    val unorderedStacks: StateFlow<Set<String>> = habitRepository.allStacks
        .map { stacks -> stacks.filter { !it.inOrder }.mapTo(mutableSetOf()) { it.name } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet()
        )

    /**
     * Renames stack [oldName] and sets whether it is done in order; [onResult] gets the outcome on
     * the main thread, so the pop-up can stay open with an error.
     */
    fun saveStack(oldName: String, newName: String, inOrder: Boolean, onResult: (StackRenameResult) -> Unit) {
        viewModelScope.launch {
            val result = habitRepository.saveStack(oldName, newName, inOrder)
            if (result == StackRenameResult.SAVED) HabitWidget().updateAll(application)
            onResult(result)
        }
    }

    /** Saves an edited habit; null [tagIds] leaves its tags as they are. */
    fun updateHabit(habit: HabitEntity, tagIds: Set<String>? = null) {
        launchToCompletion {
            habitRepository.updateHabit(habit)
            tagIds?.let { tagRepository.setItemTags(TaggedItemType.HABIT, habit.id, it) }
            refreshHabitReminder(habit.id)
            HabitWidget().updateAll(application)
        }
    }

    fun deleteHabit(habit: HabitEntity) {
        launchToCompletion {
            habitRepository.deleteHabit(habit)
            cancelHabitReminder(habit.id)
            HabitWidget().updateAll(application)
        }
    }

    private suspend fun refreshHabitReminder(habitId: String) =
        ReminderScheduler.refreshHabitReminder(application, habitId)

    private suspend fun cancelHabitReminder(habitId: String) {
        ReminderScheduler.create(application)
            .cancelHabitReminder(habitId)
    }

    /**
     * Commits a drag-reorder of the standalone habits visible in one list section.
     * [newSectionOrder] is only that section's post-drag order; habits outside it (in other
     * sections, or stacked) keep their exact relative position untouched.
     */
    fun commitStandaloneReorder(newSectionOrder: List<HabitEntity>) {
        viewModelScope.launch {
            val allStandalone = habitsWithCompletions.value.map { it.habit }
                .filter { it.stackName.isNullOrBlank() }
                .sortedBy { it.sortOrder }
            val renumbered = spliceOrder(allStandalone, HabitEntity::id, newSectionOrder)
                .mapIndexed { index, habit -> habit.copy(sortOrder = index) }
            habitRepository.updateHabits(renumbered)
            updateWidgets()
        }
    }

    /**
     * Commits a drag-reorder of [stackName]'s habits visible in one list section. A stack's
     * members can be split across sections (e.g. one already done today), so this splices the
     * new order into the full stack, not just the visible subset.
     */
    fun commitStackReorder(stackName: String, newSectionOrder: List<HabitEntity>) {
        viewModelScope.launch {
            val fullStack = habitsWithCompletions.value.map { it.habit }
                .filter { it.stackName?.trim() == stackName }
                .sortedBy { it.stackOrder ?: Int.MAX_VALUE }
            val renumbered = spliceOrder(fullStack, HabitEntity::id, newSectionOrder)
                .mapIndexed { index, habit -> habit.copy(stackOrder = index) }
            habitRepository.updateHabits(renumbered)
            updateWidgets()
        }
    }

    /** Commits a drag-reorder of the whole stacks visible in one list section. */
    fun commitStacksReorder(newSectionOrder: List<String>) {
        viewModelScope.launch {
            val habits = habitsWithCompletions.value.map { it.habit }
            habitRepository.updateHabits(HabitUtils.renumberStacks(habits, newSectionOrder))
            updateWidgets()
        }
    }

    /** Fresh-from-DB completions for [habitId]; [habitsWithCompletions] may not have emitted yet. */
    private suspend fun completionsOf(habitId: String): List<HabitCompletionEntity>? {
        habitRepository.getHabitById(habitId) ?: return null
        return habitRepository.getCompletionsForHabit(habitId).first()
    }

    /** One check-in tap on [habitId] today; see [HabitRepository.tapCheckIn]. */
    fun toggleCompletionToday(habitId: String, onChange: (CheckInChange) -> Unit = {}) {
        viewModelScope.launch {
            val change = habitRepository.tapCheckIn(habitId) ?: return@launch
            onChange(change)
            // Done drops today's remaining reminders; undone brings them back.
            refreshHabitReminder(habitId)
            updateWidgets()
        }
    }

    /** Deletes one check-in, e.g. from the history timeline. */
    fun deleteCompletion(completion: HabitCompletionEntity) {
        viewModelScope.launch {
            habitRepository.completionMutex.withLock { habitRepository.deleteCompletion(completion) }
            refreshHabitReminder(completion.habitId)
            updateWidgets()
        }
    }

    private val _pendingNote = MutableStateFlow<PendingCheckInNote?>(null)

    /** A check-in waiting for its note pop-up; held here so it outlives the row that was tapped. */
    val pendingNote: StateFlow<PendingCheckInNote?> = _pendingNote.asStateFlow()

    fun askForNote(habit: HabitEntity, change: CheckInChange) {
        _pendingNote.value = PendingCheckInNote(habit, change)
    }

    fun clearPendingNote() {
        _pendingNote.value = null
    }

    /** Sets the note on one check-in. */
    fun setCompletionNote(completion: HabitCompletionEntity, note: String) {
        viewModelScope.launch { habitRepository.setCompletionNote(completion.id, note) }
    }

    /** Reverts a [toggleCompletionToday] tap. */
    fun undoCheckIn(change: CheckInChange) {
        viewModelScope.launch {
            habitRepository.undoCheckIn(change)
            refreshHabitReminder(change.completion.habitId)
            updateWidgets()
        }
    }

    /** Adds a check-in to [habitId] on [date], unless that day already reached its target. */
    fun markCompletionOnDate(habitId: String, date: Instant) {
        viewModelScope.launch {
            val habit = habitRepository.getHabitById(habitId) ?: return@launch
            habitRepository.completionMutex.withLock {
                val completions = completionsOf(habitId) ?: return@launch
                val targetDay = date.atZone(ZoneId.systemDefault()).toLocalDate()
                // Habits can't be completed ahead of time; the screens disable future days too.
                if (targetDay.isAfter(LocalDate.now())) return@launch
                if (HabitUtils.isCompletedOn(HabitWithCompletions(habit, completions), targetDay)) return@launch
                habitRepository.insertCompletion(
                    HabitCompletionEntity(habitId = habitId, completionDate = date)
                )
            }
            refreshHabitReminder(habitId)
            updateWidgets()
        }
    }

    /** Removes [habitId]'s latest check-in on [date], if any. */
    fun unmarkCompletionOnDate(habitId: String, date: LocalDate) {
        viewModelScope.launch {
            habitRepository.completionMutex.withLock {
                val completions = completionsOf(habitId) ?: return@launch
                val completion = completions
                    .filter { it.completionDate.atZone(ZoneId.systemDefault()).toLocalDate() == date }
                    .maxByOrNull { it.completionDate } ?: return@launch
                habitRepository.deleteCompletion(completion)
            }
            refreshHabitReminder(habitId)
            updateWidgets()
        }
    }
}
