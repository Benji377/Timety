package io.github.benji377.timety

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benji377.timety.util.datetime.AppDateFormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/**
 * The English strings: every string and plural formats with arguments of the types its
 * placeholders ask for, and the date and time patterns work. Translations are checked by hand.
 */
@RunWith(AndroidJUnit4::class)
class StringResourcesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val res get() = context.resources

    private fun ids(type: Class<*>): Map<String, Int> = type.fields.associate { it.name to it.getInt(null) }

    /** Placeholders by argument position, numbered in order when the string doesn't number them. */
    private fun placeholders(text: CharSequence): Map<Int, Char> {
        var next = 1
        return PLACEHOLDER.findAll(text).filter { it.groupValues[2] != "%" }.associate { match ->
            val position = match.groupValues[1].toIntOrNull() ?: next++
            position to match.groupValues[2].lowercase().single()
        }
    }

    /** One argument per placeholder, of the type it formats. */
    private fun argsFor(placeholders: Map<Int, Char>): Array<Any> =
        (1..(placeholders.keys.maxOrNull() ?: 0)).map { position ->
            when (placeholders[position]) {
                'd', 'x', 'o' -> 7
                'f', 'e', 'g' -> 1.5
                else -> "Ab"
            }
        }.toTypedArray()

    @Test
    fun everyStringAndPlural_formatsWithItsArguments() {
        val problems = mutableListOf<String>()
        ids(R.string::class.java).forEach { (name, id) ->
            runCatching { res.getString(id, *argsFor(placeholders(res.getString(id)))) }
                .onFailure { problems += "$name: $it" }
        }
        ids(R.plurals::class.java).forEach { (name, id) ->
            val args = argsFor(QUANTITIES.flatMap { placeholders(res.getQuantityText(id, it)).entries }.associate { it.key to it.value })
            QUANTITIES.forEach { n ->
                runCatching { res.getQuantityString(id, n, *args) }.onFailure { problems += "$name[$n]: $it" }
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun durations_useTheUnitStrings() {
        val compact = listOf(0, 45, 60, 150).map { AppDateFormatUtils.formatMinutesCompact(res, it) }
        assertEquals(listOf("0m", "45m", "1h", "2h 30m"), compact)
        // At most four characters, for the calendar's week cells.
        val tiny = listOf(0, 59, 60, 320, 597, 12 * 60 + 20, 100 * 60).map { AppDateFormatUtils.formatMinutesTiny(res, it, Locale.US) }
        // 9h 57m rounds to ten tenths-of-hours, so it switches to whole hours instead of "10.0h".
        assertEquals(listOf("0m", "59m", "1h", "5.3h", "10h", "12h", "100h"), tiny)
        assertEquals("5,3h", AppDateFormatUtils.formatMinutesTiny(res, 320, Locale.GERMANY))
    }

    @Test
    fun shortDates_followEachLanguagesOrder() {
        val date = LocalDate.of(2026, 7, 5)
        assertEquals("Jul 5", AppDateFormatUtils.formatShortDate(date, Locale.US))
        assertEquals("July 2026", AppDateFormatUtils.formatMonthYear(date, Locale.US))
        assertEquals("5. Juli", AppDateFormatUtils.formatShortDate(date, Locale.GERMANY))
        assertEquals("2026年7月", AppDateFormatUtils.formatMonthYear(date, Locale.SIMPLIFIED_CHINESE))
    }

    @Test
    fun theDateAndTimePatterns_work() {
        val date = LocalDate.of(2026, 12, 31)
        val time = LocalTime.of(18, 5)
        val locale = Locale.ENGLISH
        val shown = DATE_FORMATS.map { AppDateFormatUtils.formatDate(date, it, locale) } +
            listOf(true, false).map { AppDateFormatUtils.formatTime(time, it, locale) } +
            AppDateFormatUtils.formatMonthYear(date, locale) +
            AppDateFormatUtils.formatShortDate(date, locale) +
            AppDateFormatUtils.formatWeekdayDay(date, locale) +
            AppDateFormatUtils.formatMinutesTiny(res, 75, locale)
        assertTrue(shown.toString(), shown.none { it.isBlank() })
        assertTrue("every date format shows the day: $shown", shown.take(DATE_FORMATS.size).all { "31" in it })
    }

    private companion object {
        // Index, flags, width and precision, then the conversion; "%%" is a literal percent sign.
        val PLACEHOLDER = Regex("""%(?:(\d+)\$)?[-#+ 0,(<]*\d*(?:\.\d+)?([a-zA-Z%])""")

        // Every plural category English has, and the counts that once tripped plurals up.
        val QUANTITIES = listOf(0, 1, 2, 3, 5, 11, 21, 101)

        // The date formats the General settings page offers.
        val DATE_FORMATS = listOf("System", "dd/MM/yyyy", "MM/dd/yyyy", "yyyy-MM-dd", "dd.MM.yyyy")
    }
}
