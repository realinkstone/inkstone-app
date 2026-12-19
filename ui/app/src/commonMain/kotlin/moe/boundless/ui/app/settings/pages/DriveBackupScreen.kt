package moe.boundless.ui.app.settings.pages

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
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.backup.DriveBackupEvery
import moe.boundless.core.model.reader.PageTransfer
import moe.boundless.feature.backup.drive.DriveBackupEvent
import moe.boundless.feature.backup.drive.DriveBackupUiState
import moe.boundless.feature.backup.drive.LocalFilesSummary
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.drive_account
import moe.boundless.ui.app.resources.drive_account_note
import moe.boundless.ui.app.resources.drive_auto
import moe.boundless.ui.app.resources.drive_auto_enable
import moe.boundless.ui.app.resources.drive_auto_enable_note
import moe.boundless.ui.app.resources.drive_auto_note
import moe.boundless.ui.app.resources.drive_auto_note_signed_out
import moe.boundless.ui.app.resources.drive_back_up_now
import moe.boundless.ui.app.resources.drive_backing_up
import moe.boundless.ui.app.resources.drive_backup
import moe.boundless.ui.app.resources.drive_backup_note
import moe.boundless.ui.app.resources.drive_caption_day
import moe.boundless.ui.app.resources.drive_caption_half_hour
import moe.boundless.ui.app.resources.drive_caption_hour
import moe.boundless.ui.app.resources.drive_caption_last
import moe.boundless.ui.app.resources.drive_caption_open
import moe.boundless.ui.app.resources.drive_caption_six_hours
import moe.boundless.ui.app.resources.drive_caption_twelve_hours
import moe.boundless.ui.app.resources.drive_caption_week
import moe.boundless.ui.app.resources.drive_every_day
import moe.boundless.ui.app.resources.drive_every_half_hour
import moe.boundless.ui.app.resources.drive_every_hour
import moe.boundless.ui.app.resources.drive_every_open
import moe.boundless.ui.app.resources.drive_every_six_hours
import moe.boundless.ui.app.resources.drive_every_twelve_hours
import moe.boundless.ui.app.resources.drive_every_week
import moe.boundless.ui.app.resources.drive_last_backup
import moe.boundless.ui.app.resources.drive_local
import moe.boundless.ui.app.resources.drive_local_device
import moe.boundless.ui.app.resources.drive_local_drive
import moe.boundless.ui.app.resources.drive_local_include
import moe.boundless.ui.app.resources.drive_local_include_note
import moe.boundless.ui.app.resources.drive_local_none
import moe.boundless.ui.app.resources.drive_local_note
import moe.boundless.ui.app.resources.drive_local_sign_in
import moe.boundless.ui.app.resources.drive_local_summary
import moe.boundless.ui.app.resources.drive_none_yet
import moe.boundless.ui.app.resources.drive_restore
import moe.boundless.ui.app.resources.drive_restore_body
import moe.boundless.ui.app.resources.drive_restore_note
import moe.boundless.ui.app.resources.drive_restore_row
import moe.boundless.ui.app.resources.drive_restore_title
import moe.boundless.ui.app.resources.drive_restoring
import moe.boundless.ui.app.resources.drive_run
import moe.boundless.ui.app.resources.drive_sign_in
import moe.boundless.ui.app.resources.drive_sign_in_note
import moe.boundless.ui.app.resources.drive_sign_out
import moe.boundless.ui.app.resources.drive_signed_in
import moe.boundless.ui.app.resources.drive_signing_in
import moe.boundless.ui.app.resources.drive_title
import moe.boundless.ui.app.resources.settings_cancel
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The Google Drive backup page in Mint: sign in with the reader's own Google account, back up now, restore. [formatTime] words a time
 * (epoch milliseconds as text) in the reader's locale.
 */
