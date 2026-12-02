package io.github.benji377.timety.sweep

import io.github.benji377.timety.R
import io.github.benji377.timety.testutil.SampleData
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.ui.screens.settings.SettingsPage
import io.github.benji377.timety.ui.screens.stats.StatsPage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

/** Calendar, statistics and the tag manager, opened on the seeded data. */
class OverviewSweepTest : SweepTest() {
    // "Tasks (%1$d)" without its count.
    private fun sectionPrefix(resId: Int) = str(resId, 0).substringBefore("0")

    private fun tags() = runBlocking { container.tagRepository.allTags.first() }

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

    @Test
    fun tags_addRenameAndDelete() {
        launch()
        openTab(BottomNavItem.Settings)
        tap(str(SettingsPage.GENERAL.summaryRes))
        tap(str(R.string.globalLabelTags))
        expect(SampleData.TAG)

        tap(str(R.string.focusTagsLabelAdd))
        expect(str(R.string.focusTagsLabelName), "the new tag dialog opens")
        typeInto(str(R.string.focusTagsLabelName), "Reading")
        tapLast(str(R.string.focusTagsLabelAdd))
        assertTrue(awaitTrue { tags().any { it.name == "Reading" } })

        tapDesc(str(R.string.focusTagsLabelEdit))
        expect(str(R.string.focusTagsLabelColor), "the edit dialog opens")
        typeInto(SampleData.TAG, "Chores")
        tapLast(str(R.string.commonLabelSave))
        assertTrue(awaitTrue { tags().any { it.name == "Chores" } })

        tapDesc(str(R.string.commonLabelDelete))
        expect(str(R.string.focusTagsDialogTitleDelete), "deleting asks first")
        tapLast(str(R.string.commonLabelDelete))
        assertTrue(awaitTrue { tags().size == 1 })
    }

    @Test
    fun tags_emptyState() {
        launch(seed = false)
        openTab(BottomNavItem.Settings)
        tap(str(SettingsPage.GENERAL.summaryRes))
        tap(str(R.string.globalLabelTags))
        expect(str(R.string.tagsEmpty))
    }

    @Test
    fun locationPicker_searchesAndPicksAPlace() {
        launch()
        openTab(BottomNavItem.Tasks)
        tap(SampleData.TASK_TODAY)
        tapDesc(str(R.string.commonLabelEdit))
        tapDesc(str(R.string.locationPickerTitle))
        expect(str(R.string.locationPickerTitle))
        typeInto(str(R.string.locationPickerHint), "Bolzano")
        expect(STUB_PLACE, "the search lists what the server found")
        tap(STUB_PLACE)
        expect(str(R.string.taskDetailsTitleEdit), "picking a place returns to the task")
        expect(STUB_PLACE, "the task shows the picked place", substring = true)
    }
}
