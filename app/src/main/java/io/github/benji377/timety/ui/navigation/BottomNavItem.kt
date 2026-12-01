package io.github.benji377.timety.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import io.github.benji377.timety.R
import io.github.benji377.timety.ui.theme.FocusColor
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.ui.theme.TaskColor
import io.github.benji377.timety.ui.theme.UserColor
import io.github.benji377.timety.ui.theme.WarningColor

/** A destination in the bottom navigation bar, with its icons and section accent color. */
sealed class BottomNavItem(
    val route: String,
    @param:StringRes val titleRes: Int,
    @param:DrawableRes val iconOutlinedRes: Int,
    @param:DrawableRes val iconFilledRes: Int,
    val activeColor: Color
) {
    object Home : BottomNavItem(
        "home",
        R.string.navigationHome,
        R.drawable.ic_home,
        R.drawable.ic_home_filled,
        WarningColor
    )

    object Focus : BottomNavItem(
        "focus",
        R.string.navigationFocus,
        R.drawable.ic_coffee,
        R.drawable.ic_coffee_filled,
        FocusColor
    )

    object Tasks : BottomNavItem(
        "tasks",
        R.string.navigationTasks,
        R.drawable.ic_task,
        R.drawable.ic_task_filled,
        TaskColor
    )

    object Habits : BottomNavItem(
        "habits",
        R.string.navigationHabits,
        R.drawable.ic_alarm,
        R.drawable.ic_alarm_filled,
        HabitColor
    )

    object Settings : BottomNavItem(
        AppRoute.SETTINGS.route,
        R.string.settingsTitle,
        R.drawable.ic_settings,
        R.drawable.ic_settings_filled,
        UserColor
    )
}

/** Items shown in the bottom navigation bar, in display order. */
val BottomNavItems = listOf(
    BottomNavItem.Home,
    BottomNavItem.Focus,
    BottomNavItem.Tasks,
    BottomNavItem.Habits,
    BottomNavItem.Settings
)

/** Routes of [BottomNavItems], for membership checks on every navigation. */
val BottomNavRoutes: Set<String> = BottomNavItems.mapTo(HashSet()) { it.route }
