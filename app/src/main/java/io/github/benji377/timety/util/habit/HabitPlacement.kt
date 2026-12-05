package io.github.benji377.timety.util.habit

import io.github.benji377.timety.data.model.habit.HabitEntity

/** Where a saved habit goes in the list: its place within its stack, and the list's sort order. */
data class HabitPlacement(val stackOrder: Int?, val sortOrder: Int) {
    companion object {
        /**
         * The placement of [existing] (null for a new habit) saved into [stackName] (null for
         * none), among [allHabits]. A habit only moves when it newly joins a stack or newly goes
         * standalone: it then goes last there, so an unrelated edit never moves it. A stack's
         * members share the stack's sort order, so joining keeps the stack where it is, and a new
         * stack goes after the others.
         */
        fun of(existing: HabitEntity?, stackName: String?, allHabits: List<HabitEntity>): HabitPlacement {
            val stayedInSameStack = existing?.stackName == stackName
            val members = allHabits.filter { it.stackName == stackName }
            val stackOrder = when {
                stackName == null -> null
                stayedInSameStack -> existing?.stackOrder
                else -> (members.maxOfOrNull { it.stackOrder ?: -1 } ?: -1) + 1
            }
            val sortOrder = when {
                existing != null && stayedInSameStack -> existing.sortOrder
                stackName != null -> members.minOfOrNull { it.sortOrder } ?: nextSortOrder(allHabits.filter { it.stackName != null })
                else -> nextSortOrder(members)
            }
            return HabitPlacement(stackOrder, sortOrder)
        }

        private fun nextSortOrder(habits: List<HabitEntity>): Int = (habits.maxOfOrNull { it.sortOrder } ?: -1) + 1
    }
}
