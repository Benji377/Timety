package io.github.benji377.timety.sweep

import io.github.benji377.timety.R
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.ui.screens.settings.SettingsPage
import org.junit.Test

/** Walk 1: with nothing stored, every list says so instead of showing a blank screen. */
class EmptyStatesSweepTest : SweepTest() {
    @Test
    fun everyList_saysItIsEmpty() {
        launch(seed = false)
        expect(str(R.string.homeDailyGoalDone), "Home says there is nothing to do")

        openTab(BottomNavItem.Tasks)
        expect(str(R.string.taskListEmpty))
        tapDesc(str(R.string.recurringTasksTitle))
        expect(str(R.string.recurringTasksEmpty))
        pressBack()

        openTab(BottomNavItem.Habits)
        expect(str(R.string.habitScreenEmpty))
        tapDesc(str(R.string.quickHabitsTitle))
        expect(str(R.string.quickHabitsScreenEmpty))
        pressBack()
        tapDesc(str(R.string.goalsTitle))
        expect(str(R.string.goalsEmpty))
        pressBack()

        openTab(BottomNavItem.Focus)
        tapDesc(str(R.string.focusHistoryTitle))
        expect(str(R.string.focusHistoryEmpty))
        pressBack()

        openTab(BottomNavItem.Settings)
        tap(str(SettingsPage.GENERAL.summaryRes))
        tap(str(R.string.globalLabelTags))
        expect(str(R.string.tagsEmpty))
    }
}
