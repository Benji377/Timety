package io.github.benji377.timety.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.benji377.timety.data.model.habit.QuickHabitEntity
import io.github.benji377.timety.data.repository.QuickHabitRepository
import io.github.benji377.timety.services.Reminders
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Exposes quick habits (interval reminders) and keeps their alarms in sync with edits. */
class QuickHabitViewModel(
    private val quickHabitRepository: QuickHabitRepository,
    private val reminders: Reminders,
) : ViewModel() {
    val quickHabits: StateFlow<List<QuickHabitEntity>> = quickHabitRepository.allQuickHabits
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun addQuickHabit(quickHabit: QuickHabitEntity) {
        viewModelScope.launch {
            quickHabitRepository.insert(quickHabit)
            reminders.scheduleQuickHabit(quickHabit)
        }
    }

    fun updateQuickHabit(quickHabit: QuickHabitEntity) {
        viewModelScope.launch {
            quickHabitRepository.update(quickHabit)
            reminders.scheduleQuickHabit(quickHabit)
        }
    }

    /** Toggles the enabled flag, rescheduling or cancelling the alarm to match. */
    fun setEnabled(quickHabit: QuickHabitEntity, enabled: Boolean) {
        updateQuickHabit(quickHabit.copy(isEnabled = enabled))
    }

    fun deleteQuickHabit(quickHabit: QuickHabitEntity) {
        viewModelScope.launch {
            quickHabitRepository.delete(quickHabit)
            reminders.cancelQuickHabit(quickHabit.id)
        }
    }
}