@Composable
public fun DriveBackupScreen(
    state: DriveBackupUiState,
    onEvent: (DriveBackupEvent) -> Unit,
    formatTime: (String) -> String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var confirmingRestore by remember { mutableStateOf(false) }
    Box(modifier.fillMaxSize().testTag("drive_screen")) {
        MintSettingsPage(stringResource(Res.string.drive_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            Account(state, onEvent)
            if (state.localAvailable) LocalFiles(state, onEvent)
            Auto(state, onEvent, formatTime)
            MintSection(stringResource(Res.string.drive_backup))
            MintLineRow(stringResource(Res.string.drive_last_backup), note = lastBackup(state, formatTime))
            MintLineRow(
                stringResource(
                    if (state.busy ==
                        DriveBackupUiState.Busy.BackingUp
                    ) {
                        Res.string.drive_backing_up
                    } else {
                        Res.string.drive_back_up_now
                    },
                ),
                note = if (state.busy == DriveBackupUiState.Busy.BackingUp) state.progress else null,
            ) {
                if (state.busy == DriveBackupUiState.Busy.BackingUp) {
                    MintSpinner()
                } else {
                    MintTextAction(
                        stringResource(Res.string.drive_run),
                        { onEvent(DriveBackupEvent.BackUp) },
                        Modifier.testTag("drive_back_up"),
                        enabled = state.canAct,
                    )
                }
            }
            MintLineRow(
                stringResource(
                    if (state.busy == DriveBackupUiState.Busy.Restoring) Res.string.drive_restoring else Res.string.drive_restore_row,
                ),
                note =
                    (if (state.busy == DriveBackupUiState.Busy.Restoring) state.progress else null)
                        ?: stringResource(Res.string.drive_restore_note),
            ) {
                if (state.busy == DriveBackupUiState.Busy.Restoring) {
                    MintSpinner()
                } else {
                    MintTextAction(
                        stringResource(Res.string.drive_restore),
                        { confirmingRestore = true },
                        Modifier.testTag("drive_restore"),
                        enabled = state.canAct && state.latest != null,
                    )
                }
            }
            MintBody(stringResource(Res.string.drive_backup_note), color = MintColors.Dim)
        }
        MintToast(
            state.message?.id,
            state.message?.text,
            { onEvent(DriveBackupEvent.DismissMessage) },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
    if (confirmingRestore) {
        MintDialog(
            stringResource(Res.string.drive_restore_title),
            { confirmingRestore = false },
            message = stringResource(Res.string.drive_restore_body),
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.settings_cancel), { confirmingRestore = false })
            MintTextAction(
                stringResource(Res.string.drive_restore),
                {
                    onEvent(DriveBackupEvent.Restore)
                    confirmingRestore = false
                },
                tone = MintTone.Accent,
            )
        }
    }
}

@Composable
private fun Account(
    state: DriveBackupUiState,
    onEvent: (DriveBackupEvent) -> Unit,
) {
    MintSection(stringResource(Res.string.drive_account))
    val account = state.account
    if (account != null) {
        MintLineRow(account.email, note = stringResource(Res.string.drive_signed_in))
        MintLineRow(stringResource(Res.string.drive_sign_out)) {
            MintTextAction(
                stringResource(Res.string.drive_sign_out),
                { onEvent(DriveBackupEvent.SignOut) },
                Modifier.testTag("drive_sign_out"),
                tone = MintTone.Error,
                enabled = state.busy == DriveBackupUiState.Busy.None,
            )
        }
    } else {
        val signingIn = state.busy == DriveBackupUiState.Busy.SigningIn
        MintLineRow(
            stringResource(if (signingIn) Res.string.drive_signing_in else Res.string.drive_sign_in),
            note = stringResource(Res.string.drive_sign_in_note),
        ) {
            if (signingIn) {
                MintSpinner()
            } else {
                MintTextAction(
                    stringResource(Res.string.drive_sign_in),
                    { onEvent(DriveBackupEvent.SignIn) },
                    Modifier.testTag("drive_sign_in"),
                    enabled = state.supported && state.busy == DriveBackupUiState.Busy.None,
                )
            }
        }
    }
    MintBody(stringResource(Res.string.drive_account_note), color = MintColors.Dim)
}

@Composable
private fun LocalFiles(
    state: DriveBackupUiState,
    onEvent: (DriveBackupEvent) -> Unit,
) {
    MintSection(stringResource(Res.string.drive_local))
    MintToggleRow(
        stringResource(Res.string.drive_local_include),
        state.includeLocalFiles,
        { onEvent(DriveBackupEvent.SetIncludeLocalFiles(it)) },
        Modifier.testTag("drive_local_include"),
        note = stringResource(Res.string.drive_local_include_note),
    )
    MintLineRow(stringResource(Res.string.drive_local_device), note = localSummary(state.localOnDevice))
    MintLineRow(
        stringResource(Res.string.drive_local_drive),
        note = if (state.account == null) stringResource(Res.string.drive_local_sign_in) else localSummary(state.localInDrive),
    )
    MintBody(stringResource(Res.string.drive_local_note), color = MintColors.Dim)
}

@Composable
private fun localSummary(summary: LocalFilesSummary?): String =
    if (summary == null) {
        stringResource(Res.string.drive_local_none)
    } else {
        stringResource(Res.string.drive_local_summary, summary.titles, PageTransfer.size(summary.bytes))
    }

@Composable
private fun lastBackup(
    state: DriveBackupUiState,
    formatTime: (String) -> String,
): String {
    if (state.account == null) return stringResource(Res.string.drive_local_sign_in)
    val latest = state.latest ?: return stringResource(Res.string.drive_none_yet)
    val size = PageTransfer.size(latest.sizeBytes)
    val millis = latest.modifiedAtEpochMillis ?: return size
    return formatTime(millis.toString()) + "  /  " + size
}

private fun everyShort(every: DriveBackupEvery): StringResource =
    when (every) {
        DriveBackupEvery.AppOpen -> Res.string.drive_every_open
        DriveBackupEvery.HalfHour -> Res.string.drive_every_half_hour
        DriveBackupEvery.Hour -> Res.string.drive_every_hour
        DriveBackupEvery.SixHours -> Res.string.drive_every_six_hours
        DriveBackupEvery.TwelveHours -> Res.string.drive_every_twelve_hours
        DriveBackupEvery.Day -> Res.string.drive_every_day
        DriveBackupEvery.Week -> Res.string.drive_every_week
    }

private fun everyCaption(every: DriveBackupEvery): StringResource =
    when (every) {
        DriveBackupEvery.AppOpen -> Res.string.drive_caption_open
        DriveBackupEvery.HalfHour -> Res.string.drive_caption_half_hour
        DriveBackupEvery.Hour -> Res.string.drive_caption_hour
        DriveBackupEvery.SixHours -> Res.string.drive_caption_six_hours
        DriveBackupEvery.TwelveHours -> Res.string.drive_caption_twelve_hours
        DriveBackupEvery.Day -> Res.string.drive_caption_day
        DriveBackupEvery.Week -> Res.string.drive_caption_week
    }

@Composable
private fun Auto(
    state: DriveBackupUiState,
    onEvent: (DriveBackupEvent) -> Unit,
    formatTime: (String) -> String,
) {
    val auto = state.autoBackup
    MintSection(stringResource(Res.string.drive_auto))
    MintToggleRow(
        stringResource(Res.string.drive_auto_enable),
        auto.enabled,
        { onEvent(DriveBackupEvent.SetAutoEnabled(it)) },
        Modifier.testTag("drive_auto"),
        note = stringResource(Res.string.drive_auto_enable_note),
    )
    if (auto.enabled) {
        val caption = stringResource(everyCaption(auto.every))
        val last = auto.lastAtEpochMillis
        MintBody(
            if (last == null) caption else stringResource(Res.string.drive_caption_last, caption, formatTime(last.toString())),
            Modifier.padding(top = 8.dp),
            color = MintColors.Body,
        )
        val names = DriveBackupEvery.entries.associateWith { stringResource(everyShort(it)) }
        MintChoices(
            DriveBackupEvery.entries.toList(),
            auto.every,
            { names.getValue(it) },
            { onEvent(DriveBackupEvent.SetAutoEvery(it)) },
            Modifier.padding(top = 4.dp),
        )
    }
    MintBody(
        stringResource(if (state.account == null) Res.string.drive_auto_note_signed_out else Res.string.drive_auto_note),
        color = MintColors.Dim,
    )
}
