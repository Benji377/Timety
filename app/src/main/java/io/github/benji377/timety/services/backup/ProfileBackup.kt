package io.github.benji377.timety.services.backup

import io.github.benji377.timety.data.model.user.DayRating
import io.github.benji377.timety.data.model.user.MoodCheckInEntity
import io.github.benji377.timety.data.model.user.UserProfileEntity
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

// Backup JSON for the user profile and mood check-ins.

private const val DEFAULT_NAME = "Bobert"

internal fun UserProfileEntity.toBackupJson(): JSONObject = JSONObject().apply {
    put("name", name)
}

/** A fresh default profile when the backup has none. */
internal fun profileFromBackup(json: JSONObject?): UserProfileEntity =
    UserProfileEntity(name = json?.stringOrNull("name") ?: DEFAULT_NAME)

internal fun MoodCheckInEntity.toBackupJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("dayKey", dayKey)
    put("rating", rating)
    put("createdAt", createdAt.toString())
}

/**
 * The payload's check-ins. Older backups have one rating per day instead, under `dayRatings`,
 * and each becomes one check-in (the last one, should a day appear twice).
 */
internal fun moodCheckInsFromBackup(json: JSONObject): List<MoodCheckInEntity> =
    if (json.has("moodCheckIns")) {
        json.objects("moodCheckIns").mapNotNull(::moodCheckInFromBackup)
    } else {
        json.objects("dayRatings").mapNotNull(::moodCheckInFromBackup).associateBy { it.dayKey }.values.toList()
    }

/** Null for a check-in without a day or outside the known scale. Old ratings have no id. */
private fun moodCheckInFromBackup(json: JSONObject): MoodCheckInEntity? {
    val dayKey = json.stringOrNull("dayKey") ?: return null
    val rating = DayRating.fromValue(json.optInt("rating")) ?: return null
    return MoodCheckInEntity(
        id = json.stringOrNull("id") ?: UUID.randomUUID().toString(),
        dayKey = dayKey,
        rating = rating.value,
        createdAt = json.instantOrNull("createdAt") ?: Instant.now(),
    )
}
