package io.github.benji377.timety.journey

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import io.github.benji377.timety.R
import io.github.benji377.timety.testutil.ScreenRobot
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

// What a user does, in the words a journey is told in. Each step starts from a screen where the
// control it needs is visible and leaves the app on the screen the action leads to.

/** In an open date picker, goes to [date]'s month, picks the day and confirms. */
fun ScreenRobot.pickDate(date: LocalDate) {
    val months = ChronoUnit.MONTHS.between(shownMonth(), YearMonth.from(date)).toInt()
    repeat(abs(months)) {
        tapDesc(if (months > 0) NEXT_MONTH else PREVIOUS_MONTH)
    }
    // Material labels each day with its full date, today with "Today, " in front.
    tap(date.format(DAY_LABEL), substring = true)
    tapLast(str(R.string.commonLabelConfirm))
}

// The month the picker shows, from its header's label such as "December 2026".
private fun ScreenRobot.shownMonth(): YearMonth {
    val labels = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription), useUnmergedTree = true)
        .fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.ContentDescription] }
    return labels.firstNotNullOfOrNull { runCatching { YearMonth.parse(it, MONTH_LABEL) }.getOrNull() }
        ?: error("No month header in the date picker: ${screenText()}")
}

/** Moves the slider on screen to [value]. */
fun ScreenRobot.setSlider(value: Float) {
    compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).onFirst()
        .performSemanticsAction(SemanticsActions.SetProgress) { check(it(value)) { "The slider refused $value" } }
    compose.waitForIdle()
}

/** Confirms the dialog on top with its [label] button. */
fun ScreenRobot.confirm(label: String = str(R.string.commonLabelSave)) = tapLast(label)

/** In an open time picker, sets [time] on the dial (minutes in steps of five) and confirms with [confirm]. */
fun ScreenRobot.pickTime(time: LocalTime, use24Hour: Boolean, confirm: String = str(R.string.commonLabelConfirm)) {
    tapDesc(SELECT_HOUR_FIELD)
    if (use24Hour) {
        tapDesc("${time.hour} hours")
    } else {
        tapDesc("${(time.hour + 11) % 12 + 1} o'clock")
        tapLast(if (time.hour < 12) "AM" else "PM")
    }
    tapDesc(SELECT_MINUTES_FIELD)
    tapDesc("${time.minute} minutes")
    tapLast(confirm)
}

/** From any tab: opens a new task, types its title and leaves the editor open. */
fun ScreenRobot.startNewTask(title: String) {
    tapDesc(str(R.string.commonLabelAdd))
    expect(str(R.string.taskDetailsTitleNew))
    typeInto(str(R.string.taskDetailsLabelTitle), title)
}

/** In an editor: saves with the check mark at the top. */
fun ScreenRobot.save() = tapDesc(str(R.string.commonLabelSave))

/** In view mode: switches to edit mode. */
fun ScreenRobot.edit() = tapDesc(str(R.string.commonLabelEdit))

/** In view mode: deletes the item after confirming with [confirm]. */
fun ScreenRobot.delete(confirm: String = str(R.string.commonLabelDelete)) {
    tapDesc(str(R.string.commonLabelDelete))
    tapLast(confirm)
}

// Material's own accessibility labels on its pickers, in the device's English.
private val DAY_LABEL = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", Locale.US)
private val MONTH_LABEL = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
private const val NEXT_MONTH = "Change to next month"
private const val PREVIOUS_MONTH = "Change to previous month"
private const val SELECT_HOUR_FIELD = "Select hour"
private const val SELECT_MINUTES_FIELD = "Select minutes"
