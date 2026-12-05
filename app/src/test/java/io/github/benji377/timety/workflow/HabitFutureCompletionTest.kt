package io.github.benji377.timety.workflow

import android.app.Application
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.testutil.TestViewModels
import io.github.benji377.timety.testutil.get
import io.github.benji377.timety.testutil.value
import io.github.benji377.timety.ui.viewmodel.HabitViewModel
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.testutil.idle
import io.github.benji377.timety.testutil.TestApplicationRule
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Habits are done on the day itself: a completion dated in the future is ignored. */
@RunWith(AndroidJUnit4::class)
class HabitFutureCompletionTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule
    val appRule = TestApplicationRule()
    private val clock get() = appRule.container.clock

    private val container get() = appRule.container
    private lateinit var viewModels: TestViewModels

    private val habit by lazy {
        HabitEntity(
            id = "habit-future",
            name = "Read",
            frequency = HabitFrequency.DAILY,
            createdAt = clock.instant().minus(7, ChronoUnit.DAYS),
            colorValue = 0,
        )
    }

    @Before
    fun setUp() {
        viewModels = TestViewModels(context.applicationContext as Application, container)
        drive { container.habitRepository.insertHabit(habit) }
    }

    @After
    fun tearDown() {
        viewModels.clear()
    }

    private fun completionCount() = container.habitRepository.getCompletionsForHabit(habit.id).value().size

    @Test
    fun aFutureCompletionIsIgnored_butTodaysIsLogged() {
        val viewModel = viewModels.get<HabitViewModel>()
        viewModel.markCompletionOnDate(habit.id, clock.instant().plus(2, ChronoUnit.DAYS))
        idle()
        assertTrue("tomorrow's check is ignored", completionCount() == 0)

        viewModel.markCompletionOnDate(habit.id, clock.instant())
        idle()
        assertTrue("today's check is logged", completionCount() == 1)
    }
}
