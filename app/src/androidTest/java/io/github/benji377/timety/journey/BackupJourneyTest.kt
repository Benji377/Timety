package io.github.benji377.timety.journey

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benji377.timety.R
import io.github.benji377.timety.data.repository.ThemeMode
import io.github.benji377.timety.testutil.SampleData
import io.github.benji377.timety.testutil.awaitTrue
import io.github.benji377.timety.ui.navigation.BottomNavItem
import io.github.benji377.timety.ui.screens.settings.SettingsPage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Journey 9: backup. With one of everything and a few settings changed, the user exports to a
 * file, the phone loses the app's data, and importing the file brings every item, setting and
 * reminder back. The system file picker is answered with a file of the test's own.
 */
@RunWith(AndroidJUnit4::class)
class BackupJourneyTest : JourneyTest() {
    private val file get() = File(context.cacheDir, "journey-backup.json")

    override suspend fun configure() {
        SampleData.seed(container)
        settings.saveDateFormat("dd.MM.yyyy")
        settings.saveUse24HourFormat(false)
        settings.saveUpcomingTasksHorizon(10)
        settings.saveThemePref(ThemeMode.DARK)
        settings.saveDailyMotivationTime("07:15")
        container.userRepository.initializeIfNeeded()
        container.userRepository.userProfile.first()?.let { container.userRepository.updateUserProfile(it.copy(name = "Ada")) }
    }

    @Before
    fun answerTheFilePicker() {
        file.delete()
        Intents.init()
        val picked = Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
        intending(hasAction(Intent.ACTION_CREATE_DOCUMENT)).respondWith(picked)
        intending(hasAction(Intent.ACTION_OPEN_DOCUMENT)).respondWith(picked)
    }

    @After
    fun releaseTheFilePicker() {
        Intents.release()
        file.delete()
    }

    // Everything a backup carries, as the repositories hand it out.
    private fun snapshot(): Map<String, Any?> = runBlocking {
        mapOf(
            "tasks" to container.taskRepository.allTasks.first().sortedBy { it.task.id },
            // Row ids the database counts up are given anew on import.
            "recurring" to container.recurringTaskRepository.allRecurringTasks.first().sortedBy { it.task.id }
                .map { recurring -> recurring.copy(log = recurring.log.map { it.copy(id = 0) }) },
            "habits" to container.habitRepository.allHabits.first().sortedBy { it.id },
            "completions" to container.habitRepository.allCompletions.first().map { it.copy(id = 0) }.sortedBy { it.completionDate },
            "stacks" to container.habitRepository.allStacks.first(),
            "quick habits" to container.quickHabitRepository.allQuickHabits.first(),
            "goals" to container.goalRepository.allGoalsWithEntries.first().map { goal -> goal.goal to goal.entries.map { it.copy(id = 0) } },
            "sessions" to container.focusRepository.allSessions.first().sortedBy { it.id },
            "modes" to container.focusRepository.allModes.first().sortedBy { it.id },
            "tags" to container.tagRepository.allTags.first().sortedBy { it.id },
            "moods" to container.moodCheckInRepository.allCheckIns.first().sortedBy { it.id },
            "name" to container.userRepository.userProfile.first()?.name,
            "date format" to settings.dateFormatFlow.first(),
            "24 hours" to settings.use24HourFormatFlow.first(),
            "horizon" to settings.upcomingTasksHorizonFlow.first(),
            "theme" to settings.themePrefFlow.first(),
            "task form" to settings.taskSkeletonFlow.first(),
            "mood" to settings.moodScheduleFlow.first(),
            "daily focus" to settings.dailyFocusTargetFlow.first(),
            "motivation" to settings.dailyMotivationTimeFlow.first(),
        )
    }

    @Test
    fun exportWipeImport_bringsEverythingBack() {
        val before = snapshot()
        val armedBefore = DeviceAlarms.reminders()
        assertTrue("the sample arms reminders", armedBefore.isNotEmpty())

        openTab(BottomNavItem.Settings)
        tap(str(SettingsPage.DATA_BACKUP.summaryRes))
        tap(str(R.string.settingsLabelExportData))
        tap(str(R.string.backupActionSaveDevice))
        expect(str(R.string.backupExportSuccess), "the export says it's saved")
        assertTrue("the backup is written", awaitTrue { file.length() > 0 })

        // The phone loses the app's data, as after a reinstall.
        wipe()
        relaunch()
        // The built-in focus modes come back on their own; everything else is gone.
        snapshot().filter { it.key != "modes" && it.value is List<*> }.forEach { (key, items) ->
            assertTrue("$key are gone after the wipe: $items", (items as List<*>).isEmpty())
        }
        assertTrue("only built-in modes are left", runBlocking { container.focusRepository.allModes.first() }.all { it.isSystem })

        openTab(BottomNavItem.Settings)
        tap(str(SettingsPage.DATA_BACKUP.summaryRes))
        tap(str(R.string.settingsLabelImportData))
        expect(str(R.string.backupImportConfirmTitle), "importing asks first, since it replaces the data")
        tapLast(str(R.string.commonLabelConfirm))
        expect(str(R.string.backupRestoreSuccessTitle))
        tap(str(R.string.commonButtonGotIt))
        relaunch()

        val after = snapshot()
        before.keys.forEach { key -> assertEquals("$key comes back", before[key], after[key]) }
        assertTrue("every reminder is armed again: ${DeviceAlarms.describe()}", awaitTrue {
            DeviceAlarms.reminders().containsAll(armedBefore)
        })
        openTab(BottomNavItem.Tasks)
        expect(SampleData.TASK_OVERDUE, "and the list shows it")
    }
}
