package moe.boundless.kmp.appupdate

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.updates.AppUpdatesEvent
import moe.boundless.feature.settings.updates.AppUpdatesViewModel
import moe.boundless.feature.settings.updates.UpdateOutcome
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.components.AppSpinner
import moe.boundless.kmp.ui.panel.PanelAlertDialog
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.panel
import org.koin.compose.viewmodel.koinViewModel
import moe.boundless.kmp.ui.panel.SettingsRow as PanelSettingsRow

/**
 * About, Check for Updates (the Flutter `CheckForUpdatesRow`): asks GitHub for the newest release and answers in a dialog, with the
 * update one tap away when there is a newer one (see [AppInstaller]). A release found earlier shows as the row's value.
 */
@Composable
internal fun CheckForUpdatesRow() {
    val viewModel = koinViewModel<AppUpdatesViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val progress by AppInstaller.state.collectAsStateWithLifecycle()
    val theme = MaterialTheme.panel
    val checking = stringResource(R.string.updates_row_checking)
    val trailing: (@Composable () -> Unit)? =
        when {
            state.checking -> {
                ({ AppSpinner(modifier = Modifier.semantics { contentDescription = checking }.size(18.dp), strokeWidth = 2.dp) })
            }

            progress is UpdateProgress.Downloading -> {
                (
                    {
                        Text(
                            stringResource(R.string.updates_banner_downloading, (progress as UpdateProgress.Downloading).percent),
                            color = theme.accent.tint,
                        )
                    }
                )
            }

            state.available != null -> {
                ({ Text(stringResource(R.string.updates_row_available, state.available?.version.orEmpty()), color = theme.accent.tint) })
            }

            else -> {
                null
            }
        }
    PanelSettingsRow(
        label = stringResource(R.string.updates_row),
        modifier = Modifier.tag(UpdateTags.ROW),
        icon = Icons.Outlined.SystemUpdate,
        subtitle = stringResource(R.string.updates_row_summary),
        trailing = trailing,
        onClick = if (state.checking) null else ({ viewModel.onEvent(AppUpdatesEvent.CheckNow(appVersionName(context))) }),
        isLast = false,
    )
    val outcome = state.outcome
    if (outcome != null) {
        val close = { viewModel.onEvent(AppUpdatesEvent.OutcomeShown) }
        PanelAlertDialog(
            onDismissRequest = close,
            modifier = Modifier.tag(UpdateTags.DIALOG),
            title = {
                Text(
                    stringResource(
                        if (outcome is UpdateOutcome.Available) R.string.updates_dialog_available_title else R.string.updates_row,
                    ),
                )
            },
            text = {
                Text(
                    when (outcome) {
                        is UpdateOutcome.Available -> stringResource(R.string.updates_dialog_available_body, outcome.update.version)
                        UpdateOutcome.UpToDate -> stringResource(R.string.updates_dialog_up_to_date)
                        UpdateOutcome.Failed -> stringResource(R.string.updates_dialog_failed)
                    },
                )
            },
            confirmButton = {
                if (outcome is UpdateOutcome.Available) {
                    TextButton(onClick = {
                        AppInstaller.start(context, outcome.update)
                        close()
                    }) { Text(stringResource(R.string.updates_dialog_view)) }
                } else {
                    TextButton(onClick = close) { Text(stringResource(R.string.updates_dialog_ok)) }
                }
            },
            dismissButton = {
                if (outcome is UpdateOutcome.Available) TextButton(onClick = close) { Text(stringResource(R.string.updates_dialog_later)) }
            },
        )
    }
}
