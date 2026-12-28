package io.github.benji377.timety.ui.screens.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.R
import io.github.benji377.timety.ui.components.common.NeoIconButton
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.AppTheme
import androidx.compose.foundation.layout.padding

/** Settings landing page: one row per [SettingsPage] on the landing list, and About in the top bar. */
@Composable
fun SettingsScreen(
    onOpenPage: (SettingsPage) -> Unit,
) {
    SettingsPageScaffold(
        title = stringResource(R.string.settingsTitle),
        onNavigateBack = null,
        actions = {
            NeoIconButton(
                onClick = { onOpenPage(SettingsPage.ABOUT) },
                icon = AppIcons.Info,
                contentDescription = stringResource(SettingsPage.ABOUT.titleRes),
                modifier = Modifier.padding(end = AppTheme.spaceSmall),
            )
        },
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        SettingsPage.entries.filter { it.onLanding }.forEach { page ->
            NavSettingsItem(
                title = stringResource(page.titleRes),
                subtitle = stringResource(page.summaryRes),
                icon = ImageVector.vectorResource(page.iconRes),
                iconTint = page.iconTint,
                onClick = { onOpenPage(page) },
            )
        }
    }
}

/** Renders one settings subpage inside the shared page frame. */
@Composable
fun SettingsPageScreen(
    page: SettingsPage,
    onNavigateBack: () -> Unit,
    onNavigateToTags: () -> Unit,
) {
    SettingsPageScaffold(
        title = stringResource(page.titleRes),
        onNavigateBack = onNavigateBack,
    ) {
        when (page) {
            SettingsPage.GENERAL -> GeneralSettings(onNavigateToTags = onNavigateToTags)
            SettingsPage.FOCUS -> FocusSettings()
            SettingsPage.TASKS -> TasksSettings()
            SettingsPage.HABITS -> HabitsSettings()
            SettingsPage.MOOD -> MoodSettings()
            SettingsPage.FORMS -> FormsSettings()
            SettingsPage.NOTIFICATIONS -> NotificationSettings()
            SettingsPage.DATA_BACKUP -> DataBackupSettings()
            SettingsPage.ADVANCED -> AdvancedSettings()
            SettingsPage.ABOUT -> AboutSettings()
        }
    }
}
