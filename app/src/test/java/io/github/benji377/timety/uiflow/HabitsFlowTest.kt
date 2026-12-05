package io.github.benji377.timety.uiflow

import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.form.HabitInput
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.sweep.SweepTest
import io.github.benji377.timety.testutil.confirm
import io.github.benji377.timety.testutil.delete
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.edit
import io.github.benji377.timety.testutil.save
import io.github.benji377.timety.ui.navigation.BottomNavItem
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Habits through the list and the editor: a stack that unlocks in order with pinning, and flexible habits. */
class HabitsFlowTest : SweepTest() {
    private val zone = ZoneId.systemDefault()

    private fun habit(name: String): HabitEntity? =
        drive { container.habitRepository.allHabits.first() }.firstOrNull { it.name == name }

    private fun checkInsToday(name: String): Int {
        val id = habit(name)?.id ?: return 0
        val today = LocalDate.now(container.clock)
        return drive { container.habitRepository.allCompletions.first() }
            .count { it.habitId == id && it.completionDate.atZone(zone).toLocalDate() == today }
    }

    @Test
    fun aStackMadeInTheEditor_unlocksInOrder_andOnlyLooseHabitsPin() {
        drive {
            container.settingsRepository.setHabitInputOn(HabitInput.STACK, true)
            listOf("Drink water", "Stretch", "Read").forEachIndexed { index, name ->
                container.habitRepository.insertHabit(
                    HabitEntity(
                        id = "habit-$index",
                        name = name,
                        frequency = HabitFrequency.DAILY,
                        createdAt = container.clock.instant(),
                        colorValue = COLOR,
                        sortOrder = index,
                    ),
                )
            }
        }
        launch(seed = false)
        openTab(BottomNavItem.Habits)

        tap("Drink water")
        edit()
        tapDesc(str(R.string.habitStackNew))
        typeInto(str(R.string.habitStackName), "Morning")
        confirm()
        save()
        pressBack()
        tap("Stretch")
        edit()
        tap(str(R.string.habitDetailLabelStack))
        tapLast("Morning")
        save()
        pressBack()
        assertEquals("Morning", habit("Drink water")?.stackName)
        assertEquals("Morning", habit("Stretch")?.stackName)

        tap("MORNING")
        checkOff("Stretch")
        expect(str(R.string.focusSnackbarHabitLocked), "the second habit waits for the first")
        assertEquals(0, checkInsToday("Stretch"))
        checkOff("Drink water")
        assertEquals(1, checkInsToday("Drink water"))
        checkOff("Stretch")
        assertEquals("once the first is done the second unlocks", 1, checkInsToday("Stretch"))

        tap("Read")
        tapDesc(str(R.string.commonLabelPin))
        assertNotNull(habit("Read")?.pinnedAt)
        pressBack()
        tap(str(R.string.commonTimeDone), substring = true)
        tap("MORNING")
        tap("Stretch")
        expectDesc(str(R.string.commonLabelEdit), "the habit's page is open")
        assertFalse("a stacked habit can't be pinned", existsDesc(str(R.string.commonLabelPin)))
        pressBack()
        expectDesc(str(R.string.commonLabelPinned), "the pinned habit is marked on the list")

        tap("Read")
        delete(confirm = str(R.string.commonLabelRemove))
        assertNull(habit("Read"))
    }

    @Test
    fun flexibleHabits_monthlyWaitsUnderUpcoming_weeklyIsDoneForTheDayAfterOneCheckIn() {
        launch(seed = false)
        openTab(BottomNavItem.Habits)
        tapDesc(str(R.string.commonLabelAdd))
        typeInto(str(R.string.habitDetailLabelName), "Deep clean")
        tap(str(R.string.habitDetailLabelFrequencyFlexible))
        tap(str(R.string.habitDetailLabelPeriodMonth))
        save()
        assertEquals(HabitFrequency.MONTHLY_FLEXIBLE, habit("Deep clean")?.frequency)

        tapDesc(str(R.string.commonLabelAdd))
        typeInto(str(R.string.habitDetailLabelName), "Swim")
        tap(str(R.string.habitDetailLabelFrequencyFlexible))
        save()
        assertEquals(HabitFrequency.WEEKLY_FLEXIBLE, habit("Swim")?.frequency)

        tap(str(R.string.commonTimeUpcoming), substring = true)
        expect("Deep clean", "a monthly habit isn't due on any one day, so it waits under Upcoming")
        checkOff("Swim")
        assertEquals(1, checkInsToday("Swim"))
        // Done for today, while the week still has more to go.
        expect("${str(R.string.commonTimeDone)} (1)", "one check-in is the day's share")

        openTab(BottomNavItem.Home)
        tap(str(R.string.homeSectionHabitsDue, 1))
        expect("Swim", "Home lists the weekly habit for today")
        assertFalse("the monthly habit isn't on Home", exists("Deep clean"))
    }

    private companion object {
        const val COLOR = 0xFF7E57C2.toInt()
    }
}
