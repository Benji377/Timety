package io.github.benji377.timety.ui.screens.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.benji377.timety.R
import io.github.benji377.timety.di.appContainer
import io.github.benji377.timety.services.backup.SkippedImport
import io.github.benji377.timety.services.backup.TaskImportSkipReason
import io.github.benji377.timety.ui.components.common.ConfirmationDialog
import io.github.benji377.timety.ui.components.common.LocalSnackbars
import io.github.benji377.timety.ui.components.common.NeoAlertDialog
import io.github.benji377.timety.ui.components.common.NeoButton
import io.github.benji377.timety.ui.components.common.NeoTextButton
import io.github.benji377.timety.ui.theme.AppIcons
import io.github.benji377.timety.ui.theme.ErrorColor
import io.github.benji377.timety.ui.theme.FocusColor
import io.github.benji377.timety.ui.theme.TaskColor
import io.github.benji377.timety.ui.viewmodel.RestoreOutcome
import io.github.benji377.timety.ui.viewmodel.SettingsViewModel
import io.github.benji377.timety.ui.viewmodel.TaskImportState
import io.github.benji377.timety.ui.viewmodel.activityScopedViewModel
import kotlinx.coroutines.launch

/**
 * Data & backup settings: export to a file or share sheet, restore from a backup file, and add
 * the tasks from a file to the current ones.
 */
@Composable
internal fun DataBackupSettings(
    settingsViewModel: SettingsViewModel = activityScopedViewModel(),
) {
    val context = LocalContext.current
    val backupExportSuccessStr = stringResource(R.string.backupExportSuccess)
    val backupExportFailureRaw = stringResource(R.string.backupExportFailure)
    val backupExportSubjectStr = stringResource(R.string.backupExportSubject)
    val backupShareFailureRaw = stringResource(R.string.backupShareFailure)
    val scope = rememberCoroutineScope()
    val snackbars = LocalSnackbars.current
    val backupService = remember {
        context.appContainer.backupService
    }
    val restoreOutcome by settingsViewModel.restoreOutcome.collectAsState()
    val taskImport by settingsViewModel.taskImport.collectAsState()
    val taskImportAddedRaw = stringResource(R.string.taskImportAdded)

    // Import flow: pick a file, confirm the overwrite, restore the backup, then prompt a restart.
    // Saveable so a rotation between picking the file and confirming doesn't drop the import.
    var pendingImportUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var showExportOptions by rememberSaveable { mutableStateOf(false) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = backupService.exportToUri(uri)
            val msg = if (result.isSuccess) {
                backupExportSuccessStr
            } else {
                backupExportFailureRaw.format(result.exceptionOrNull()?.message ?: "")
            }
            snackbars.show(msg)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) pendingImportUri = uri
    }

    val addTasksLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) settingsViewModel.previewTaskImport(uri)
    }

    Spacer(modifier = Modifier.height(8.dp))
    NavSettingsItem(
        title = stringResource(R.string.settingsLabelExportData),
        subtitle = stringResource(R.string.settingsLabelExportDataSubtitle),
        icon = AppIcons.UploadFile,
        iconTint = TaskColor,
        trailing = SettingsTrailing.NONE,
        onClick = { showExportOptions = true }
    )
    NavSettingsItem(
        title = stringResource(R.string.settingsLabelImportData),
        subtitle = stringResource(R.string.settingsLabelImportDataSubtitle),
        icon = AppIcons.Download,
        iconTint = FocusColor,
        trailing = SettingsTrailing.NONE,
        onClick = { importLauncher.launch(arrayOf("application/json")) }
    )
    NavSettingsItem(
        title = stringResource(R.string.settingsLabelAddTasksFromFile),
        subtitle = stringResource(R.string.settingsLabelAddTasksFromFileSubtitle),
        icon = AppIcons.Checklist,
        iconTint = TaskColor,
        trailing = SettingsTrailing.NONE,
        onClick = { addTasksLauncher.launch(arrayOf("application/json")) }
    )

    // Import confirmation dialog warning that restoring a backup overwrites existing data.
    ConfirmationDialog(
        visible = pendingImportUri != null,
        title = stringResource(R.string.backupImportConfirmTitle),
        content = stringResource(R.string.backupImportConfirmBody),
        onConfirm = {
            pendingImportUri?.let { settingsViewModel.restoreBackup(it) }
            pendingImportUri = null
        },
        onDismiss = { pendingImportUri = null }
    )

    // Export options dialog: save the backup to device storage or share it elsewhere.
    if (showExportOptions) {
        NeoAlertDialog(
            onDismissRequest = { showExportOptions = false },
            title = { Text(stringResource(R.string.backupExportTitle)) },
            text = {
                Column {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        content = { Text(stringResource(R.string.backupActionSaveDevice)) },
                        supportingContent = { Text(stringResource(R.string.backupActionSaveDeviceSubtitle)) },
                        leadingContent = { Icon(AppIcons.Download, null, tint = TaskColor) },
                        modifier = Modifier.clickable {
                            showExportOptions = false
                            exportLauncher.launch(backupService.suggestedFileName())
                        }
                    )
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        content = { Text(stringResource(R.string.backupActionShareCloud)) },
                        supportingContent = { Text(stringResource(R.string.backupActionShareCloudSubtitle)) },
                        leadingContent = { Icon(AppIcons.UploadFile, null, tint = FocusColor) },
                        modifier = Modifier.clickable {
                            showExportOptions = false
                            scope.launch {
                                backupService.exportToShareUri().fold(
                                    onSuccess = { uri ->
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/json"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            putExtra(Intent.EXTRA_SUBJECT, backupExportSubjectStr)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(
                                            Intent.createChooser(intent, backupExportSubjectStr)
                                        )
                                    },
                                    onFailure = { e ->
                                        snackbars.show(backupShareFailureRaw.format(e.message ?: ""))
                                    }
                                )
                            }
                        }
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                NeoTextButton(onClick = { showExportOptions = false }) {
                    Text(stringResource(R.string.commonLabelCancel))
                }
            }
        )
    }

    // Shows why a restore failed; nothing was changed. Dismissing consumes the outcome.
    (restoreOutcome as? RestoreOutcome.Failure)?.let { failure ->
        NeoAlertDialog(
            onDismissRequest = { settingsViewModel.consumeRestoreOutcome() },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.Error, contentDescription = null, tint = ErrorColor)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.backupImportFailedTitle))
                }
            },
            text = { Text(failure.message) },
            confirmButton = {
                NeoButton(onClick = { settingsViewModel.consumeRestoreOutcome() }) {
                    Text(stringResource(R.string.commonButtonGotIt))
                }
            }
        )
    }

    // Prompts the user to restart the app after a successful backup restore.
    if (restoreOutcome == RestoreOutcome.Success) {
        NeoAlertDialog(
            onDismissRequest = { settingsViewModel.consumeRestoreOutcome() },
            title = { Text(stringResource(R.string.backupRestoreSuccessTitle)) },
            text = { Text(stringResource(R.string.backupRestoreSuccessBody)) },
            confirmButton = {
                NeoButton(onClick = { settingsViewModel.consumeRestoreOutcome() }) {
                    Text(stringResource(R.string.commonButtonGotIt))
                }
            }
        )
    }

    TaskImportDialogs(
        state = taskImport,
        onConfirm = settingsViewModel::confirmTaskImport,
        onDismiss = settingsViewModel::consumeTaskImport,
    )
    (taskImport as? TaskImportState.Added)?.let { added ->
        LaunchedEffect(added) {
            settingsViewModel.consumeTaskImport()
            snackbars.show(taskImportAddedRaw.format(added.count))
        }
    }
}

