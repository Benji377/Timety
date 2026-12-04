package io.github.benji377.timety.journey

import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.form.HabitInput
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.ui.navigation.BottomNavItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Journey 3: habits, with the check-in note prompt on and off. A daily habit done twice a day with
 * a reminder; a stack that unlocks in order; pinning; a monthly flexible habit that stays off Home.
 */
@RunWith(Parameterized::class)
class HabitJourneyTest(private val askForNote: Boolean) : JourneyTest() {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "note prompt={0}")
        fun configs() = listOf(true, false)
    }

    override suspend fun configure() {
        settings.setHabitInputOn(HabitInput.TIMES_PER_DAY, true)
        settings.setHabitInputOn(HabitInput.STACK, true)
        settings.saveAskHabitCheckInNote(askForNote)
    }

    private val zone = ZoneId.systemDefault()

    // Two hours ahead on the hour, so today's reminder is still to come at any hour but late evening.
    private val reminderTime = LocalTime.now().plusHours(2).withMinute(0)

    private fun habit(name: String): HabitEntity? =
        runBlocking { container.habitRepository.allHabits.first() }.firstOrNull { it.name == name }

    private fun checkInsToday(name: String): Int {
        val id = habit(name)?.id ?: return 0
        val today = LocalDate.now()
        return runBlocking { container.habitRepository.allCompletions.first() }
            .count { it.habitId == id && it.completionDate.atZone(zone).toLocalDate() == today }
    }

    private fun seed(vararg names: String) = runBlocking {
        names.forEachIndexed { index, name ->
            container.habitRepository.insertHabit(
                HabitEntity(
                    id = "journey-habit-$index",
                    name = name,
                    frequency = HabitFrequency.DAILY,
                    createdAt = Instant.now(),
                    colorValue = 0xFF7E57C2.toInt(),
                    sortOrder = index,
                ),
            )
        }
    }

    /** Checks the habit in on the list, answering the note prompt when it comes. */
    private fun checkIn(name: String, note: String) {
        checkOff(name)
        if (askForNote) {
            expect(str(R.string.habitCheckInNoteTitle, name), "checking in asks for a note")
            typeInto(str(R.string.checkInNoteLabel), note)
            confirm()
        }
    }

    @Test
    fun twiceADayWithAReminder_checkInsAndUndo() {
        openTab(BottomNavItem.Habits)
        tapDesc(str(R.string.commonLabelAdd))
        typeInto(str(R.string.habitDetailLabelName), "Brush teeth")
        setSlider(2f)
        tapDesc(str(R.string.reminderFieldAdd))
        tap(str(R.string.habitDetailReminderAddTime))
        pickTime(reminderTime, use24Hour = true)
        if (exists(str(R.string.commonLabelClose))) tap(str(R.string.commonLabelClose))
        save()

        assertTrue("the habit is saved", awaitTrue { habit("Brush teeth") != null })
        assertEquals(2, habit("Brush teeth")!!.timesPerDay)
        val today = LocalDate.now().atTime(reminderTime).atZone(zone).toInstant()
        val tomorrow = today.plusSeconds(86_400)
        val next = if (today.isBefore(Instant.now())) tomorrow else today
        assertTrue("the reminder is armed for $next", awaitTrue { DeviceAlarms.hasReminderAt(next) })

        checkIn("Brush teeth", "Morning")
        assertTrue(awaitTrue { checkInsToday("Brush teeth") == 1 })
        checkIn("Brush teeth", "Evening")
        assertTrue("the second check-in completes the day", awaitTrue { checkInsToday("Brush teeth") == 2 })
        if (askForNote) {
            val notes = runBlocking { container.habitRepository.allCompletions.first() }.map { it.note }.toSet()
            assertEquals(setOf("Morning", "Evening"), notes)
        }
        assertTrue("a day that's done rings tomorrow, not today", awaitTrue {
            !DeviceAlarms.hasReminderAt(today) && DeviceAlarms.hasReminderAt(tomorrow)
        })

        // Tapping a finished habit takes one check-in back; a new check-in can be undone.
        tap(str(R.string.commonTimeDone), substring = true)
        checkOff("Brush teeth")
        assertTrue(awaitTrue { checkInsToday("Brush teeth") == 1 })
        checkIn("Brush teeth", "Again")
        tap(str(R.string.commonLabelUndo))
        assertTrue("undo takes the check-in back", awaitTrue { checkInsToday("Brush teeth") == 1 })
    }

    @Test
    fun aStackUnlocksInOrder_pinning_andDeleting() {
        seed("Drink water", "Stretch", "Read")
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
        assertTrue(awaitTrue { habit("Stretch")?.stackName == "Morning" && habit("Drink water")?.stackName == "Morning" })

        tap("MORNING")
        checkOff("Stretch")
        expect(str(R.string.focusSnackbarHabitLocked), "the second habit waits for the first")
        assertEquals(0, checkInsToday("Stretch"))
        checkIn("Drink water", "A glass")
        assertTrue(awaitTrue { checkInsToday("Drink water") == 1 })
        checkIn("Stretch", "Five minutes")
        assertTrue("once the first is done the second unlocks", awaitTrue { checkInsToday("Stretch") == 1 })

        tap("Read")
        tapDesc(str(R.string.commonLabelPin))
        assertTrue(awaitTrue { habit("Read")?.pinnedAt != null })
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
        assertTrue(awaitTrue { habit("Read") == null })
    }

    @Test
    fun aMonthlyFlexibleHabit_isOnTheHabitsTabButNotOnHome() {
        openTab(BottomNavItem.Habits)
        tapDesc(str(R.string.commonLabelAdd))
        typeInto(str(R.string.habitDetailLabelName), "Deep clean")
        tap(str(R.string.habitDetailLabelFrequencyFlexible))
        tap(str(R.string.habitDetailLabelPeriodMonth))
        save()
        assertTrue(awaitTrue { habit("Deep clean")?.frequency == HabitFrequency.MONTHLY_FLEXIBLE })

        tap(str(R.string.commonTimeUpcoming), substring = true)
        expect("Deep clean", "a monthly habit isn't due on any one day, so it waits under Upcoming")
        openTab(BottomNavItem.Home)
        expect(str(R.string.homeDailyGoalDone), "with only a monthly habit, Home has nothing due")
        assertFalse(exists("Deep clean"))
    }

    @Test
    fun aWeeklyFlexibleHabit_isDoneForTheDayAfterOneCheckIn() {
        openTab(BottomNavItem.Habits)
        tapDesc(str(R.string.commonLabelAdd))
        typeInto(str(R.string.habitDetailLabelName), "Swim")
        tap(str(R.string.habitDetailLabelFrequencyFlexible))
        save()
        assertTrue(awaitTrue { habit("Swim")?.frequency == HabitFrequency.WEEKLY_FLEXIBLE })
        checkIn("Swim", "Pool")
        assertTrue(awaitTrue { checkInsToday("Swim") == 1 })
        // Done for today, while the week still has more to go.
        expect("${str(R.string.commonTimeDone)} (1)", "one check-in is the day's share")
    }
}
