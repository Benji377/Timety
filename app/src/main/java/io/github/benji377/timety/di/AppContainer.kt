package io.github.benji377.timety.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.benji377.timety.TimetyApplication
import io.github.benji377.timety.data.local.ALL_MIGRATIONS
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
import io.github.benji377.timety.data.repository.dataStore
import io.github.benji377.timety.services.BackupService
import io.github.benji377.timety.services.CompletionActions
import io.github.benji377.timety.services.FocusLinkRepositories
import io.github.benji377.timety.services.FocusSession
import io.github.benji377.timety.services.FocusTimer
import io.github.benji377.timety.services.FocusTimerManager
import io.github.benji377.timety.services.Reminders
import io.github.benji377.timety.services.SystemReminders
import io.github.benji377.timety.util.datetime.DeviceClock
import io.github.benji377.timety.widget.GlanceWidgetRefresher
import io.github.benji377.timety.widget.WidgetRefresher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import java.time.Clock

/**
 * Provides access to the app's repositories and services, constructed once and held by the
 * [Application][io.github.benji377.timety.TimetyApplication].
 */
interface AppContainer {
    val taskRepository: TaskRepository
    val recurringTaskRepository: RecurringTaskRepository
    val habitRepository: HabitRepository
    val quickHabitRepository: QuickHabitRepository
    val goalRepository: GoalRepository
    val focusRepository: FocusRepository
    val userRepository: UserRepository
    val moodCheckInRepository: MoodCheckInRepository
    val tagRepository: TagRepository
    val settingsRepository: SettingsRepository
    val backupService: BackupService
    val reminders: Reminders
    val widgets: WidgetRefresher
    val dispatchers: AppDispatchers

    /** The focus session in progress, which runs and is logged whether or not a screen is open. */
    val focusSession: FocusSession

    /** The time everything reads: [DeviceClock] in the app, a test clock in tests. */
    val clock: Clock

    /** Work that must outlive any screen: startup healing and broadcast handling. */
    val applicationScope: CoroutineScope

    /** Emits the names of the [tables] that changed, after each write to them. Reads no rows. */
    fun tableChanges(vararg tables: String): Flow<Set<String>>
}

/** The app's [AppContainer], for code outside the view models: receivers, widgets and services. */
val Context.appContainer: AppContainer
    get() = (applicationContext as TimetyApplication).container

/** Default [AppContainer] that lazily builds the Room database and its dependent repositories. */
class DefaultAppContainer(private val context: Context) : AppContainer {
    override val dispatchers = AppDispatchers()

    override val clock: Clock = DeviceClock

    override val applicationScope = CoroutineScope(SupervisorJob() + dispatchers.io)

    private val database: TimetyDatabase by lazy {
        Room.databaseBuilder(
            context,
            TimetyDatabase::class.java,
            "timety_database"
        ).addMigrations(*ALL_MIGRATIONS)
            .addCallback(NewInstallCallback(settingsRepository))
            .build()
    }

    override val taskRepository: TaskRepository by lazy {
        TaskRepository(database.taskDao(), dispatchers.io)
    }

    override val recurringTaskRepository: RecurringTaskRepository by lazy {
        RecurringTaskRepository(database.recurringTaskDao(), dispatchers.io)
    }

    override val habitRepository: HabitRepository by lazy {
        HabitRepository(database.habitDao(), dispatchers.io)
    }

    override val quickHabitRepository: QuickHabitRepository by lazy {
        QuickHabitRepository(database.quickHabitDao(), dispatchers.io)
    }

    override val goalRepository: GoalRepository by lazy {
        GoalRepository(database.goalDao(), dispatchers.io)
    }

    override val focusRepository: FocusRepository by lazy {
        FocusRepository(database.focusDao(), dispatchers.io)
    }

    override val userRepository: UserRepository by lazy {
        UserRepository(database.userDao(), dispatchers.io)
    }

    override val moodCheckInRepository: MoodCheckInRepository by lazy {
        MoodCheckInRepository(database.moodCheckInDao(), dispatchers.io)
    }

    override val tagRepository: TagRepository by lazy {
        TagRepository(database.tagDao(), dispatchers.io)
    }

    override val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(context.dataStore, applicationScope)
    }

    override val backupService: BackupService by lazy {
        BackupService(context, database, settingsRepository, reminders, dispatchers.io, clock)
    }

    override val reminders: Reminders by lazy {
        SystemReminders(
            context,
            settingsRepository,
            taskRepository,
            recurringTaskRepository,
            habitRepository,
            quickHabitRepository,
            clock,
        )
    }

    override val widgets: WidgetRefresher by lazy { GlanceWidgetRefresher(context) }

    override fun tableChanges(vararg tables: String): Flow<Set<String>> =
        database.invalidationTracker.createFlow(*tables, emitInitialState = false)

    override val focusSession: FocusSession by lazy { focusSession(FocusTimerManager) }
}

/** A [FocusSession] on [timer], logging into this container's repositories. */
fun AppContainer.focusSession(timer: FocusTimer) = FocusSession(
    timer,
    focusRepository,
    settingsRepository,
    FocusLinkRepositories(habitRepository, taskRepository, recurringTaskRepository, tagRepository),
    CompletionActions(reminders, clock),
    applicationScope,
)

/**
 * Sets up a new install. Room calls [onCreate] only when the database file is first created,
 * never on an upgrade or a backup restore, which both keep the file, so the starting preset of
 * Settings > Forms reaches new installs only.
 */
class NewInstallCallback(private val settingsRepository: SettingsRepository) : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        runBlocking { settingsRepository.applyNewInstallFormPreset() }
    }
}
