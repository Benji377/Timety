package io.github.benji377.timety.services.backup

import io.github.benji377.timety.data.model.habit.HabitCompletionEntity
import io.github.benji377.timety.data.model.habit.HabitEntity
import io.github.benji377.timety.data.model.habit.HabitFrequency
import io.github.benji377.timety.data.model.habit.HabitPauseEntity
import io.github.benji377.timety.data.model.habit.HabitSchedule
import io.github.benji377.timety.data.model.habit.HabitStackEntity
import io.github.benji377.timety.data.model.habit.HabitWithCompletions
import io.github.benji377.timety.data.model.habit.QuickHabitEntity
import io.github.benji377.timety.data.model.habit.schedule
import io.github.benji377.timety.data.model.habit.withSchedule
import io.github.benji377.timety.data.model.pause.DayPause
import io.github.benji377.timety.util.habit.HabitUtils
import io.github.benji377.timety.util.pause.Pauses
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

// Backup JSON for habits and quick habits.

internal fun HabitWithCompletions.toBackupJson(): JSONObject = JSONObject().apply {
    put("id", habit.id)
    put("name", habit.name)
    put("frequency", habit.frequency.name)
    put("targetDaysPerWeek", orNull(habit.targetCount))
    put("targetWeekdays", orNull(habit.targetWeekdays?.let(HabitUtils::serializeWeekdays)))
    put("timesPerDay", habit.timesPerDay)
    put("reminderTimes", orNull(habit.reminderTimes))
    put("createdAt", habit.createdAt.toString())
    put("colorValue", habit.colorValue)
    put("notes", orNull(habit.notes))
    put("iconCodePoint", orNull(habit.iconCodePoint))
    put("stackName", orNull(habit.stackName))
    put("stackOrder", orNull(habit.stackOrder))
    put("sortOrder", habit.sortOrder)
    put("pinnedAt", orNull(habit.pinnedAt?.toString()))
    put("archivedAt", orNull(habit.archivedAt?.toString()))
    put("completions", JSONArray(completions.map { it.completionDate.toString() }))
    // Keyed by completion time, so `completions` stays a plain list older versions can read.
    put("completionNotes", JSONObject().apply {
        completions.filter { it.note.isNotBlank() }.forEach { put(it.completionDate.toString(), it.note) }
    })
}

internal fun habitFromBackup(json: JSONObject, now: Instant): HabitWithCompletions {
    val id = json.stringOrNull("id") ?: newId()
    val frequency = json.enumOr("frequency", HabitFrequency.DAILY)
    val archivedAt = json.instantOrNull("archivedAt")
    // An archived habit is in no stack and never pinned.
    val stackName = json.stringOrNull("stackName")?.trim()?.ifEmpty { null }?.takeIf { archivedAt == null }
    val habit = HabitEntity(
        id = id,
        name = json.stringOrNull("name") ?: "",
        frequency = frequency,
        targetCount = json.intOrNull("targetDaysPerWeek"),
        targetWeekdays = HabitUtils.parseWeekdays(json.stringOrNull("targetWeekdays")).ifEmpty { null },
        timesPerDay = if (frequency.allowsTimesPerDay) {
            json.optInt("timesPerDay", 1).coerceIn(1, HabitUtils.MAX_TIMES_PER_DAY)
        } else 1,
        // Older backups carry a single `targetTimeMinutes` instead.
        reminderTimes = json.stringOrNull("reminderTimes")
            ?: json.intOrNull("targetTimeMinutes")?.let { HabitUtils.serializeReminderTimes(listOf(it)) },
        createdAt = json.instantOrNull("createdAt") ?: now,
        colorValue = json.optInt("colorValue", 0),
        notes = json.stringOrNull("notes"),
        iconCodePoint = json.intOrNull("iconCodePoint"),
        // Trimmed, so it matches the stack's settings row.
        stackName = stackName,
        stackOrder = json.intOrNull("stackOrder")?.takeIf { stackName != null },
        sortOrder = json.optInt("sortOrder", 0),
        // A habit in a stack is never pinned; older backups restore unpinned.
        pinnedAt = json.instantOrNull("pinnedAt")
            ?.takeIf { json.stringOrNull("stackName").isNullOrBlank() && archivedAt == null },
        archivedAt = archivedAt,
    ).let { it.withSchedule(it.schedule.clamped()) }
    val notes = json.optJSONObject("completionNotes")
    val completions = json.instantList("completions").map {
        HabitCompletionEntity(habitId = id, completionDate = it, note = notes?.optString(it.toString()).orEmpty())
    }
    return HabitWithCompletions(habit, completions)
}

