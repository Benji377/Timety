package io.github.benji377.timety.data.local

import androidx.room.TypeConverter
import io.github.benji377.timety.data.model.task.TaskPlace
import io.github.benji377.timety.util.habit.HabitUtils
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

/** Room type converters for [Instant], [TaskPlace], weekday sets, and lists of [Instant], [Int], and [String]. */
class Converters {
    @TypeConverter
    fun fromTimestamp(value: Long?): Instant? {
        return value?.let { Instant.ofEpochMilli(it) }
    }

    @TypeConverter
    fun dateToTimestamp(date: Instant?): Long? {
        return date?.toEpochMilli()
    }

    // A day without a time, such as a deadline, as its epoch day: it stays the same day in any time zone.
    @TypeConverter
    fun fromEpochDay(value: Long?): LocalDate? = value?.let(LocalDate::ofEpochDay)

    @TypeConverter
    fun toEpochDay(date: LocalDate?): Long? = date?.toEpochDay()

    @TypeConverter
    fun fromInstantList(instants: List<Instant>?): String {
        return instants?.joinToString(",") { it.toEpochMilli().toString() } ?: ""
    }

    @TypeConverter
    fun toInstantList(data: String?): List<Instant> {
        if (data.isNullOrBlank()) return emptyList()
        return data.split(",").mapNotNull {
            try {
                Instant.ofEpochMilli(it.toLong())
            } catch (_: Exception) {
                null
            }
        }
    }

    @TypeConverter
    fun fromIntList(values: List<Int>?): String {
        return values?.joinToString(",") ?: ""
    }

    @TypeConverter
    fun toIntList(data: String?): List<Int> {
        if (data.isNullOrBlank()) return emptyList()
        return data.split(",").mapNotNull { it.trim().toIntOrNull() }
    }

    // Weekday sets keep the text they had as plain strings, e.g. "[1,3,5]"; no days is null.
    @TypeConverter
    fun fromWeekdays(days: Set<Int>?): String? = days?.takeIf { it.isNotEmpty() }?.let(HabitUtils::serializeWeekdays)

    @TypeConverter
    fun toWeekdays(data: String?): Set<Int>? = HabitUtils.parseWeekdays(data).ifEmpty { null }

    @TypeConverter
    fun fromTaskPlace(place: TaskPlace?): String? {
        return place?.toJson()?.toString()
    }

    @TypeConverter
    fun toTaskPlace(data: String?): TaskPlace? {
        if (data.isNullOrBlank()) return null
        return try {
            TaskPlace.fromJson(JSONObject(data))
        } catch (_: Exception) {
            null
        }
    }
}
