package io.github.benji377.timety.ui.screens.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.WavingHand
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.benji377.timety.ui.components.common.TextInputDialog
import io.github.benji377.timety.ui.theme.UserColor
import io.github.benji377.timety.ui.theme.WarningColor
import io.github.benji377.timety.ui.utils.LocalDateFormatSettings
import io.github.benji377.timety.ui.viewmodel.AppViewModelProvider
import io.github.benji377.timety.ui.viewmodel.UserViewModel
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import io.github.benji377.timety.R
import io.github.benji377.timety.data.repository.ThemeMode
import io.github.benji377.timety.ui.theme.FocusColor
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.ui.theme.TaskColor
import io.github.benji377.timety.ui.utils.quantityString
import io.github.benji377.timety.ui.viewmodel.SettingsViewModel
import io.github.benji377.timety.ui.viewmodel.TagViewModel
import io.github.benji377.timety.ui.viewmodel.activityScopedViewModel

/** General settings: appearance, language and date/time formatting, then tags. */
@Composable
internal fun GeneralSettings(
    onNavigateToTags: () -> Unit,
    settingsViewModel: SettingsViewModel = activityScopedViewModel(),
    tagViewModel: TagViewModel = activityScopedViewModel(),
    userViewModel: UserViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val userProfile by userViewModel.userProfile.collectAsState()
    var showNameDialog by remember { mutableStateOf(false) }
    // UI preview: mood settings live only in this screen's state.
    var moodEnabled by rememberSaveable { mutableStateOf(true) }
    var moodFrequency by rememberSaveable { mutableStateOf("once") }
    var firstCheckIn by rememberSaveable { mutableStateOf("09:00") }
    var timeDialogSpec by remember { mutableStateOf<TimeDialogSpec?>(null) }
    val use24Hour = LocalDateFormatSettings.current.use24HourFormat
    val tagCount = tagViewModel.allTags.collectAsState().value.size
    val themePref by settingsViewModel.themePref.collectAsState()
    val showHomeGreeting by settingsViewModel.showHomeGreeting.collectAsState()
    val appLocaleCode by settingsViewModel.appLocaleCode.collectAsState()
    val use24HourFormat by settingsViewModel.use24HourFormat.collectAsState()
    val dateFormat by settingsViewModel.dateFormat.collectAsState()

    // Option label maps: each pair is (display label, stored value) for a settings dropdown.
    val themeOptions = listOf(
        stringResource(R.string.settingsLabelThemeLight) to ThemeMode.LIGHT.storageValue,
        stringResource(R.string.settingsLabelThemeDark) to ThemeMode.DARK.storageValue,
        stringResource(R.string.settingsLabelThemeSystem) to ThemeMode.SYSTEM.storageValue
    )
    val currentThemeLabel = themeOptions.firstOrNull { it.second == themePref.storageValue }?.first
        ?: stringResource(R.string.settingsLabelThemeSystem)

    val languageOptions = listOf(
        stringResource(R.string.settingsLabelLanguageSystem) to "system",
        "English" to "en",
        "Deutsch" to "de",
        "Bahasa Indonesia" to "id",
        "Italiano" to "it",
        "Ladin" to "lld",
        "Русский" to "ru",
        "Chinese" to "zh-CN"
    )
    val currentLanguageLabel = languageOptions.firstOrNull { it.second == appLocaleCode }?.first
        ?: stringResource(R.string.settingsLabelLanguageSystem)

    val dateFormatOptions = listOf(
        stringResource(R.string.settingsLabelDateFormatSystem) to "System",
        stringResource(R.string.settingsLabelDateFormatSystemDMY) to "dd/MM/yyyy",
        stringResource(R.string.settingsLabelDateFormatSystemMDY) to "MM/dd/yyyy",
        stringResource(R.string.settingsLabelDateFormatSystemYMD) to "yyyy-MM-dd",
        stringResource(R.string.settingsLabelDateFormatSystemDotDMY) to "dd.MM.yyyy"
    )
    val currentDateFormatLabel = dateFormatOptions.firstOrNull { it.second == dateFormat }?.first
        ?: stringResource(R.string.settingsLabelDateFormatSystem)

    TextInputDialog(
        visible = showNameDialog,
        title = stringResource(R.string.userEditNameTitle),
        labelText = stringResource(R.string.userEditNameHint),
        initialValue = userProfile?.name.orEmpty(),
        onConfirm = {
            userViewModel.updateName(it)
            showNameDialog = false
        },
        onDismiss = { showNameDialog = false },
    )
    timeDialogSpec?.let { spec ->
        TimePickerDialogRow(spec = spec, onDismiss = { timeDialogSpec = null })
    }

    NavSettingsItem(
        title = "Name",
        subtitle = userProfile?.name.orEmpty(),
        icon = Icons.Outlined.Person,
        iconTint = UserColor,
        trailing = SettingsTrailing.EDIT,
        onClick = { showNameDialog = true },
    )

    SettingsGroupDivider()

    SettingsHeader(stringResource(R.string.settingsSectionAppearance))
    DropdownSettingsItem(
        headlineText = stringResource(R.string.settingsLabelTheme),
        leadingIcon = { Icon(Icons.Outlined.DarkMode, null) },
        currentLabel = currentThemeLabel,
        options = themeOptions,
        onSelect = { settingsViewModel.setThemePref(ThemeMode.fromStorage(it)) }
    )
    SwitchSettingsItem(
        title = stringResource(R.string.settingsLabelShowGreeting),
        subtitle = stringResource(R.string.settingsLabelShowGreetingSubtitle),
        icon = Icons.Outlined.WavingHand,
        checked = showHomeGreeting,
        onCheckedChange = { settingsViewModel.setShowHomeGreeting(it) }
    )

    SettingsGroupDivider()

    SettingsHeader(stringResource(R.string.settingsSectionLocaleFormat))
    DropdownSettingsItem(
        headlineText = stringResource(R.string.settingsLabelLanguage),
        leadingIcon = { Icon(Icons.Filled.Language, null, tint = TaskColor) },
        currentLabel = currentLanguageLabel,
        options = languageOptions,
        onSelect = { settingsViewModel.setAppLocaleCode(it) },
        optionIcon = { value -> LanguageFlag(value) }
    )
    SwitchSettingsItem(
        title = stringResource(R.string.settingsLabelTimeFormat),
        icon = Icons.Filled.AccessTime,
        iconTint = FocusColor,
        checked = use24HourFormat,
        onCheckedChange = { settingsViewModel.setUse24HourFormat(it) }
    )
    DropdownSettingsItem(
        headlineText = stringResource(R.string.settingsLabelDateFormat),
        leadingIcon = { Icon(Icons.Filled.CalendarToday, null, tint = HabitColor) },
        currentLabel = currentDateFormatLabel,
        options = dateFormatOptions,
        onSelect = { settingsViewModel.setDateFormat(it) }
    )

    SettingsGroupDivider()

    SettingsHeader("Mood")
    SwitchSettingsItem(
        title = "Mood check-ins",
        subtitle = "Ask how you feel and show your mood in Stats and Calendar",
        icon = Icons.Outlined.Mood,
        iconTint = HabitColor,
        checked = moodEnabled,
        onCheckedChange = { moodEnabled = it },
    )
    if (moodEnabled) {
        val frequencyOptions = listOf(
            "Once, at the end of the day" to "once",
            "Every 2 hours" to "2",
            "Every 3 hours" to "3",
            "Every 4 hours" to "4",
        )
        DropdownSettingsItem(
            headlineText = "Ask how I feel",
            leadingIcon = { Icon(Icons.Outlined.Schedule, null, tint = FocusColor) },
            currentLabel = frequencyOptions.first { it.second == moodFrequency }.first,
            options = frequencyOptions,
            onSelect = { moodFrequency = it },
        )
        if (moodFrequency != "once") {
            NavSettingsItem(
                title = "First check-in",
                subtitle = AppDateFormatUtils.formatTimeOfDay(firstCheckIn, use24Hour),
                icon = Icons.Outlined.WbSunny,
                iconTint = WarningColor,
                trailing = SettingsTrailing.EDIT,
                onClick = {
                    timeDialogSpec = TimeDialogSpec(
                        title = "First check-in",
                        current = firstCheckIn,
                        onSave = { firstCheckIn = it },
                    )
                },
            )
        }
    }

    SettingsGroupDivider()

    NavSettingsItem(
        title = stringResource(R.string.globalLabelTags),
        subtitle = quantityString(R.plurals.settingsTagsCount, tagCount, 0, tagCount),
        icon = Icons.AutoMirrored.Outlined.Label,
        iconTint = TaskColor,
        onClick = onNavigateToTags
    )
}

/** Flag for a stored locale code, or a globe for "system". */
@Composable
private fun LanguageFlag(localeCode: String) {
    val flagName = when (localeCode) {
        "en" -> "gb"
        "de" -> "de"
        "id" -> "id"
        "it" -> "it"
        "lld" -> "lld"
        "ru" -> "ru"
        "zh-CN" -> "zh"
        else -> null
    }
    if (flagName != null) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data("file:///android_asset/flags/$flagName.svg")
                .decoderFactory(SvgDecoder.Factory())
                .build(),
            contentDescription = null,
            modifier = Modifier.size(24.dp)
        )
    } else {
        Icon(
            Icons.Filled.Language,
            contentDescription = null,
            modifier = Modifier.size(24.dp)
        )
    }
}
