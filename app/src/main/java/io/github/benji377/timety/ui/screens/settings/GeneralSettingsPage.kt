package io.github.benji377.timety.ui.screens.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import io.github.benji377.timety.R
import io.github.benji377.timety.data.model.user.MoodFrequency
import io.github.benji377.timety.data.repository.ThemeMode
import io.github.benji377.timety.ui.components.common.TextInputDialog
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.FocusColor
import io.github.benji377.timety.ui.theme.HabitColor
import io.github.benji377.timety.ui.theme.TaskColor
import io.github.benji377.timety.ui.theme.UserColor
import io.github.benji377.timety.ui.theme.WarningColor
import io.github.benji377.timety.ui.utils.quantityString
import io.github.benji377.timety.ui.viewmodel.AppViewModelProvider
import io.github.benji377.timety.ui.viewmodel.SettingsViewModel
import io.github.benji377.timety.ui.viewmodel.TagViewModel
import io.github.benji377.timety.ui.viewmodel.UserViewModel
import io.github.benji377.timety.ui.viewmodel.activityScopedViewModel
import io.github.benji377.timety.util.datetime.AppDateFormatUtils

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
    val moodCheckIns by settingsViewModel.moodCheckIns.collectAsState()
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

    NavSettingsItem(
        title = stringResource(R.string.settingsLabelName),
        subtitle = userProfile?.name.orEmpty(),
        icon = AppIcons.Person,
        iconTint = UserColor,
        trailing = SettingsTrailing.EDIT,
        onClick = { showNameDialog = true },
    )

    SettingsGroupDivider()

    SettingsHeader(stringResource(R.string.settingsSectionAppearance))
    DropdownSettingsItem(
        headlineText = stringResource(R.string.settingsLabelTheme),
        leadingIcon = { Icon(AppIcons.DarkMode, null) },
        currentLabel = currentThemeLabel,
        options = themeOptions,
        onSelect = { settingsViewModel.setThemePref(ThemeMode.fromStorage(it)) }
    )
    SwitchSettingsItem(
        title = stringResource(R.string.settingsLabelShowGreeting),
        subtitle = stringResource(R.string.settingsLabelShowGreetingSubtitle),
        icon = AppIcons.WavingHand,
        checked = showHomeGreeting,
        onCheckedChange = { settingsViewModel.setShowHomeGreeting(it) }
    )

    SettingsGroupDivider()

    SettingsHeader(stringResource(R.string.settingsSectionLocaleFormat))
    DropdownSettingsItem(
        headlineText = stringResource(R.string.settingsLabelLanguage),
        leadingIcon = { Icon(AppIcons.Language, null, tint = TaskColor) },
        currentLabel = currentLanguageLabel,
        options = languageOptions,
        onSelect = { settingsViewModel.setAppLocaleCode(it) },
        optionIcon = { value -> LanguageFlag(value) }
    )
    SwitchSettingsItem(
        title = stringResource(R.string.settingsLabelTimeFormat),
        icon = AppIcons.Schedule,
        iconTint = FocusColor,
        checked = use24HourFormat,
        onCheckedChange = { settingsViewModel.setUse24HourFormat(it) }
    )
    DropdownSettingsItem(
        headlineText = stringResource(R.string.settingsLabelDateFormat),
        leadingIcon = { Icon(AppIcons.CalendarTodayFilled, null, tint = HabitColor) },
        currentLabel = currentDateFormatLabel,
        options = dateFormatOptions,
        onSelect = { settingsViewModel.setDateFormat(it) }
    )

    SettingsGroupDivider()

    SettingsHeader(stringResource(R.string.statsPageMood))
    SwitchSettingsItem(
        title = stringResource(R.string.settingsLabelMoodCheckIns),
        subtitle = stringResource(R.string.settingsLabelMoodCheckInsSubtitle),
        icon = AppIcons.Mood,
        iconTint = HabitColor,
        checked = moodCheckIns,
        onCheckedChange = { settingsViewModel.setMoodCheckIns(it) },
    )
    if (moodCheckIns) MoodFrequencySettings(settingsViewModel, use24HourFormat)

    SettingsGroupDivider()

    NavSettingsItem(
        title = stringResource(R.string.globalLabelTags),
        subtitle = quantityString(R.plurals.settingsTagsCount, tagCount, 0, tagCount),
        icon = AppIcons.Label,
        iconTint = TaskColor,
        onClick = onNavigateToTags
    )
}

/** How often to ask for a mood and, when that is several times a day, from when on. */
@Composable
private fun MoodFrequencySettings(settingsViewModel: SettingsViewModel, use24HourFormat: Boolean) {
    val frequency by settingsViewModel.moodFrequency.collectAsState()
    val firstCheckIn by settingsViewModel.moodFirstCheckIn.collectAsState()
    val checkupTime by settingsViewModel.endOfDayCheckupTime.collectAsState()
    val schedule by settingsViewModel.moodSchedule.collectAsState()
    var timeDialogSpec by remember { mutableStateOf<TimeDialogSpec?>(null) }
    timeDialogSpec?.let { spec -> TimePickerDialogRow(spec = spec, onDismiss = { timeDialogSpec = null }) }

    val options = MoodFrequency.entries.map { moodFrequencyLabel(it) to it.storageValue }
    DropdownSettingsItem(
        headlineText = stringResource(R.string.settingsLabelMoodFrequency),
        leadingIcon = { Icon(AppIcons.Schedule, null, tint = FocusColor) },
        currentLabel = moodFrequencyLabel(frequency),
        options = options,
        onSelect = { settingsViewModel.setMoodFrequency(MoodFrequency.fromStorage(it)) },
    )
    if (!frequency.isPeriodic) return
    val title = stringResource(R.string.settingsLabelMoodFirstCheckIn)
    NavSettingsItem(
        title = title,
        subtitle = if (schedule?.hasPeriodicPrompts == false) {
            stringResource(
                R.string.settingsLabelMoodFirstCheckInLate,
                AppDateFormatUtils.formatTimeOfDay(firstCheckIn, use24HourFormat),
                AppDateFormatUtils.formatTimeOfDay(checkupTime, use24HourFormat),
            )
        } else {
            AppDateFormatUtils.formatTimeOfDay(firstCheckIn, use24HourFormat)
        },
        icon = AppIcons.WbSunny,
        iconTint = WarningColor,
        trailing = SettingsTrailing.EDIT,
        onClick = {
            timeDialogSpec = TimeDialogSpec(
                title = title,
                current = firstCheckIn,
                onSave = { settingsViewModel.setMoodFirstCheckIn(it) },
            )
        },
    )
}

@Composable
private fun moodFrequencyLabel(frequency: MoodFrequency): String = frequency.intervalHours
    ?.let { quantityString(R.plurals.settingsMoodEveryHours, it, 0, it) }
    ?: stringResource(R.string.settingsMoodEndOfDay)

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
            AppIcons.Language,
            contentDescription = null,
            modifier = Modifier.size(24.dp)
        )
    }
}
