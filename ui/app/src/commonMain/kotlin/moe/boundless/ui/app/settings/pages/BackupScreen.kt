package moe.boundless.ui.app.settings.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.RestoreSummary
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.backup.SectionResult
import moe.boundless.core.model.reader.PageTransfer
import moe.boundless.feature.backup.screen.BackupEvent
import moe.boundless.feature.backup.screen.BackupFlow
import moe.boundless.feature.backup.screen.BackupRequest
import moe.boundless.feature.backup.screen.BackupUiState
import moe.boundless.feature.backup.screen.RestoreAvailability
import moe.boundless.feature.backup.screen.RestoreRow
import moe.boundless.feature.backup.screen.RunPhase
import moe.boundless.feature.backup.screen.RunRow
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.backup_auto
import moe.boundless.ui.app.resources.backup_auto_off
import moe.boundless.ui.app.resources.backup_auto_on
import moe.boundless.ui.app.resources.backup_back_up_now
import moe.boundless.ui.app.resources.backup_back_up_now_summary
import moe.boundless.ui.app.resources.backup_cancel
import moe.boundless.ui.app.resources.backup_continue
import moe.boundless.ui.app.resources.backup_count_history
import moe.boundless.ui.app.resources.backup_count_links
import moe.boundless.ui.app.resources.backup_count_repos
import moe.boundless.ui.app.resources.backup_count_settings
import moe.boundless.ui.app.resources.backup_count_shelves
import moe.boundless.ui.app.resources.backup_count_sources
import moe.boundless.ui.app.resources.backup_count_titles
import moe.boundless.ui.app.resources.backup_delete
import moe.boundless.ui.app.resources.backup_delete_body
import moe.boundless.ui.app.resources.backup_delete_title
import moe.boundless.ui.app.resources.backup_done
import moe.boundless.ui.app.resources.backup_everything
import moe.boundless.ui.app.resources.backup_export
import moe.boundless.ui.app.resources.backup_export_summary
import moe.boundless.ui.app.resources.backup_export_title
import moe.boundless.ui.app.resources.backup_exporting
import moe.boundless.ui.app.resources.backup_history_empty
import moe.boundless.ui.app.resources.backup_history_hint
import moe.boundless.ui.app.resources.backup_import
import moe.boundless.ui.app.resources.backup_import_action
import moe.boundless.ui.app.resources.backup_import_summary
import moe.boundless.ui.app.resources.backup_import_title
import moe.boundless.ui.app.resources.backup_interval
import moe.boundless.ui.app.resources.backup_interval_days
import moe.boundless.ui.app.resources.backup_interval_hours
import moe.boundless.ui.app.resources.backup_interval_many
import moe.boundless.ui.app.resources.backup_interval_one
import moe.boundless.ui.app.resources.backup_keep
import moe.boundless.ui.app.resources.backup_keep_all
import moe.boundless.ui.app.resources.backup_keep_caption
import moe.boundless.ui.app.resources.backup_keep_caption_all
import moe.boundless.ui.app.resources.backup_last
import moe.boundless.ui.app.resources.backup_last_never
import moe.boundless.ui.app.resources.backup_not_available
import moe.boundless.ui.app.resources.backup_not_in_file
import moe.boundless.ui.app.resources.backup_notes
import moe.boundless.ui.app.resources.backup_nothing_to_add
import moe.boundless.ui.app.resources.backup_opening
import moe.boundless.ui.app.resources.backup_origin_boundless
import moe.boundless.ui.app.resources.backup_origin_boundless2
import moe.boundless.ui.app.resources.backup_origin_mihon
import moe.boundless.ui.app.resources.backup_origin_paperback
import moe.boundless.ui.app.resources.backup_password_body
import moe.boundless.ui.app.resources.backup_password_hint
import moe.boundless.ui.app.resources.backup_password_label
import moe.boundless.ui.app.resources.backup_password_title
import moe.boundless.ui.app.resources.backup_phase_cancelled
import moe.boundless.ui.app.resources.backup_phase_skipped
import moe.boundless.ui.app.resources.backup_phase_waiting
import moe.boundless.ui.app.resources.backup_preview_adds
import moe.boundless.ui.app.resources.backup_preview_replaces
import moe.boundless.ui.app.resources.backup_preview_unreadable
import moe.boundless.ui.app.resources.backup_preview_updates
import moe.boundless.ui.app.resources.backup_reading
import moe.boundless.ui.app.resources.backup_restore_action
import moe.boundless.ui.app.resources.backup_restore_anyway
import moe.boundless.ui.app.resources.backup_restore_everything
import moe.boundless.ui.app.resources.backup_restore_fetch
import moe.boundless.ui.app.resources.backup_restore_merge
import moe.boundless.ui.app.resources.backup_restore_snapshot
import moe.boundless.ui.app.resources.backup_restore_title
import moe.boundless.ui.app.resources.backup_result_added
import moe.boundless.ui.app.resources.backup_result_cancelled
import moe.boundless.ui.app.resources.backup_result_changed
import moe.boundless.ui.app.resources.backup_result_failed
import moe.boundless.ui.app.resources.backup_result_notes
import moe.boundless.ui.app.resources.backup_result_skipped
import moe.boundless.ui.app.resources.backup_result_title
import moe.boundless.ui.app.resources.backup_running_title
import moe.boundless.ui.app.resources.backup_safety
import moe.boundless.ui.app.resources.backup_safety_off
import moe.boundless.ui.app.resources.backup_safety_on
import moe.boundless.ui.app.resources.backup_section_auto
import moe.boundless.ui.app.resources.backup_section_backup
import moe.boundless.ui.app.resources.backup_section_history
import moe.boundless.ui.app.resources.backup_snapshot_failed_body
import moe.boundless.ui.app.resources.backup_snapshot_failed_title
import moe.boundless.ui.app.resources.backup_stop
import moe.boundless.ui.app.resources.backup_stopping
import moe.boundless.ui.app.resources.backup_title
import moe.boundless.ui.app.resources.backup_unlock
import moe.boundless.ui.app.resources.backup_unlock_title
import moe.boundless.ui.app.resources.backup_written
import moe.boundless.ui.app.resources.backup_wrong_password
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintCheckRow
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import org.jetbrains.compose.resources.stringResource