/** The preview before tasks are added from a file, and why reading or adding them failed. */
@Composable
private fun TaskImportDialogs(
    state: TaskImportState?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (state) {
        is TaskImportState.Preview -> {
            val plan = state.plan
            NeoAlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.taskImportPreviewTitle)) },
                text = {
                    Column(modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                        if (plan.isEmpty) {
                            Text(stringResource(R.string.taskImportNothingToAdd))
                        } else {
                            Text(stringResource(R.string.taskImportPreviewTasks, plan.tasks.size))
                            Text(stringResource(R.string.taskImportPreviewRecurring, plan.recurringTasks.size))
                        }
                        if (plan.skipped.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                stringResource(R.string.taskImportPreviewSkipped, plan.skipped.size),
                                fontWeight = FontWeight.Bold,
                            )
                            plan.skipped.take(MAX_SKIPPED_SHOWN).forEach { SkippedImportLine(it) }
                            if (plan.skipped.size > MAX_SKIPPED_SHOWN) {
                                Text(stringResource(R.string.taskImportSkippedMore, plan.skipped.size - MAX_SKIPPED_SHOWN))
                            }
                        }
                    }
                },
                confirmButton = {
                    if (plan.isEmpty) {
                        NeoButton(onClick = onDismiss) { Text(stringResource(R.string.commonButtonGotIt)) }
                    } else {
                        NeoButton(onClick = onConfirm) { Text(stringResource(R.string.commonLabelAdd)) }
                    }
                },
                dismissButton = if (plan.isEmpty) null else {
                    { NeoTextButton(onClick = onDismiss) { Text(stringResource(R.string.commonLabelCancel)) } }
                },
            )
        }

        is TaskImportState.Failure -> NeoAlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.Error, contentDescription = null, tint = ErrorColor)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.taskImportFailedTitle))
                }
            },
            text = { Text(state.message) },
            confirmButton = {
                NeoButton(onClick = onDismiss) { Text(stringResource(R.string.commonButtonGotIt)) }
            },
        )

        is TaskImportState.Added, null -> Unit
    }
}

/** How many skipped items the preview lists; a file full of mistakes shows a count for the rest. */
private const val MAX_SKIPPED_SHOWN = 50

/** One skipped item in the preview: its title and why it is skipped. */
@Composable
private fun SkippedImportLine(skipped: SkippedImport) {
    val field = skipped.field.orEmpty()
    val reason = when (skipped.reason) {
        TaskImportSkipReason.ALREADY_EXISTS -> stringResource(R.string.taskImportReasonExists)
        TaskImportSkipReason.LOOKS_LIKE_EXISTING -> stringResource(R.string.taskImportReasonLooksLikeExisting)
        TaskImportSkipReason.NO_TITLE -> stringResource(R.string.taskImportReasonNoTitle)
        TaskImportSkipReason.BAD_DATE -> stringResource(R.string.taskImportReasonBadDate, field)
        TaskImportSkipReason.BAD_VALUE -> if (skipped.field == null) {
            stringResource(R.string.taskImportReasonBadItem)
        } else {
            stringResource(R.string.taskImportReasonBadValue, field)
        }
    }
    val title = skipped.title.trim().ifEmpty { stringResource(R.string.taskImportUntitled) }
    Text(
        "$title: $reason",
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = 4.dp),
    )
}
