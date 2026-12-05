package io.github.benji377.timety.services.backup

import io.github.benji377.timety.data.model.habit.HabitSchedule
import io.github.benji377.timety.data.model.habit.schedule
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

/** A restored habit's schedule is one the editor could have saved, whatever the file says. */
@RunWith(RobolectricTestRunner::class)
class HabitBackupTest {
    private fun restore(json: String) = habitFromBackup(JSONObject(json), Instant.EPOCH).habit

    @Test
    fun aFlexibleHabit_dropsStrayWeekdays_andKeepsItsTargetInRange() {
        val habit = restore("""{"frequency":"WEEKLY_FLEXIBLE","targetDaysPerWeek":12,"targetWeekdays":"[1,3]"}""")

        assertEquals(HabitSchedule.PerWeek(7), habit.schedule)
        assertNull(habit.targetWeekdays)
    }

    @Test
    fun aSpecificDaysHabit_dropsAStrayTarget_andDaysOutsideTheWeek() {
        val habit = restore("""{"frequency":"WEEKLY_EXACT","targetDaysPerWeek":3,"targetWeekdays":"[1,5,9]"}""")

        assertEquals(HabitSchedule.OnWeekdays(setOf(1, 5)), habit.schedule)
        assertNull(habit.targetCount)
    }
}
