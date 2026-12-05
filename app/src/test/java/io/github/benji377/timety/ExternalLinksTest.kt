package io.github.benji377.timety

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import io.github.benji377.timety.data.repository.SettingsRepository
import io.github.benji377.timety.sweep.SweepTest
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.ui.screens.settings.ExternalLink
import io.github.benji377.timety.ui.screens.settings.SettingsPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.net.URI

/**
 * What leaves the app: every web link is https, and every system page, file picker and link opens
 * from its screen with the right action and data.
 */
class ExternalLinksTest : SweepTest() {
    @Test
    fun everyWebAddress_isHttpsWithAHost() {
        (ExternalLink.entries.map { it.url } + SettingsRepository.DEFAULT_LOCATION_API_ENDPOINT).forEach { url ->
            val uri = URI(url)
            assertEquals(url, "https", uri.scheme)
            assertFalse(url, uri.host.isNullOrBlank())
        }
    }

    @Test
    fun everySystemPagePickerAndLink_opensFromItsScreen() {
        // Neither access is granted, so both rows offer the way to the system page.
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationPolicyAccessGranted(false)
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        launch()
        openTab(BottomNavItem.Settings)

        openSettingsPage(SettingsPage.FOCUS)
        tap(str(R.string.settingsLabelAutoDnd))
        expect(str(R.string.settingsDndPermissionDialogTitle), "Do Not Disturb first says why")
        tapLast(str(R.string.commonLabelOpenSettings))
        assertEquals(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, nextActivity()?.action)
        pressBack()

        openSettingsPage(SettingsPage.NOTIFICATIONS)
        tap(str(R.string.settingsLabelExactAlarms))
        nextActivity().let {
            assertEquals(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, it?.action)
            assertEquals("the app's own page", Uri.fromParts("package", app.packageName, null), it?.data)
        }
        tap(str(R.string.settingsLabelBackgroundActivity))
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, nextActivity()?.action)
        pressBack()

        openSettingsPage(SettingsPage.DATA_BACKUP)
        tap(str(R.string.settingsLabelExportData))
        expect(str(R.string.backupExportTitle), "export asks where to")
        tap(str(R.string.backupActionSaveDevice))
        nextActivity().let {
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, it?.action)
            assertEquals("application/json", it?.type)
            assertTrue("a file name is suggested: ${it?.extras}", it?.getStringExtra(Intent.EXTRA_TITLE).orEmpty().endsWith(".json"))
        }
        tap(str(R.string.settingsLabelExportData))
        tap(str(R.string.backupActionShareCloud))
        nextActivity().let { chooser ->
            assertEquals(Intent.ACTION_CHOOSER, chooser?.action)
            val share = chooser?.let { IntentCompat.getParcelableExtra(it, Intent.EXTRA_INTENT, Intent::class.java) }
            assertEquals(Intent.ACTION_SEND, share?.action)
            assertEquals("application/json", share?.type)
            assertNotNull("the backup file goes along", IntentCompat.getParcelableExtra(share!!, Intent.EXTRA_STREAM, Uri::class.java))
            assertTrue("the receiver may read it", share.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        }
        tap(str(R.string.settingsLabelImportData))
        nextActivity().let {
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, it?.action)
            assertEquals(listOf("application/json"), it?.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.toList())
        }
        pressBack()

        openSettingsPage(SettingsPage.ABOUT)
        mapOf(
            R.string.settingsLabelGuides to ExternalLink.GUIDES,
            R.string.settingsLabelFeedback to ExternalLink.FEEDBACK,
            R.string.settingsLabelDonate to ExternalLink.DONATE,
            R.string.settingsLabelSourceCode to ExternalLink.SOURCE_CODE,
        ).forEach { (label, link) ->
            tap(str(label))
            nextActivity().let {
                assertEquals(Intent.ACTION_VIEW, it?.action)
                assertEquals(str(label), link.url.toUri(), it?.data)
            }
        }
        expect(str(R.string.settingsLabelVersion, "").trim(), substring = true)
    }
}
