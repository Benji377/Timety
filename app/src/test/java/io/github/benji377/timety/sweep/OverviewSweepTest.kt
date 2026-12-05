package io.github.benji377.timety.sweep

import io.github.benji377.timety.R
import io.github.benji377.timety.testutil.SampleData
import io.github.benji377.timety.ui.screens.stats.StatsPage
import org.junit.Test

/** Walks 13 and 14: the calendar and statistics, opened on the seeded data. */
class OverviewSweepTest : SweepTest() {
    // "Tasks (%1$d)" without its count.
    private fun sectionPrefix(resId: Int) = str(resId, 0).substringBefore("0")

    @Test
    fun calendar_todayListsItsItems_andTheReportsOpen() {
        launch()
        tapDesc(str(R.string.commonTooltipCalendar))
        expect(str(R.string.calendarTitle))

        expect(str(R.string.calendarSectionFocus, 1), "today lists its focus session")
        expect(sectionPrefix(R.string.calendarSectionTasks), "today lists its tasks", substring = true)
        expect(sectionPrefix(R.string.calendarSectionHabits), "today lists its habits", substring = true)
        tap(sectionPrefix(R.string.calendarSectionTasks), substring = true)
        expect(SampleData.TASK_TODAY, "the tasks section opens")
        tap(sectionPrefix(R.string.calendarSectionHabits), substring = true)
        expect(SampleData.HABIT, "the habits section opens")
        tap(str(R.string.calendarSectionFocus, 1))
        expect(SampleData.SESSION_NOTE, "the focus section opens", substring = true)

        tapDesc(str(R.string.calendarMonthlyReportTitle))
        expect(str(R.string.commonLabelClose), "the month header opens the monthly report")
        tap(str(R.string.commonLabelClose))
        tapDesc(str(R.string.calendarWeekSummaryDescription, 1, 2, "").substringBefore(","), substring = true)
        expect(str(R.string.commonLabelClose), "a week chip opens the weekly report")
        tap(str(R.string.commonLabelClose))

        tapDesc(str(R.string.calendarTooltipToday))
        expect(str(R.string.calendarSectionFocus, 1))
    }

    @Test
    fun stats_overviewAndEveryPageWithData() {
        launch()
        tapDesc(str(R.string.commonTooltipStats))
        expect(str(R.string.statsTitle))
        expect(str(R.string.statsTileFocus))

        scrollThrough()
        StatsPage.entries.forEach { page ->
            tap(str(page.titleRes))
            // The overview's tiles go once the page is open, and come back after Back.
            expectGone(str(R.string.statsTileFocus))
            scrollThrough()
            pressBack()
            expect(str(R.string.statsTileFocus), "Back from ${page.name} returns to the overview")
        }
    }
}
