package moe.boundless.ui.app.settings.pages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import moe.boundless.feature.backup.icloud.DeviceReading
import moe.boundless.feature.backup.icloud.ICloudSnapshotState
import moe.boundless.feature.backup.icloud.ICloudSyncEvent
import moe.boundless.feature.backup.icloud.ICloudSyncUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.icloud_auto
import moe.boundless.ui.app.resources.icloud_auto_note
import moe.boundless.ui.app.resources.icloud_available
import moe.boundless.ui.app.resources.icloud_categories
import moe.boundless.ui.app.resources.icloud_checking
import moe.boundless.ui.app.resources.icloud_data
import moe.boundless.ui.app.resources.icloud_data_note
import moe.boundless.ui.app.resources.icloud_delete
import moe.boundless.ui.app.resources.icloud_delete_body
import moe.boundless.ui.app.resources.icloud_delete_title
import moe.boundless.ui.app.resources.icloud_deleting
import moe.boundless.ui.app.resources.icloud_device_name
import moe.boundless.ui.app.resources.icloud_device_name_note
import moe.boundless.ui.app.resources.icloud_devices
import moe.boundless.ui.app.resources.icloud_devices_empty
import moe.boundless.ui.app.resources.icloud_drive
import moe.boundless.ui.app.resources.icloud_handoff
import moe.boundless.ui.app.resources.icloud_handoff_note
import moe.boundless.ui.app.resources.icloud_handoff_section
import moe.boundless.ui.app.resources.icloud_history
import moe.boundless.ui.app.resources.icloud_last_synced
import moe.boundless.ui.app.resources.icloud_never
import moe.boundless.ui.app.resources.icloud_no_snapshot
import moe.boundless.ui.app.resources.icloud_no_snapshot_note
import moe.boundless.ui.app.resources.icloud_not_named
import moe.boundless.ui.app.resources.icloud_nothing_read
import moe.boundless.ui.app.resources.icloud_retry
import moe.boundless.ui.app.resources.icloud_sign_in
import moe.boundless.ui.app.resources.icloud_snapshot
import moe.boundless.ui.app.resources.icloud_status
import moe.boundless.ui.app.resources.icloud_sync
import moe.boundless.ui.app.resources.icloud_sync_note
import moe.boundless.ui.app.resources.icloud_sync_now
import moe.boundless.ui.app.resources.icloud_sync_section
import moe.boundless.ui.app.resources.icloud_syncing
import moe.boundless.ui.app.resources.icloud_this_device
import moe.boundless.ui.app.resources.icloud_title
import moe.boundless.ui.app.resources.icloud_titles
import moe.boundless.ui.app.resources.icloud_unavailable
import moe.boundless.ui.app.resources.icloud_updated
import moe.boundless.ui.app.resources.icloud_wifi_only
import moe.boundless.ui.app.resources.icloud_wifi_only_note
import moe.boundless.ui.app.resources.settings_cancel
import moe.boundless.ui.app.resources.settings_delete
import moe.boundless.ui.app.resources.settings_save
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * The iCloud sync page in Mint: whether iCloud is there, the switches, Sync now and Handoff, this device's name and the snapshot in
 * iCloud with the way to delete it. [formatTime] and [formatAgo] word a time (epoch milliseconds as text) in the reader's locale;
 * [openReading] opens what another device was reading (source, title and chapter ids).
 */
