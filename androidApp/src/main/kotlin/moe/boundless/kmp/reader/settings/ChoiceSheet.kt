package moe.boundless.kmp.reader.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.SettingRow
import moe.boundless.kmp.R
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.panel.PanelAlertDialog
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintSheet

/** The picker of a setting with many options, as a Mint sheet. Choosing one sends it and closes. */
@Composable
internal fun ChoiceSheet(
    row: SettingRow.Choice,
    onSheet: Boolean,
    onEvent: (ReadingSettingsEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val title = stringResource(R.string.reader_settings_ui_choose, rowTitle(row.id, onSheet))
    MintHost {
        MintSheet(
            onDismiss = onDismiss,
            modifier = Modifier.tag(ReaderSettingsTags.CHOICE_SHEET),
            title = title,
            animate = !rememberReduceMotion(),
        ) {
            for (option in row.options) {
                key(option.id) {
                    MintOptionRow(
                        text = optionName(row.id, option.id),
                        chosen = option.id == row.selected,
                        onChoose = {
                            onEvent(ReadingSettingsEvent.SetChoice(row.id, option.id))
                            onDismiss()
                        },
                        modifier = Modifier.tag(ReaderSettingsTags.option(row.id, option.id)),
                    )
                }
            }
        }
    }
}

/**
 * The alert a destructive button asks before it runs: its title, message and confirm label are the row's `_confirm_` strings.
 * Confirming sends [ReadingSettingsEvent.Run] for the row and closes; cancelling closes and sends nothing.
 */
@Composable
internal fun ConfirmAlert(
    row: SettingRow.Action,
    onEvent: (ReadingSettingsEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val title = rememberSettingText(SettingsNames.confirmTitle(row.id)) ?: row.id
    val message = rememberSettingText(SettingsNames.confirmMessage(row.id)) ?: ""
    val action = rememberSettingText(SettingsNames.confirmAction(row.id)) ?: row.id
    ConfirmDialog(
        title = title,
        message = message,
        action = action,
        onConfirm = {
            onEvent(ReadingSettingsEvent.Run(row.id))
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

/** An alert with a destructive confirm button in the error color and a Cancel. */
@Composable
internal fun ConfirmDialog(
    title: String,
    message: String,
    action: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    PanelAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.tag(ReaderSettingsTags.CONFIRM),
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.tag(ReaderSettingsTags.CONFIRM_ACTION),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(action)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.tag(ReaderSettingsTags.CONFIRM_CANCEL)) {
                Text(stringResource(R.string.reader_settings_ui_cancel))
            }
        },
    )
}
