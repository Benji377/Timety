package io.github.benji377.timety.sweep

import android.content.Intent
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.data.repository.ThemeMode
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.ui.screens.settings.SettingsPage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** Every settings page with its dialogs and pickers, and the links that leave the app. */
class SettingsSweepTest : SweepTest() {
    private val settings get() = container.settingsRepository

    private fun openPage(page: SettingsPage) {
        launch(seed = false)
        openTab(BottomNavItem.Settings)
        tap(str(page.summaryRes))
    }

    // Activity result launchers start from the activity, plain links from either.
    private fun nextActivity(): Intent? {
        var intent: Intent? = null
        scenario { intent = shadowOf(it).nextStartedActivity }
        return intent ?: shadowOf(app).nextStartedActivity
    }

    @Test
    fun general_nameThemeAndFormats() {
        openPage(SettingsPage.GENERAL)

        tap(str(R.string.settingsLabelName))
        expect(str(R.string.userEditNameTitle), "the name dialog opens")
        typeInto("Bobert", "Ada")
        tapLast(str(R.string.commonLabelSave))
        assertTrue(awaitTrue { runBlocking { container.userRepository.userProfile.first() }?.name == "Ada" })

        tap(str(R.string.settingsLabelTheme))
        tap(str(R.string.settingsLabelThemeDark))
        assertTrue(awaitTrue { runBlocking { settings.themePrefFlow.first() } == ThemeMode.DARK })

        tap(str(R.string.settingsLabelDateFormat))
        expect(str(R.string.settingsLabelDateFormatSystemYMD), "the date format options open")
        tap(str(R.string.settingsLabelDateFormatSystemYMD))

        tap(str(R.string.settingsLabelTimeFormat))
        tap(str(R.string.settingsLabelLanguage))
        expect(str(R.string.settingsLabelLanguageSystem), "the language list opens")
        dismiss()
    }

    @Test
    fun focus_goalDialog_andDndAsksForAccess() {
        openPage(SettingsPage.FOCUS)

        tap(str(R.string.settingsLabelFocusGoal))
        expect(str(R.string.commonLabelSave), "the daily goal dialog opens")
        dismiss()

        tap(str(R.string.settingsLabelAutoDnd))
        expect(str(R.string.settingsDndPermissionDialogTitle), "turning on auto-DND without access asks for it")
        dismiss()

        tap(str(R.string.settingsLabelKeepScreenOn))
        assertTrue(awaitTrue { runBlocking { settings.keepScreenOnDuringFocusFlow.first() } })
    }

    @Test
    fun tasks_horizonAndAutoSkipDialogs() {
        openPage(SettingsPage.TASKS)
        tap(str(R.string.settingsLabelUpcomingTask))
        expect(str(R.string.settingsDialogUnitDays), "the horizon dialog opens", substring = true)
        dismiss()
        tap(str(R.string.settingsLabelAutoSkip))
        expect(str(R.string.settingsAutoSkipHint), "the auto-skip dialog opens", substring = true)
        dismiss()
    }

    @Test
    fun notifications_timePickers_andSystemSettings() {
        openPage(SettingsPage.NOTIFICATIONS)
        tap(str(R.string.settingsLabelDailyMotivation))
        expectPicker("the motivation time picker")
        dismiss()
        tap(str(R.string.settingsLabelEodCheckup))
        expectPicker("the evening check-in time picker")
        dismiss()

        tap(str(R.string.settingsLabelBackgroundActivity))
        assertTrue("background activity opens the system settings", nextActivity() != null)
    }

    @Test
    fun mood_frequencyAndDays() {
        openPage(SettingsPage.MOOD)
        tap(str(R.string.settingsLabelMoodFrequency))
        tap(str(R.string.settingsMoodSetTimes))
        expect(str(R.string.settingsLabelMoodDays))
        expect("09:00", "set times lists the default times")
        tap(str(R.string.settingsLabelMoodFrequency))
        tap(str(R.string.settingsMoodEndOfDay))
        assertTrue(awaitTrue { runBlocking { settings.moodScheduleFlow.first() }.frequency == MoodFrequency.END_OF_DAY })
    }

    @Test
    fun forms_everyTabTogglesItsInputs() {
        openPage(SettingsPage.FORMS)
        expect(str(R.string.settingsFormsHint), substring = true)
        tap(str(R.string.globalLabelHabits))
        expect(str(R.string.settingsFormsStackInfo), substring = true)
        tap(str(R.string.globalLabelTasks))
        expect(str(R.string.settingsFormsPriorityInfo), substring = true)
    }

    @Test
    fun dataBackup_exportAndImportOpenTheFilePicker() {
        openPage(SettingsPage.DATA_BACKUP)
        tap(str(R.string.settingsLabelExportData))
        expect(str(R.string.backupExportTitle), "export asks where to")
        tap(str(R.string.backupActionSaveDevice))
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, nextActivity()?.action)
        tap(str(R.string.settingsLabelImportData))
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, nextActivity()?.action)
    }

    @Test
    fun advanced_locationApiDialog_andScreenCapture() {
        openPage(SettingsPage.ADVANCED)
        tap(str(R.string.settingsLabelLocationApi))
        expect(str(R.string.commonLabelSave), "the endpoint dialog opens")
        dismiss()
        tap(str(R.string.settingsLabelBlockScreenCapture))
        assertTrue(awaitTrue { runBlocking { settings.blockScreenCaptureFlow.first() } })
    }

    @Test
    fun about_linksLeaveTheApp() {
        openPage(SettingsPage.ABOUT)
        listOf(
            R.string.settingsLabelGuides,
            R.string.settingsLabelSourceCode,
            R.string.settingsLabelFeedback,
            R.string.settingsLabelDonate,
        ).forEach { label ->
            tap(str(label))
            assertEquals("${str(label)} opens a link", Intent.ACTION_VIEW, nextActivity()?.action)
        }
        expect(str(R.string.settingsLabelVersion, "").trim(), substring = true)
    }
}