@Composable
public fun ICloudSyncScreen(
    state: ICloudSyncUiState,
    onEvent: (ICloudSyncEvent) -> Unit,
    formatTime: (String) -> String,
    formatAgo: (String) -> String,
    openReading: (String, String, String) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var confirmingDelete by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf("") }
    Box(modifier.fillMaxSize().testTag("icloud_list")) {
        MintSettingsPage(stringResource(Res.string.icloud_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            Status(state, onEvent)
            MintSection(stringResource(Res.string.icloud_sync_section))
            MintToggleRow(
                stringResource(Res.string.icloud_sync),
                state.enabled,
                { onEvent(ICloudSyncEvent.SetEnabled(it)) },
                Modifier.testTag("icloud_enabled"),
                note = stringResource(Res.string.icloud_sync_note),
            )
            MintToggleRow(
                stringResource(Res.string.icloud_auto),
                state.autoSync,
                { onEvent(ICloudSyncEvent.SetAutoSync(it)) },
                Modifier.testTag("icloud_auto"),
                note = stringResource(Res.string.icloud_auto_note),
            )
            MintToggleRow(
                stringResource(Res.string.icloud_wifi_only),
                state.syncWifiOnly,
                { onEvent(ICloudSyncEvent.SetWifiOnly(it)) },
                Modifier.testTag("icloud_wifi_only"),
                note = stringResource(Res.string.icloud_wifi_only_note),
            )
            MintLineRow(
                stringResource(Res.string.icloud_last_synced),
                note = state.lastSyncedAtEpochMillis?.let { formatTime(it.toString()) } ?: stringResource(Res.string.icloud_never),
            )
            MintLineRow(stringResource(if (state.syncing) Res.string.icloud_syncing else Res.string.icloud_sync_now)) {
                if (state.syncing) {
                    MintSpinner()
                } else {
                    MintTextAction(
                        stringResource(Res.string.icloud_sync_now),
                        { onEvent(ICloudSyncEvent.SyncNow) },
                        Modifier.testTag("icloud_sync_now"),
                        enabled = state.canSync && state.enabled,
                    )
                }
            }
            MintSection(stringResource(Res.string.icloud_handoff_section))
            MintToggleRow(
                stringResource(Res.string.icloud_handoff),
                state.handoff,
                { onEvent(ICloudSyncEvent.SetHandoff(it)) },
                Modifier.testTag("icloud_handoff"),
                note = stringResource(Res.string.icloud_handoff_note),
            )
            Devices(state, formatAgo, openReading) {
                draftName = state.deviceName ?: ""
                naming = true
            }
            Snapshot(state, onEvent, formatTime) { confirmingDelete = true }
        }
        MintToast(
            state.message?.id,
            state.message?.text,
            { state.message?.let { onEvent(ICloudSyncEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
    if (confirmingDelete) {
        MintDialog(
            stringResource(Res.string.icloud_delete_title),
            { confirmingDelete = false },
            message = stringResource(Res.string.icloud_delete_body),
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.settings_cancel), { confirmingDelete = false })
            MintTextAction(
                stringResource(Res.string.icloud_delete),
                {
                    onEvent(ICloudSyncEvent.DeleteSnapshot)
                    confirmingDelete = false
                },
                tone = MintTone.Error,
            )
        }
    }
    if (naming) {
        MintDialog(
            stringResource(Res.string.icloud_device_name),
            { naming = false },
            message = stringResource(Res.string.icloud_device_name_note),
            animate = animate,
            content = {
                MintTextField(draftName, { draftName = it }, placeholder = stringResource(Res.string.icloud_not_named))
            },
        ) {
            MintTextAction(stringResource(Res.string.settings_cancel), { naming = false })
            MintTextAction(
                stringResource(Res.string.settings_save),
                {
                    onEvent(ICloudSyncEvent.SetDeviceName(draftName))
                    naming = false
                },
                tone = MintTone.Accent,
            )
        }
    }
}

@Composable
private fun Status(
    state: ICloudSyncUiState,
    onEvent: (ICloudSyncEvent) -> Unit,
) {
    MintSection(stringResource(Res.string.icloud_status))
    val available = state.available
    MintLineRow(
        stringResource(Res.string.icloud_drive),
        Modifier.clickable(role = Role.Button) { onEvent(ICloudSyncEvent.Refresh) }.testTag("icloud_status"),
        note =
            stringResource(
                when (available) {
                    null -> Res.string.icloud_checking
                    true -> Res.string.icloud_available
                    false -> Res.string.icloud_unavailable
                },
            ),
    ) {
        if (available == null) MintSpinner()
    }
    if (available == false) MintBody(stringResource(Res.string.icloud_sign_in), color = MintColors.Dim)
}

@Composable
private fun reading(reading: DeviceReading?): String {
    if (reading == null) return stringResource(Res.string.icloud_nothing_read)
    var line = reading.title
    if (reading.chapterLabel.isNotEmpty()) line += " / ${reading.chapterLabel}"
    if (reading.progress > 0) line += " / ${(reading.progress * 100).roundToInt()}%"
    return line
}

@Composable
private fun Devices(
    state: ICloudSyncUiState,
    formatAgo: (String) -> String,
    openReading: (String, String, String) -> Unit,
    rename: () -> Unit,
) {
    MintSection(stringResource(Res.string.icloud_devices))
    MintActionRow(
        stringResource(Res.string.icloud_this_device, state.ownName),
        rename,
        Modifier.testTag("icloud_device_name"),
        note = reading(state.ownReading),
    )
    for (device in state.devices) {
        val latest = device.latest
        MintLineRow(
            device.name,
            Modifier
                .then(
                    if (latest !=
                        null
                    ) {
                        Modifier.clickable(role = Role.Button) { openReading(latest.sourceId, latest.mangaId, latest.chapterId) }
                    } else {
                        Modifier
                    },
                ).testTag("icloud_device_${device.id}"),
            note = reading(latest),
        ) {
            MintBody(formatAgo(device.updatedAtEpochMillis.toString()), color = MintColors.Dim)
        }
    }
    if (state.devices.isEmpty()) MintBody(stringResource(Res.string.icloud_devices_empty), color = MintColors.Dim)
}

@Composable
private fun Snapshot(
    state: ICloudSyncUiState,
    onEvent: (ICloudSyncEvent) -> Unit,
    formatTime: (String) -> String,
    confirmDelete: () -> Unit,
) {
    MintSection(stringResource(Res.string.icloud_data))
    when (val snapshot = state.snapshot) {
        is ICloudSnapshotState.Present -> {
            val info = snapshot.info
            MintLineRow(
                stringResource(Res.string.icloud_snapshot),
                note =
                    listOf(
                        stringResource(Res.string.icloud_titles, info.titles),
                        stringResource(Res.string.icloud_categories, info.categories),
                        stringResource(Res.string.icloud_history, info.historyRows),
                    ).joinToString(" / "),
            )
            MintLineRow(
                stringResource(Res.string.icloud_updated),
                note = info.writtenAtEpochMillis?.let { formatTime(it.toString()) } ?: "",
            )
            MintLineRow(stringResource(if (state.deleting) Res.string.icloud_deleting else Res.string.icloud_delete)) {
                if (state.deleting) {
                    MintSpinner()
                } else {
                    MintTextAction(
                        stringResource(Res.string.settings_delete),
                        confirmDelete,
                        Modifier.testTag("icloud_delete"),
                        tone = MintTone.Error,
                        enabled = state.canSync,
                    )
                }
            }
        }

        is ICloudSnapshotState.Failed -> {
            MintActionRow(snapshot.message, { onEvent(ICloudSyncEvent.Refresh) }, note = stringResource(Res.string.icloud_retry))
        }

        ICloudSnapshotState.Loading -> {
            MintLineRow(stringResource(Res.string.icloud_checking)) { MintSpinner() }
        }

        ICloudSnapshotState.None -> {
            MintLineRow(stringResource(Res.string.icloud_no_snapshot), note = stringResource(Res.string.icloud_no_snapshot_note))
        }
    }
    MintBody(stringResource(Res.string.icloud_data_note), color = MintColors.Dim)
}
