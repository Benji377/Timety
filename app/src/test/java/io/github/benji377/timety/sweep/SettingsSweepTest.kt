package io.github.benji377.timety.sweep

import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.data.repository.ThemeMode
import io.github.benji377.timety.testutil.SampleData
import io.github.benji377.timety.testutil.drive
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.ui.screens.settings.SettingsPage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

/**
 * Walk 15: the settings landing page, every page with its dialogs and pickers, and the tag manager.
 * The links and system pages they open are [io.github.benji377.timety.ExternalLinksTest]'s.
 */
class SettingsSweepTest : SweepTest() {
    private val settings get() = container.settingsRepository

    private fun <T> stored(flow: Flow<T>): T = drive { flow.first() }

    @Test
    fun settings_everyPageItsDialogsAndTheTags() {
        launch()
        openTab(BottomNavItem.Settings)
        val landingSummary = str(SettingsPage.GENERAL.summaryRes)
        SettingsPage.entries.forEach { page ->
            openSettingsPage(page)
            // Summaries only exist on the landing page, so their absence proves the page replaced it.
            expectGone(landingSummary)
            pressBack()
            expect(landingSummary, "Back from ${page.name} returns to the landing page")
        }

        openSettingsPage(SettingsPage.GENERAL)
        tap(str(R.string.settingsLabelName))
        expect(str(R.string.userEditNameTitle), "the name dialog opens")
        typeInto("Bobert", "Ada")
        tapLast(str(R.string.commonLabelSave))
        assertEquals("Ada", stored(container.userRepository.userProfile)?.name)
        tap(str(R.string.settingsLabelTheme))
        tap(str(R.string.settingsLabelThemeDark))
        assertEquals(ThemeMode.DARK, stored(settings.themePref.flow))
        tap(str(R.string.settingsLabelDateFormat))
        expect(str(R.string.settingsLabelDateFormatSystemYMD), "the date format options open")
        tap(str(R.string.settingsLabelDateFormatSystemYMD))
        tap(str(R.string.settingsLabelTimeFormat))
        tap(str(R.string.settingsLabelLanguage))
        expect(str(R.string.settingsLabelLanguageSystem), "the language list opens")
        dismiss()
        tap(str(R.string.settingsLabelShowGreeting))
        assertFalse("the greeting switch is stored", stored(settings.showHomeGreeting.flow))

        tap(str(R.string.globalLabelTags))
        expect(SampleData.TAG)
        tap(str(R.string.focusTagsLabelAdd))
        expect(str(R.string.focusTagsLabelName), "the new tag dialog opens")
        typeInto(str(R.string.focusTagsLabelName), "Reading")
        tapLast(str(R.string.focusTagsLabelAdd))
        assertTrue(stored(container.tagRepository.allTags).any { it.name == "Reading" })
        tapDesc(str(R.string.focusTagsLabelEdit))
        expect(str(R.string.focusTagsLabelColor), "the edit dialog opens")
        typeInto(SampleData.TAG, "Chores")
        tapLast(str(R.string.commonLabelSave))
        assertTrue(stored(container.tagRepository.allTags).any { it.name == "Chores" })
        tapDesc(str(R.string.commonLabelDelete))
        expect(str(R.string.focusTagsDialogTitleDelete), "deleting asks first")
        tapLast(str(R.string.commonLabelDelete))
        assertEquals(1, stored(container.tagRepository.allTags).size)
        pressBack()
        pressBack()

        openSettingsPage(SettingsPage.FOCUS)
        tap(str(R.string.settingsLabelFocusGoal))
        expect(str(R.string.commonLabelSave), "the daily goal dialog opens")
        dismiss()
        tap(str(R.string.settingsLabelAutoDnd))
        expect(str(R.string.settingsDndPermissionDialogTitle), "turning on auto-DND without access asks for it")
        dismiss()
        tap(str(R.string.settingsLabelKeepScreenOn))
        assertTrue(stored(settings.keepScreenOnDuringFocus.flow))
        pressBack()

        openSettingsPage(SettingsPage.TASKS)
        tap(str(R.string.settingsLabelUpcomingTask))
        expect(str(R.string.settingsDialogUnitDays), "the horizon dialog opens", substring = true)
        dismiss()
        tap(str(R.string.settingsLabelAutoSkip))
        expect(str(R.string.settingsAutoSkipHint), "the auto-skip dialog opens", substring = true)
        dismiss()
        pressBack()

        openSettingsPage(SettingsPage.NOTIFICATIONS)
        tap(str(R.string.settingsLabelDailyMotivation))
        expectPicker("the motivation time picker")
        dismiss()
        tap(str(R.string.settingsLabelEodCheckup))
        expectPicker("the evening check-in time picker")
        dismiss()
        pressBack()

        openSettingsPage(SettingsPage.MOOD)
        tap(str(R.string.settingsLabelMoodFrequency))
        tap(str(R.string.settingsMoodSetTimes))
        expect(str(R.string.settingsLabelMoodDays))
        tap(str(R.string.habitDetailReminderAddTime))
        expectPicker("the set time picker")
        // The picker starts at noon.
        tapLast(str(R.string.commonLabelConfirm))
        val mood = stored(settings.moodSchedule.flow)
        assertEquals(MoodFrequency.SET_TIMES, mood.frequency)
        assertTrue("the picked time is added: ${mood.times}", LocalTime.NOON in mood.times)
        pressBack()

        openSettingsPage(SettingsPage.FORMS)
        expect(str(R.string.settingsFormsHint), substring = true)
        tap(str(R.string.globalLabelHabits))
        expect(str(R.string.settingsFormsStackInfo), substring = true)
        tap(str(R.string.globalLabelTasks))
        expect(str(R.string.settingsFormsPriorityInfo), substring = true)
        pressBack()

        openSettingsPage(SettingsPage.ADVANCED)
        tap(str(R.string.settingsLabelLocationApi))
        expect(str(R.string.commonLabelSave), "the endpoint dialog opens")
        dismiss()
        tap(str(R.string.settingsLabelBlockScreenCapture))
        assertTrue(stored(settings.blockScreenCapture.flow))
        pressBack()
    }
}
