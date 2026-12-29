package io.github.benji377.timety.ui.screens.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import io.github.benji377.timety.R
import io.github.benji377.timety.ui.navigation.AppRoute
import io.github.benji377.timety.ui.theme.FocusColor
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.ui.theme.TaskColor
import io.github.benji377.timety.ui.theme.WarningAccent

/**
 * A settings subpage. The landing list and the nav graph are both built from [entries], so a new
 * page needs only an entry here and a branch in [SettingsPageScreen]. A page that isn't [onLanding]
 * is opened another way, such as About from the landing page's top bar.
 */
enum class SettingsPage(
    private val routeSegment: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val summaryRes: Int,
    @param:DrawableRes val iconRes: Int,
    val iconTint: Color,
    val onLanding: Boolean = true,
) {
    GENERAL(
        "general",
        R.string.settingsSectionGeneral,
        R.string.settingsPageGeneralSummary,
        R.drawable.ic_tune,
        TaskColor,
    ),
    FOCUS(
        "focus",
        R.string.settingsSectionFocus,
        R.string.settingsPageFocusSummary,
        R.drawable.ic_timer,
        FocusColor,
    ),
    TASKS(
        "tasks",
        R.string.settingsSectionTasks,
        R.string.settingsPageTasksSummary,
        R.drawable.ic_task_alt,
        TaskColor,
    ),
    HABITS(
        "habits",
        R.string.globalLabelHabits,
        R.string.settingsPageHabitsSummary,
        R.drawable.ic_alarm,
        HabitColor,
    ),
    MOOD(
        "mood",
        R.string.statsPageMood,
        R.string.settingsPageMoodSummary,
        R.drawable.ic_moods,
        WarningAccent,
    ),
    FORMS(
        "forms",
        R.string.settingsSectionForms,
        R.string.settingsPageFormsSummary,
        R.drawable.ic_edit_note,
        HabitColor,
    ),
    NOTIFICATIONS(
        "notifications",
        R.string.settingsSectionNotifications,
        R.string.settingsPageNotificationsSummary,
        R.drawable.ic_notifications,
        WarningAccent,
    ),
    DATA_BACKUP(
        "data_backup",
        R.string.settingsSectionDataBackup,
        R.string.settingsPageDataBackupSummary,
        R.drawable.ic_settings_backup_restore,
        HabitColor,
    ),
    ADVANCED(
        "advanced",
        R.string.settingsSectionAdvanced,
        R.string.settingsPageAdvancedSummary,
        R.drawable.ic_build,
        WarningAccent,
    ),
    ABOUT(
        "about",
        R.string.settingsSectionAbout,
        R.string.settingsPageAboutSummary,
        R.drawable.ic_info,
        FocusColor,
        onLanding = false,
    );

    /** Nav route of this page, nested under [AppRoute.SETTINGS]. */
    val route: String get() = "${AppRoute.SETTINGS.route}/$routeSegment"
}
