package io.github.benji377.timety.services.backup

import io.github.benji377.timety.data.model.focus.DistractionEntity
import io.github.benji377.timety.data.model.focus.DistractionType
import io.github.benji377.timety.data.model.focus.FocusModeEntity
import io.github.benji377.timety.data.model.focus.FocusModeType
import io.github.benji377.timety.data.model.focus.FocusSessionEntity
import io.github.benji377.timety.data.model.focus.FocusTargetType
import io.github.benji377.timety.data.model.focus.PhaseType
import io.github.benji377.timety.data.model.focus.SessionPhaseEntity
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

// Backup JSON for focus modes with their phases, tags, and sessions with their distractions.

internal fun modeToBackupJson(mode: FocusModeEntity, phases: List<SessionPhaseEntity>): JSONObject =
    JSONObject().apply {
        put("id", mode.id)
        put("name", mode.name)
        put("type", mode.type.name)
        put("isSystem", mode.isSystem)
        put("phases", JSONArray(phases.sortedBy { it.orderIndex }.map { phase ->
            JSONObject().apply {
                put("type", phase.type.name)
                put("durationMinutes", phase.durationMinutes)
            }
        }))
    }

/** The mode and its phases, ordered as listed. */
internal fun modeFromBackup(json: JSONObject): Pair<FocusModeEntity, List<SessionPhaseEntity>> {
    val id = json.stringOrNull("id") ?: newId()
    val mode = FocusModeEntity(
        id = id,
        name = json.stringOrNull("name") ?: "",
        type = json.enumOr("type", FocusModeType.STOPWATCH),
        isSystem = json.optBoolean("isSystem", false),
    )
    val phases = json.objects("phases").mapIndexed { index, phase ->
        SessionPhaseEntity(
            modeId = id,
            type = phase.enumOr("type", PhaseType.FOCUS),
            durationMinutes = phase.optInt("durationMinutes", 0),
            orderIndex = index,
        )
    }
    return mode to phases
}

internal fun sessionToBackupJson(session: FocusSessionEntity, distractions: List<DistractionEntity>): JSONObject =
    JSONObject().apply {
        put("id", session.id)
        put("modeId", session.modeId)
        put("startTime", session.startTime.toString())
        put("endTime", orNull(session.endTime?.toString()))
        put("totalSecondsFocused", session.totalSecondsFocused)
        put("isCompleted", session.isCompleted)
        // TAG, as older versions read it, for a session without an item.
        put("targetType", (session.targetType ?: FocusTargetType.TAG).name)
        put("targetId", orNull(session.targetId))
        put("targetLabel", orNull(session.targetLabel))
        put("note", session.note)
        put("distractions", JSONArray(distractions.sortedBy { it.time }.map { distraction ->
            JSONObject().apply {
                put("time", distraction.time.toString())
                put("type", distraction.type.name)
                put("note", distraction.note)
            }
        }))
    }

internal fun sessionFromBackup(json: JSONObject, now: Instant): Pair<FocusSessionEntity, List<DistractionEntity>> {
    val id = json.stringOrNull("id") ?: newId()
    // TAG is a session without an item; older backups also stored the focus tag as its target.
    val targetType = json.enumOr("targetType", FocusTargetType.TAG).takeUnless { it == FocusTargetType.TAG }
    val hasItem = targetType != null
    val session = FocusSessionEntity(
        id = id,
        modeId = json.stringOrNull("modeId") ?: "",
        startTime = json.instantOrNull("startTime") ?: now,
        endTime = json.instantOrNull("endTime"),
        totalSecondsFocused = json.optInt("totalSecondsFocused", 0),
        isCompleted = json.optBoolean("isCompleted", false),
        targetType = targetType,
        targetId = json.stringOrNull("targetId")?.takeIf { hasItem },
        targetLabel = json.stringOrNull("targetLabel")?.takeIf { hasItem },
        note = json.stringOrNull("note") ?: "",
    )
    val distractions = json.objects("distractions").map { distraction ->
        DistractionEntity(
            sessionId = id,
            time = distraction.instantOrNull("time") ?: now,
            type = distraction.enumOr("type", DistractionType.DISTRACTED),
            note = distraction.stringOrNull("note") ?: "",
        )
    }
    return session to distractions
}
