package io.github.benji377.timety.services.backup

import io.github.benji377.timety.data.model.goal.GoalEntity
import io.github.benji377.timety.data.model.goal.GoalEntryEntity
import io.github.benji377.timety.data.model.goal.GoalWithEntries
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

// Backup JSON for goals and their logged entries.

internal fun GoalWithEntries.toBackupJson(): JSONObject = JSONObject().apply {
    put("id", goal.id)
    put("name", goal.name)
    put("description", goal.description)
    put("colorValue", goal.colorValue)
    put("iconCodePoint", orNull(goal.iconCodePoint))
    put("targetValue", goal.targetValue)
    put("unitLabel", goal.unitLabel)
    put("deadline", goal.targetDate.toString())
    // Also as the end of the deadline day, the way older versions store it, so they can restore this.
    put("targetDate", goal.targetDate.atTime(LocalTime.of(23, 59)).atZone(ZoneId.systemDefault()).toInstant().toString())
    put("createdAt", goal.createdAt.toString())
    put("completedAt", orNull(goal.completedAt?.toString()))
    put("entries", JSONArray(entries.map { entry ->
        JSONObject().apply {
            put("value", entry.value)
            put("timestamp", entry.timestamp.toString())
        }
    }))
}

internal fun goalFromBackup(json: JSONObject, now: Instant): GoalWithEntries {
    val id = json.stringOrNull("id") ?: newId()
    val goal = GoalEntity(
        id = id,
        name = json.stringOrNull("name") ?: "",
        description = json.stringOrNull("description") ?: "",
        colorValue = json.optInt("colorValue", 0),
        iconCodePoint = json.intOrNull("iconCodePoint"),
        targetValue = json.optInt("targetValue", 1).coerceAtLeast(1),
        unitLabel = json.stringOrNull("unitLabel") ?: "",
        targetDate = json.localDateOrNull("deadline")
            ?: json.instantOrNull("targetDate")?.atZone(ZoneId.systemDefault())?.toLocalDate()
            ?: now.atZone(ZoneId.systemDefault()).toLocalDate(),
        createdAt = json.instantOrNull("createdAt") ?: now,
        completedAt = json.instantOrNull("completedAt"),
    )
    val entries = json.objects("entries").mapNotNull { entry ->
        val timestamp = entry.instantOrNull("timestamp") ?: return@mapNotNull null
        GoalEntryEntity(goalId = id, value = entry.optInt("value", 1).coerceAtLeast(1), timestamp = timestamp)
    }
    return GoalWithEntries(goal, entries)
}
