package io.github.benji377.timety.uiflow

import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.goal.GoalEntity
import io.github.benji377.timety.data.model.task.TaskEntity
import io.github.benji377.timety.sweep.SweepTest
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.ui.screens.stats.StatsPage
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Walks the statistics: the overview opens every [StatsPage] and back returns to it, pages without
 * data say so, switching periods never moves the dates, and goals open their details.
 */
class StatsNavigationTest : SweepTest() {
    private fun openStats() {
        tapDesc(str(R.string.commonTooltipStats))
        expect(str(R.string.statsTitle))
    }

    @Test
    fun withoutData_everyPageOpens_showsItsEmptyMessage_andBackReturnsToTheOverview() {
        launch(seed = false)
        openStats()
        val messages = mapOf(
            StatsPage.TIME to str(R.string.focusStatsEmpty),
            StatsPage.TASKS to str(R.string.taskStatsEmpty),
            StatsPage.HABITS to str(R.string.habitStatsLabelEmpty),
            StatsPage.GOALS to str(R.string.goalsEmpty),
            StatsPage.MOOD to str(R.string.moodEmpty),
            StatsPage.PATTERNS to str(R.string.statsPatternsEmpty, 12),
        )
        StatsPage.entries.forEach { page ->
            tap(str(page.titleRes))
            expect(messages.getValue(page), "${page.name} says it has no data")
            pressBack()
            expect(str(R.string.statsTitle), "Back from ${page.name} returns to the overview")
        }
    }

    @Test
    fun switchingPeriodsInALoop_staysOnThisYear_andNextStopsAtIt() {
        drive { container.taskRepository.insertTask(TaskEntity(id = "t", title = "t", createdAt = container.clock.instant())) }
        val year = LocalDate.now(container.clock).year
        launch(seed = false)
        openStats()
        tap(str(StatsPage.TASKS.titleRes))
        expect(str(R.string.statsPeriodYear))

        repeat(3) {
            tap(str(R.string.statsPeriodWeek))
            tap(str(R.string.statsPeriodMonth))
            tap(str(R.string.statsPeriodYear))
            expect(year.toString())
        }
        tapDesc(str(R.string.commonLabelNext))
        expect(year.toString(), "next stops at this year")
        tapDesc(str(R.string.commonLabelPrevious))
        expect((year - 1).toString())
    }

    @Test
    fun aGoalRow_opensTheGoal_andBackReturnsToTheGoalsPage() {
        val now = container.clock.instant()
        drive {
            container.goalRepository.insertGoal(
                GoalEntity(
                    id = "g",
                    name = "Read books",
                    colorValue = 0,
                    targetValue = 10,
                    unitLabel = "books",
                    targetDate = now.plus(30, ChronoUnit.DAYS).atZone(ZoneId.systemDefault()).toLocalDate(),
                    createdAt = now,
                )
            )
        }
        launch(seed = false)
        openStats()
        tap(str(StatsPage.GOALS.titleRes))
        tap("Read books")
        expect(str(R.string.goalDetailTitleView))

        pressBack()
        expect("Read books")
        assertFalse("back returns to the Goals page, not the overview", exists(str(R.string.statsTitle)))
    }
}
