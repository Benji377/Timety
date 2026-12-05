package io.github.benji377.timety.testutil

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import io.github.benji377.timety.data.local.TimetyDatabase
import io.github.benji377.timety.data.repository.FocusRepository
import io.github.benji377.timety.data.repository.GoalRepository
import io.github.benji377.timety.data.repository.HabitRepository
import io.github.benji377.timety.data.repository.MoodCheckInRepository
import io.github.benji377.timety.data.repository.QuickHabitRepository
import io.github.benji377.timety.data.repository.RecurringTaskRepository
import io.github.benji377.timety.data.repository.SettingsRepository
import io.github.benji377.timety.data.repository.TagRepository
import io.github.benji377.timety.data.repository.TaskRepository
import io.github.benji377.timety.data.repository.UserRepository
import io.github.benji377.timety.di.AppContainer
import io.github.benji377.timety.di.AppDispatchers
import io.github.benji377.timety.di.focusSession
import io.github.benji377.timety.services.BackupService
import io.github.benji377.timety.services.FocusTimerManager
import io.github.benji377.timety.services.Reminders
import io.github.benji377.timety.services.SystemReminders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.TestDispatcher
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * An [AppContainer] backed by an in-memory database and a throwaway settings store, so tests can
 * drive the real repositories and view models without touching the on-device data.
 *
 * Reminders and widgets are recording fakes ([recordedReminders], [recordedWidgets]); with
 * [realReminders] the reminders are the real [SystemReminders], for the tests that check alarms.
 *
 * Every coroutine of the container (Room, the settings store, the repositories) runs on
 * [testDispatcher], so a test decides when they run.
 */
class TestAppContainer(
    context: Context,
    realReminders: Boolean = false,
    /** The dispatcher every coroutine of the container runs on. */
    val testDispatcher: TestDispatcher,
    /** Starts at the real time; tests move it with [MutableClock.advanceBy] and [MutableClock.travelTo]. */
    override val clock: MutableClock = MutableClock(Instant.now().truncatedTo(ChronoUnit.MILLIS)),
) : AppContainer {
    override val dispatchers = AppDispatchers(testDispatcher, testDispatcher)

    override val applicationScope = CoroutineScope(SupervisorJob() + dispatchers.io)

    /** Exposed so tests can reach a DAO directly when a repository has no method for the setup they need. */
    val database: TimetyDatabase = Room.inMemoryDatabaseBuilder(context, TimetyDatabase::class.java)
        .setQueryCoroutineContext(testDispatcher)
        .allowMainThreadQueries()
        .build()

    private val dataStoreScope = CoroutineScope(SupervisorJob() + dispatchers.io)

    // A per-instance file isolates tests from each other.
    private val dataStoreFile =
        File(context.cacheDir, "workflow_test_${UUID.randomUUID()}.preferences_pb")

    private val testDataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = dataStoreScope,
        produceFile = { dataStoreFile },
    )

    override val taskRepository = TaskRepository(database.taskDao(), dispatchers.io)
    override val recurringTaskRepository = RecurringTaskRepository(database.recurringTaskDao(), dispatchers.io)
    override val habitRepository = HabitRepository(database.habitDao(), dispatchers.io)
    override val quickHabitRepository = QuickHabitRepository(database.quickHabitDao(), dispatchers.io)
    override val goalRepository = GoalRepository(database.goalDao(), dispatchers.io)
    override val focusRepository = FocusRepository(database.focusDao(), dispatchers.io)
    override val userRepository = UserRepository(database.userDao(), dispatchers.io)
    override val moodCheckInRepository = MoodCheckInRepository(database.moodCheckInDao(), dispatchers.io)
    override val tagRepository = TagRepository(database.tagDao(), dispatchers.io)
    override val settingsRepository = SettingsRepository(testDataStore, dataStoreScope)

    val recordedReminders = RecordingReminders()
    val recordedWidgets = RecordingWidgets()

    override val reminders: Reminders = if (realReminders) {
        SystemReminders(
            context,
            settingsRepository,
            taskRepository,
            recurringTaskRepository,
            habitRepository,
            quickHabitRepository,
            clock,
        )
    } else {
        recordedReminders
    }
    override val widgets = recordedWidgets
    override val backupService =
        BackupService(context, database, settingsRepository, reminders, dispatchers.io, clock)

    override fun tableChanges(vararg tables: String): Flow<Set<String>> =
        database.invalidationTracker.createFlow(*tables, emitInitialState = false)

    // Built eagerly, so it subscribes to the app's timer before a test can emit anything.
    override val focusSession = focusSession(FocusTimerManager)

    /** Releases the database and settings file; call from `@After` in every test that builds one. */
    fun close() {
        applicationScope.cancel()
        // Lets the cancelled coroutines finish, so the focus session's collectors leave the app's
        // timer: left subscribed, they fill its event buffer and later tests' events are dropped.
        testDispatcher.scheduler.advanceUntilIdle()
        database.close()
        dataStoreScope.cancel()
        dataStoreFile.delete()
    }
}