/**
 * The Backup and restore page in Mint: export, import, automatic backups and the snapshots on this device. The operation in front of
 * the reader (export, import, restore) is one sheet. [formatTime] words epoch milliseconds (as text) in the reader's locale;
 * [onPickFile] opens the platform's file picker; [onShareFile] offers a written file (path and name) to save or share.
 */
@Composable
public fun BackupScreen(
    state: BackupUiState,
    onEvent: (BackupEvent) -> Unit,
    formatTime: (String) -> String,
    onPickFile: () -> Unit,
    onShareFile: (path: String, name: String) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    var deleting by remember { mutableStateOf<String?>(null) }
    val request = state.request
    LaunchedEffect(request?.requestId) {
        if (request is BackupRequest.ShareFile) {
            onShareFile(request.path, request.name)
            onEvent(BackupEvent.RequestHandled(request.requestId))
        }
    }
    Box(modifier.fillMaxSize().testTag("backup_list")) {
        MintSettingsPage(stringResource(Res.string.backup_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            Form(state, onEvent, formatTime, onPickFile) { deleting = it }
            extra()
        }
        MintToast(
            state.message?.id,
            state.message?.text,
            { state.message?.let { onEvent(BackupEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
    if (state.flow != BackupFlow.Idle) FlowSheet(state, onEvent, formatTime, animate)
    val name = deleting
    if (name != null) {
        MintDialog(
            stringResource(Res.string.backup_delete_title),
            { deleting = null },
            message = stringResource(Res.string.backup_delete_body),
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.backup_cancel), { deleting = null })
            MintTextAction(
                stringResource(Res.string.backup_delete),
                {
                    onEvent(BackupEvent.DeleteSnapshot(name))
                    deleting = null
                },
                tone = MintTone.Error,
            )
        }
    }
}

@Composable
private fun Form(
    state: BackupUiState,
    onEvent: (BackupEvent) -> Unit,
    formatTime: (String) -> String,
    onPickFile: () -> Unit,
    askDelete: (String) -> Unit,
) {
    val settings = state.schedule
    val busy = state.flow != BackupFlow.Idle
    MintSection(stringResource(Res.string.backup_section_backup))
    MintActionRow(
        stringResource(Res.string.backup_export),
        { if (!busy) onEvent(BackupEvent.StartExport) },
        Modifier.testTag("backup_export"),
        note = stringResource(Res.string.backup_export_summary),
    )
    MintActionRow(
        stringResource(Res.string.backup_import),
        { if (!busy) onPickFile() },
        Modifier.testTag("backup_import"),
        note = stringResource(Res.string.backup_import_summary),
    )
    MintActionRow(
        stringResource(Res.string.backup_back_up_now),
        { if (!busy) onEvent(BackupEvent.BackUpNow) },
        Modifier.testTag("backup_now"),
        note = stringResource(Res.string.backup_back_up_now_summary),
    )

    MintSection(stringResource(Res.string.backup_section_auto))
    MintToggleRow(
        stringResource(Res.string.backup_auto),
        settings.enabled,
        { onEvent(BackupEvent.SetAutoBackup(it)) },
        Modifier.testTag("backup_auto"),
        note = stringResource(if (settings.enabled) Res.string.backup_auto_on else Res.string.backup_auto_off),
    )
    if (settings.enabled) {
        MintLineRow(
            stringResource(Res.string.backup_interval),
            note =
                if (settings.intervalHours == 1) {
                    stringResource(Res.string.backup_interval_one)
                } else {
                    stringResource(Res.string.backup_interval_many, settings.intervalHours)
                },
        )
        val intervals =
            state.intervalChoices.associateWith {
                if (it >= 24 && it % 24 == 0) {
                    stringResource(Res.string.backup_interval_days, it / 24)
                } else {
                    stringResource(Res.string.backup_interval_hours, it)
                }
            }
        MintChoices(state.intervalChoices, settings.intervalHours, { intervals.getValue(it) }, { onEvent(BackupEvent.SetInterval(it)) })
        MintLineRow(
            stringResource(Res.string.backup_keep),
            Modifier.padding(top = 6.dp),
            note =
                if (settings.keepCount == 0) {
                    stringResource(Res.string.backup_keep_caption_all)
                } else {
                    stringResource(Res.string.backup_keep_caption, settings.keepCount)
                },
        )
        val all = stringResource(Res.string.backup_keep_all)
        MintChoices(state.keepChoices, settings.keepCount, { if (it == 0) all else it.toString() }, { onEvent(BackupEvent.SetKeep(it)) })
    }
    MintToggleRow(
        stringResource(Res.string.backup_safety),
        settings.safetySnapshot,
        { onEvent(BackupEvent.SetSafetySnapshot(it)) },
        Modifier.testTag("backup_safety").padding(top = 6.dp),
        note = stringResource(if (settings.safetySnapshot) Res.string.backup_safety_on else Res.string.backup_safety_off),
    )
    val last = settings.lastAtEpochMillis
    if (settings.enabled || last != null) {
        MintLineRow(
            stringResource(Res.string.backup_last),
            note = if (last != null) formatTime(last.toString()) else stringResource(Res.string.backup_last_never),
        )
    }

    MintSection(stringResource(Res.string.backup_section_history))
    if (state.snapshots.isEmpty()) {
        MintBody(
            stringResource(if (state.snapshotsLoaded) Res.string.backup_history_empty else Res.string.backup_reading),
            color = MintColors.Dim,
        )
    } else {
        for (snapshot in state.snapshots) {
            MintLineRow(
                formatTime(snapshot.createdAtEpochMillis.toString()),
                Modifier.testTag("backup_snapshot_${snapshot.fileName}"),
                note = PageTransfer.size(snapshot.sizeBytes),
            ) {
                MintTextAction(
                    stringResource(Res.string.backup_restore_action),
                    { onEvent(BackupEvent.RestoreSnapshot(snapshot.fileName)) },
                )
                MintTextAction(stringResource(Res.string.backup_delete), { askDelete(snapshot.fileName) }, tone = MintTone.Error)
            }
        }
        MintBody(stringResource(Res.string.backup_history_hint), color = MintColors.Dim)
    }
    MintBody(stringResource(Res.string.backup_notes), Modifier.padding(top = 14.dp), color = MintColors.Dim)
}

@Composable
private fun FlowSheet(
    state: BackupUiState,
    onEvent: (BackupEvent) -> Unit,
    formatTime: (String) -> String,
    animate: Boolean,
) {
    val flow = state.flow
    val cancel = { onEvent(BackupEvent.Cancel) }
    when (flow) {
        BackupFlow.Idle -> {}

        is BackupFlow.ChoosingExport -> {
            val offered = flow.groups.filter { !it.unavailable }
            MintSheet(
                cancel,
                title = stringResource(Res.string.backup_export_title),
                animate = animate,
                headerActions = {
                    MintTextAction(stringResource(Res.string.backup_cancel), cancel)
                    MintTextAction(
                        stringResource(Res.string.backup_continue),
                        { onEvent(BackupEvent.ContinueExport) },
                        Modifier.testTag("backup_export_continue"),
                        tone = MintTone.Accent,
                        enabled = flow.groups.any { it.selected && !it.unavailable },
                    )
                },
            ) {
                MintCheckRow(
                    stringResource(Res.string.backup_everything),
                    offered.isNotEmpty() && offered.all { it.selected },
                    { onEvent(BackupEvent.SetExportAll(it)) },
                )
                for (group in flow.groups) {
                    MintCheckRow(
                        group.label,
                        group.selected && !group.unavailable,
                        { if (!group.unavailable) onEvent(BackupEvent.ToggleExportGroup(group.section)) },
                        Modifier.testTag("backup_export_group_${group.section.name}"),
                        trailing = if (group.unavailable) stringResource(Res.string.backup_not_available) else null,
                    )
                }
            }
        }

        BackupFlow.AskingExportPassword -> {
            PasswordSheet(
                stringResource(Res.string.backup_password_title),
                stringResource(Res.string.backup_password_body),
                stringResource(Res.string.backup_password_hint),
                stringResource(Res.string.backup_continue),
                null,
                false,
                true,
                { onEvent(BackupEvent.ConfirmExport(it)) },
                cancel,
                animate,
            )
        }

        is BackupFlow.Exporting -> {
            BusyDialog(
                stringResource(Res.string.backup_exporting),
                if (flow.total >
                    0
                ) {
                    flow.done.toFloat() / flow.total
                } else {
                    null
                },
                cancel,
                animate,
            )
        }

        BackupFlow.Opening -> {
            BusyDialog(stringResource(Res.string.backup_opening), null, cancel, animate)
        }

        is BackupFlow.AskingPassword -> {
            PasswordSheet(
                stringResource(Res.string.backup_unlock_title),
                null,
                stringResource(Res.string.backup_password_label),
                stringResource(Res.string.backup_unlock),
                if (flow.wrong) stringResource(Res.string.backup_wrong_password) else null,
                flow.unlocking,
                false,
                { onEvent(BackupEvent.PasswordEntered(it)) },
                cancel,
                animate,
            )
        }

        is BackupFlow.ChoosingRestore -> {
            RestoreChoices(flow, onEvent, formatTime, animate)
        }

        is BackupFlow.SnapshotFailed -> {
            MintDialog(
                stringResource(Res.string.backup_snapshot_failed_title),
                cancel,
                message = flow.message + "\n\n" + stringResource(Res.string.backup_snapshot_failed_body),
                animate = animate,
            ) {
                MintTextAction(stringResource(Res.string.backup_cancel), cancel, tone = MintTone.Accent)
                MintTextAction(
                    stringResource(Res.string.backup_restore_anyway),
                    { onEvent(BackupEvent.RestoreWithoutSnapshot) },
                    tone = MintTone.Error,
                )
            }
        }

        is BackupFlow.Restoring -> {
            MintSheet(
                {},
                title = stringResource(Res.string.backup_running_title),
                animate = animate,
                headerActions = {
                    MintTextAction(
                        stringResource(if (flow.cancelling) Res.string.backup_stopping else Res.string.backup_stop),
                        cancel,
                        Modifier.testTag("backup_stop"),
                        enabled = !flow.cancelling,
                    )
                },
            ) {
                for (row in flow.rows) RunItem(row)
            }
        }

        is BackupFlow.Finished -> {
            val summary = flow.summary
            MintSheet(
                { onEvent(BackupEvent.DismissResult) },
                title = resultTitle(summary),
                doneLabel = stringResource(Res.string.backup_done),
                animate = animate,
            ) {
                for (row in flow.rows) {
                    val text = resultText(row.result)
                    MintLineRow(row.label, note = text.ifEmpty { null })
                }
                if (summary.notes.isNotEmpty()) {
                    MintSection(stringResource(Res.string.backup_result_notes))
                    for (note in summary.notes) MintBody(note, color = MintColors.Dim)
                }
            }
        }
    }
}

@Composable
private fun resultTitle(summary: RestoreSummary): String =
    stringResource(
        when {
            summary.wasCancelled -> Res.string.backup_result_cancelled
            summary.failedSections.isEmpty() -> Res.string.backup_result_title
            else -> Res.string.backup_result_failed
        },
    )

@Composable
private fun RunItem(row: RunRow) {
    when (row.phase) {
        RunPhase.Running -> {
            MintLineRow(row.label)
            MintProgressBar(if (row.total > 0) row.done.toFloat() / row.total else 0f, Modifier.fillMaxWidth().padding(bottom = 8.dp))
        }

        RunPhase.Waiting -> {
            MintLineRow(row.label, note = stringResource(Res.string.backup_phase_waiting))
        }

        RunPhase.Skipped -> {
            MintLineRow(row.label, note = stringResource(Res.string.backup_phase_skipped))
        }

        RunPhase.Cancelled -> {
            MintLineRow(row.label, note = stringResource(Res.string.backup_phase_cancelled))
        }

        RunPhase.Done, RunPhase.Failed -> {
            MintLineRow(row.label, note = resultText(row.result).ifEmpty { null })
        }
    }
}

@Composable
private fun resultText(result: SectionResult?): String {
    when (result) {
        null -> return ""
        is SectionResult.Failed -> return result.message
        SectionResult.Cancelled -> return stringResource(Res.string.backup_phase_cancelled)
        is SectionResult.Skipped -> return stringResource(Res.string.backup_phase_skipped)
        is SectionResult.Done -> Unit
    }
    val parts = mutableListOf<String>()
    if (result.added > 0) parts += stringResource(Res.string.backup_result_added, result.added)
    if (result.updated > 0) parts += stringResource(Res.string.backup_result_changed, result.updated)
    if (result.failedRecords > 0) parts += stringResource(Res.string.backup_result_skipped, result.failedRecords)
    return if (parts.isEmpty()) stringResource(Res.string.backup_nothing_to_add) else parts.joinToString(", ")
}

@Composable
private fun PasswordSheet(
    title: String,
    note: String?,
    prompt: String,
    action: String,
    error: String?,
    busy: Boolean,
    allowEmpty: Boolean,
    submit: (String) -> Unit,
    cancel: () -> Unit,
    animate: Boolean,
) {
    var password by remember { mutableStateOf("") }
    MintSheet(
        cancel,
        title = title,
        animate = animate,
        headerActions = {
            MintTextAction(stringResource(Res.string.backup_cancel), cancel, enabled = !busy)
            if (busy) {
                MintSpinner()
            } else {
                MintTextAction(
                    action,
                    { submit(password) },
                    Modifier.testTag("backup_password_confirm"),
                    tone = MintTone.Accent,
                    enabled = allowEmpty || password.isNotEmpty(),
                )
            }
        },
    ) {
        MintTextField(
            password,
            { if (!busy) password = it },
            Modifier.padding(top = 8.dp),
            placeholder = prompt,
            fieldModifier = Modifier.testTag("backup_password_field"),
            visualTransformation = PasswordVisualTransformation(),
            isError = error != null,
        )
        if (note != null) MintBody(note, Modifier.padding(top = 8.dp), color = MintColors.Dim)
        if (error != null) MintBody(error, Modifier.padding(top = 8.dp), color = MintColors.ErrorInk)
    }
}

@Composable
private fun BusyDialog(
    text: String,
    fraction: Float?,
    cancel: () -> Unit,
    animate: Boolean,
) {
    MintDialog(
        text,
        {},
        animate = animate,
        content = {
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (fraction != null) MintProgressBar(fraction, Modifier.fillMaxWidth()) else MintSpinner()
            }
        },
    ) {
        MintTextAction(stringResource(Res.string.backup_cancel), cancel)
    }
}

@Composable
private fun originName(origin: BackupOrigin): String =
    stringResource(
        when (origin) {
            BackupOrigin.Mihon -> Res.string.backup_origin_mihon
            BackupOrigin.Paperback -> Res.string.backup_origin_paperback
            BackupOrigin.Boundless2 -> Res.string.backup_origin_boundless2
            else -> Res.string.backup_origin_boundless
        },
    )

@Composable
private fun RestoreChoices(
    flow: BackupFlow.ChoosingRestore,
    onEvent: (BackupEvent) -> Unit,
    formatTime: (String) -> String,
    animate: Boolean,
) {
    val available = flow.rows.filter { it.availability == RestoreAvailability.Available }
    val isImport = flow.origin == BackupOrigin.Mihon || flow.origin == BackupOrigin.Paperback || flow.origin == BackupOrigin.Boundless2
    val cancel = { onEvent(BackupEvent.Cancel) }
    MintSheet(
        cancel,
        title =
            if (isImport) {
                stringResource(
                    Res.string.backup_import_title,
                    originName(flow.origin),
                )
            } else {
                stringResource(Res.string.backup_restore_title)
            },
        animate = animate,
        headerActions = {
            MintTextAction(stringResource(Res.string.backup_cancel), cancel)
            MintTextAction(
                stringResource(if (isImport) Res.string.backup_import_action else Res.string.backup_restore_action),
                { onEvent(BackupEvent.ConfirmRestore) },
                Modifier.testTag("backup_restore_confirm"),
                tone = MintTone.Accent,
                enabled = flow.canRestore,
            )
        },
    ) {
        flow.exportedAtEpochMillis?.let {
            MintBody(
                stringResource(Res.string.backup_written, formatTime(it.toString())),
                Modifier.padding(top = 8.dp),
                color = MintColors.Dim,
            )
        }
        MintCheckRow(
            stringResource(Res.string.backup_restore_everything),
            available.isNotEmpty() && available.all { it.selected },
            { if (available.isNotEmpty()) onEvent(BackupEvent.SetRestoreAll(it)) },
        )
        for (row in flow.rows) {
            val usable = row.availability == RestoreAvailability.Available
            MintCheckRow(
                row.label,
                row.selected && usable,
                { if (usable) onEvent(BackupEvent.ToggleRestoreSection(row.section)) },
                Modifier.testTag("backup_restore_group_${row.section.name}"),
            )
            MintBody(rowSubtitle(row), Modifier.padding(start = 2.dp, bottom = 4.dp), color = MintColors.Dim)
        }
        MintBody(stringResource(Res.string.backup_restore_merge), Modifier.padding(top = 8.dp), color = MintColors.Dim)
        if (flow.safetySnapshot) MintBody(stringResource(Res.string.backup_restore_snapshot), color = MintColors.Dim)
        if (flow.fetches > 0) MintBody(stringResource(Res.string.backup_restore_fetch, flow.fetches), color = MintColors.Dim)
        for (note in flow.notes) MintBody(note, color = MintColors.Dim)
    }
}

@Composable
private fun rowSubtitle(row: RestoreRow): String =
    when (row.availability) {
        RestoreAvailability.NotInFile -> stringResource(Res.string.backup_not_in_file)
        RestoreAvailability.Unavailable -> stringResource(Res.string.backup_not_available)
        RestoreAvailability.Available -> row.preview?.let { previewText(row.section, it) } ?: stringResource(Res.string.backup_reading)
    }

/** What restoring [section] would do, in a sentence. A section with nothing to change says so. */
@Composable
private fun previewText(
    section: BackupSectionId,
    preview: SectionPreview,
): String {
    val add = preview.toAdd
    val secondary = preview.secondaryToAdd
    val update = preview.toUpdate
    val adds = mutableListOf<String>()
    val updates = mutableListOf<String>()
    var replaces: String? = null
    when (section) {
        BackupSectionId.LibraryAndCategories -> {
            if (add > 0) adds += stringResource(Res.string.backup_count_titles, add)
            if (secondary > 0) adds += stringResource(Res.string.backup_count_shelves, secondary)
            if (update > 0) updates += stringResource(Res.string.backup_count_titles, update)
        }

        BackupSectionId.History -> {
            if (add + update > 0) adds += stringResource(Res.string.backup_count_history, add + update)
        }

        BackupSectionId.TrackingLinks -> {
            if (add > 0) adds += stringResource(Res.string.backup_count_links, add)
        }

        BackupSectionId.ExtensionsAndRepos -> {
            if (add > 0) adds += stringResource(Res.string.backup_count_sources, add)
            if (secondary > 0) adds += stringResource(Res.string.backup_count_repos, secondary)
        }

        else -> {
            if (update > 0) replaces = stringResource(Res.string.backup_count_settings, update)
        }
    }
    val parts = mutableListOf<String>()
    if (adds.isNotEmpty()) parts += stringResource(Res.string.backup_preview_adds, adds.joinToString(", "))
    if (updates.isNotEmpty()) parts += stringResource(Res.string.backup_preview_updates, updates.joinToString(", "))
    if (replaces != null) parts += stringResource(Res.string.backup_preview_replaces, replaces)
    if (parts.isEmpty()) parts += stringResource(Res.string.backup_nothing_to_add)
    if (preview.unreadable > 0) parts += stringResource(Res.string.backup_preview_unreadable, preview.unreadable)
    return parts.joinToString(". ")
}
