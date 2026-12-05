package io.github.benji377.timety.util

import android.content.Context
import android.content.res.Configuration
import io.github.benji377.timety.data.repository.SettingsRepository
import io.github.benji377.timety.di.appContainer
import java.util.Locale

/** Applies a user-selected locale override to a [Context] for per-app language switching. */
object LocaleHelper {
    /** The locale [code] picks; null for `"system"` (or a blank code), which follows the device. */
    fun localeOf(code: String): Locale? =
        if (code.isBlank() || code == SettingsRepository.DEFAULT_APP_LOCALE_CODE) null else Locale.forLanguageTag(code)

    /** [context] in the language [code] picks; the device's language leaves it unchanged. */
    fun wrap(context: Context, code: String): Context {
        val locale = localeOf(code) ?: return context
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return context.createConfigurationContext(config)
    }
}

/**
 * The application context in the language picked in Settings, for text made outside an activity:
 * notifications, their channels and actions, and widgets.
 */
suspend fun Context.inAppLanguage(): Context =
    LocaleHelper.wrap(applicationContext, appContainer.settingsRepository.appLocaleCode.get())