/** [this] with a target the editor could have set: one day up to a whole week or a February. */
private fun HabitSchedule.clamped(): HabitSchedule = when (this) {
    HabitSchedule.Daily, is HabitSchedule.OnWeekdays -> this
    is HabitSchedule.PerWeek -> HabitSchedule.PerWeek(target.coerceIn(1, HabitUtils.MAX_TARGET_PER_WEEK))
    is HabitSchedule.PerMonth -> HabitSchedule.PerMonth(target.coerceIn(1, HabitUtils.MAX_TARGET_PER_MONTH))
}

internal fun HabitStackEntity.toBackupJson(): JSONObject = JSONObject().apply {
    put("name", name)
    put("inOrder", inOrder)
}

/** Null for an entry without a name; restore rebuilds rows for stacks missing from the backup. */
internal fun habitStackFromBackup(json: JSONObject): HabitStackEntity? {
    val name = json.stringOrNull("name")?.trim()?.ifEmpty { null } ?: return null
    return HabitStackEntity(name = name, inOrder = json.optBoolean("inOrder", true))
}

internal fun HabitPauseEntity.toBackupJson(): JSONObject = toBackupJson(HABIT_ID)

/** The habit pauses in [entries] that can be restored; see [pausesFromBackup]. */
internal fun habitPausesFromBackup(entries: List<JSONObject>, habitIds: Set<String>): List<HabitPauseEntity> =
    pausesFromBackup(entries, HABIT_ID, habitIds) { id, habitId, firstDay, lastDay ->
        HabitPauseEntity(id, habitId, firstDay, lastDay)
    }

private const val HABIT_ID = "habitId"

/** [this] pause as backup JSON, its scope under [scopeKey]: null for a pause of everything. */
internal fun DayPause<*>.toBackupJson(scopeKey: String): JSONObject = JSONObject().apply {
    put("id", id)
    put(scopeKey, orNull(scopeId))
    put("firstDay", firstDay.toString())
    put("lastDay", orNull(lastDay?.toString()))
}

/**
 * The pauses in [entries] that can be restored: with a first day, not ending before it, and of
 * everything or one item in [scopeIds], read from [scopeKey]. Overlapping pauses of one scope are
 * joined, as the app would.
 */
internal fun <P : DayPause<P>> pausesFromBackup(
    entries: List<JSONObject>,
    scopeKey: String,
    scopeIds: Set<String>,
    create: (id: String, scopeId: String?, firstDay: LocalDate, lastDay: LocalDate?) -> P,
): List<P> {
    val pauses = mutableListOf<P>()
    entries.forEach { json ->
        val firstDay = json.localDateOrNull("firstDay") ?: return@forEach
        val lastDay = json.localDateOrNull("lastDay")
        val scopeId = json.stringOrNull(scopeKey)
        if (lastDay?.isBefore(firstDay) == true || (scopeId != null && scopeId !in scopeIds)) return@forEach
        val pause = create(json.stringOrNull("id") ?: newId(), scopeId, firstDay, lastDay)
        val (replaced, merged) = Pauses.merge(pause, pauses)
        pauses.removeAll { it.id in replaced }
        pauses += merged
    }
    return pauses
}

internal fun QuickHabitEntity.toBackupJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("name", name)
    put("intervalMinutes", intervalMinutes)
    put("startMinuteOfDay", orNull(startMinuteOfDay))
    put("endMinuteOfDay", orNull(endMinuteOfDay))
    put("targetWeekdays", orNull(targetWeekdays?.takeIf { it.isNotEmpty() }?.let(HabitUtils::serializeWeekdays)))
    put("isEnabled", isEnabled)
    put("createdAt", createdAt.toString())
}

internal fun quickHabitFromBackup(json: JSONObject, now: Instant) = QuickHabitEntity(
    id = json.stringOrNull("id") ?: newId(),
    name = json.stringOrNull("name") ?: "",
    intervalMinutes = json.optInt("intervalMinutes", 60).coerceAtLeast(1),
    startMinuteOfDay = json.intOrNull("startMinuteOfDay"),
    endMinuteOfDay = json.intOrNull("endMinuteOfDay"),
    targetWeekdays = HabitUtils.parseWeekdays(json.stringOrNull("targetWeekdays")).ifEmpty { null },
    isEnabled = json.optBoolean("isEnabled", true),
    createdAt = json.instantOrNull("createdAt") ?: now,
)
