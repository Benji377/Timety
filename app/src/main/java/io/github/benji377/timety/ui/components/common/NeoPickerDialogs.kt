package io.github.benji377.timety.ui.components.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import io.github.benji377.timety.R
import io.github.benji377.timety.ui.utils.LocalDateFormatSettings
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/** The Material date picker works in UTC days: [instant]'s local date as UTC-midnight millis. */
fun datePickerMillis(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): Long =
    datePickerMillis(instant.atZone(zone).toLocalDate())

/** [date] as the UTC-midnight millis Material's date picker works in. */
fun datePickerMillis(date: LocalDate): Long = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

/**
 * Alert dialog wrapping a Material [TimePicker], confirming with the picked hour and minute.
 * The 24-hour setting follows the app's date-format preference.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeoTimePickerDialog(
    initialHour: Int,
    initialMinute: Int,
    onConfirm: (hour: Int, minute: Int) -> Unit,
    onDismiss: () -> Unit,
    title: (@Composable () -> Unit)? = null,
    confirmLabel: String? = null,
) {
    val state = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = LocalDateFormatSettings.current.use24HourFormat,
    )
    NeoAlertDialog(
        onDismissRequest = onDismiss,
        title = title,
        text = {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TimePicker(state = state)
            }
        },
        confirmButton = {
            NeoButton(onClick = { onConfirm(state.hour, state.minute) }) {
                Text(confirmLabel ?: stringResource(R.string.commonLabelConfirm))
            }
        },
        dismissButton = {
            NeoTextButton(onClick = onDismiss) { Text(stringResource(R.string.commonLabelCancel)) }
        },
    )
}

/**
 * Alert dialog wrapping a Material [TimeInput] used as an hours-and-minutes duration field,
 * confirming with the total minutes coerced into [minMinutes]..[maxMinutes]. Always 24-hour so
 * no AM/PM toggle appears - a duration is not a time of day.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeoDurationPickerDialog(
    initialMinutes: Int,
    minMinutes: Int,
    maxMinutes: Int,
    onConfirm: (minutes: Int) -> Unit,
    onDismiss: () -> Unit,
    title: (@Composable () -> Unit)? = null,
    confirmLabel: String? = null,
) {
    val initial = initialMinutes.coerceIn(minMinutes, maxMinutes)
    val state = rememberTimePickerState(
        initialHour = initial / 60,
        initialMinute = initial % 60,
        is24Hour = true,
    )
    NeoAlertDialog(
        onDismissRequest = onDismiss,
        title = title,
        text = {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TimeInput(state = state)
            }
        },
        confirmButton = {
            NeoButton(onClick = {
                onConfirm((state.hour * 60 + state.minute).coerceIn(minMinutes, maxMinutes))
            }) { Text(confirmLabel ?: stringResource(R.string.commonLabelConfirm)) }
        },
        dismissButton = {
            NeoTextButton(onClick = onDismiss) { Text(stringResource(R.string.commonLabelCancel)) }
        },
    )
}

/**
 * Material date picker dialog confirming with the picked local date. Opens on [initialDate]'s
 * local day.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeoDatePickerDialog(
    initialDate: Instant,
    onConfirm: (date: LocalDate) -> Unit,
    onDismiss: () -> Unit,
    selectableDates: SelectableDates? = null,
) {
    NeoDatePickerDialog(initialDate.atZone(ZoneId.systemDefault()).toLocalDate(), onConfirm, onDismiss, selectableDates)
}

/** Material date picker dialog confirming with the picked date, opening on [initialDate]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeoDatePickerDialog(
    initialDate: LocalDate,
    onConfirm: (date: LocalDate) -> Unit,
    onDismiss: () -> Unit,
    selectableDates: SelectableDates? = null,
) {
    val initialDateMillis = datePickerMillis(initialDate)
    // The app's weeks start on Monday everywhere; the picker would otherwise follow the locale.
    val platformLocale = LocalLocale.current.platformLocale
    val pickerLocale = remember(platformLocale) {
        Locale.Builder().setLocale(platformLocale).setUnicodeLocaleKeyword("fw", "mon").build()
    }
    val state = remember(pickerLocale) {
        DatePickerState(
            locale = pickerLocale,
            initialSelectedDateMillis = initialDateMillis,
            selectableDates = selectableDates ?: DatePickerDefaults.AllDates,
        )
    }
    // The same surface as every other dialog, rather than Material's tinted container.
    val colors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        colors = colors,
        confirmButton = {
            val millis = state.selectedDateMillis
            NeoButton(
                enabled = millis != null,
                onClick = {
                    if (millis != null) {
                        onConfirm(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                },
            ) { Text(stringResource(R.string.commonLabelConfirm)) }
        },
        dismissButton = {
            NeoTextButton(onClick = onDismiss) { Text(stringResource(R.string.commonLabelCancel)) }
        },
    ) {
        DatePicker(state = state, colors = colors)
    }
}

/**
 * Two-step date-then-time picker: a [NeoDatePickerDialog] followed by a [NeoTimePickerDialog],
 * confirming with the picked date, hour, and minute. Opens on [initialDate]'s local day; callers
 * combine the parts into an Instant in their own zone. Cancelling either step calls [onDismiss].
 */
@Composable
fun NeoDateTimePickerDialog(
    initialDate: Instant,
    initialHour: Int,
    initialMinute: Int,
    onConfirm: (date: LocalDate, hour: Int, minute: Int) -> Unit,
    onDismiss: () -> Unit,
    timeTitle: String? = null,
    selectableDates: SelectableDates? = null,
) {
    var pickedDate by remember { mutableStateOf<LocalDate?>(null) }
    val date = pickedDate
    if (date == null) {
        NeoDatePickerDialog(
            initialDate = initialDate,
            onConfirm = { pickedDate = it },
            onDismiss = onDismiss,
            selectableDates = selectableDates,
        )
    } else {
        NeoTimePickerDialog(
            initialHour = initialHour,
            initialMinute = initialMinute,
            onConfirm = { hour, minute -> onConfirm(date, hour, minute) },
            onDismiss = onDismiss,
            title = timeTitle?.let { { Text(it) } },
        )
    }
}
