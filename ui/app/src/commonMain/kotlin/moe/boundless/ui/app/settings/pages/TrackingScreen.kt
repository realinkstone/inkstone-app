package moe.boundless.ui.app.settings.pages

import androidx.compose.foundation.layout.Box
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
import moe.boundless.core.model.tracking.TrackAutomationSettings
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.feature.tracking.screen.CredentialsRequest
import moe.boundless.feature.tracking.screen.TrackerRow
import moe.boundless.feature.tracking.screen.TrackerRowStatus
import moe.boundless.feature.tracking.screen.TrackingDestination
import moe.boundless.feature.tracking.screen.TrackingEvent
import moe.boundless.feature.tracking.screen.TrackingUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.tracking_account_action
import moe.boundless.ui.app.resources.tracking_account_body
import moe.boundless.ui.app.resources.tracking_account_title
import moe.boundless.ui.app.resources.tracking_auto_link
import moe.boundless.ui.app.resources.tracking_auto_link_note
import moe.boundless.ui.app.resources.tracking_auto_status
import moe.boundless.ui.app.resources.tracking_auto_status_note
import moe.boundless.ui.app.resources.tracking_automation_note
import moe.boundless.ui.app.resources.tracking_automation_title
import moe.boundless.ui.app.resources.tracking_cancel
import moe.boundless.ui.app.resources.tracking_check_now
import moe.boundless.ui.app.resources.tracking_check_now_note
import moe.boundless.ui.app.resources.tracking_checking
import moe.boundless.ui.app.resources.tracking_connected
import moe.boundless.ui.app.resources.tracking_connected_as
import moe.boundless.ui.app.resources.tracking_connecting
import moe.boundless.ui.app.resources.tracking_credentials_title
import moe.boundless.ui.app.resources.tracking_detail
import moe.boundless.ui.app.resources.tracking_disconnect_body
import moe.boundless.ui.app.resources.tracking_disconnect_title
import moe.boundless.ui.app.resources.tracking_drop_after
import moe.boundless.ui.app.resources.tracking_drop_days
import moe.boundless.ui.app.resources.tracking_drop_never
import moe.boundless.ui.app.resources.tracking_identifier
import moe.boundless.ui.app.resources.tracking_intro
import moe.boundless.ui.app.resources.tracking_last_check
import moe.boundless.ui.app.resources.tracking_library_row
import moe.boundless.ui.app.resources.tracking_library_row_note
import moe.boundless.ui.app.resources.tracking_load_failed
import moe.boundless.ui.app.resources.tracking_password
import moe.boundless.ui.app.resources.tracking_reconnect
import moe.boundless.ui.app.resources.tracking_reconnect_needed
import moe.boundless.ui.app.resources.tracking_retry
import moe.boundless.ui.app.resources.tracking_services
import moe.boundless.ui.app.resources.tracking_sign_in
import moe.boundless.ui.app.resources.tracking_sign_out
import moe.boundless.ui.app.resources.tracking_title
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintLineRow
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
 * The Tracking page in Mint: which trackers are connected, signing in and out, and the automation. [openUrl] opens the browser for a
 * tracker that signs in there, [openAccount] goes to Account Sync and [openLibrary] to the Tracker Library of a tracker.
 */
@Composable
public fun TrackingScreen(
    state: TrackingUiState,
    onEvent: (TrackingEvent) -> Unit,
    openUrl: (String) -> Unit,
    openAccount: () -> Unit,
    openLibrary: (TrackerId) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    val nav = state.navRequest
    LaunchedEffect(nav?.id) {
        if (nav != null) {
            when (val destination = nav.destination) {
                is TrackingDestination.OpenBrowser -> openUrl(destination.url)
                TrackingDestination.OpenAccount -> openAccount()
                is TrackingDestination.OpenLibrary -> openLibrary(destination.tracker)
            }
            onEvent(TrackingEvent.NavHandled(nav.id))
        }
    }
    Box(modifier.fillMaxSize().testTag("tracking_list")) {
        MintSettingsPage(stringResource(Res.string.tracking_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
            } else {
                Form(state, onEvent)
            }
        }
        MintToast(
            state.message?.id,
            state.message?.text,
            { state.message?.let { onEvent(TrackingEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
    state.credentials?.let { CredentialsSheet(it, onEvent, animate) }
    state.pendingDisconnect?.let { tracker ->
        val dismiss = { onEvent(TrackingEvent.DismissDisconnect) }
        MintDialog(
            stringResource(Res.string.tracking_disconnect_title, tracker.displayName),
            dismiss,
            message = stringResource(Res.string.tracking_disconnect_body, tracker.displayName),
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.tracking_cancel), dismiss)
            MintTextAction(
                stringResource(Res.string.tracking_sign_out),
                { onEvent(TrackingEvent.ConfirmDisconnect) },
                Modifier.testTag("tracking_confirm_sign_out"),
                tone = MintTone.Error,
            )
        }
    }
}

@Composable
private fun Form(
    state: TrackingUiState,
    onEvent: (TrackingEvent) -> Unit,
) {
    if (!state.signedIn) {
        MintSection(stringResource(Res.string.tracking_account_title))
        MintActionRow(
            stringResource(Res.string.tracking_account_action),
            { onEvent(TrackingEvent.OpenAccount) },
            Modifier.testTag("tracking_account"),
        )
        MintBody(stringResource(Res.string.tracking_account_body), color = MintColors.Dim)
        return
    }
    if (state.loadFailed) {
        MintActionRow(stringResource(Res.string.tracking_retry), { onEvent(TrackingEvent.Retry) }, Modifier.testTag("tracking_retry"))
        MintBody(stringResource(Res.string.tracking_load_failed), color = MintColors.Dim)
    }
    MintSection(stringResource(Res.string.tracking_services))
    for (row in state.rows) TrackerItem(row, onEvent)
    MintBody(stringResource(Res.string.tracking_intro), Modifier.padding(top = 6.dp), color = MintColors.Dim)

    val connected = state.rows.filter { it.status == TrackerRowStatus.Connected }
    for (row in connected) Options(row.tracker, state.automation, onEvent)
    if (connected.isNotEmpty()) Rules(state, onEvent)
}

@Composable
private fun TrackerItem(
    row: TrackerRow,
    onEvent: (TrackingEvent) -> Unit,
) {
    val name = row.tracker.displayName
    val note =
        when (row.status) {
            TrackerRowStatus.Connecting -> {
                stringResource(Res.string.tracking_connecting)
            }

            TrackerRowStatus.Disconnected -> {
                stringResource(Res.string.tracking_detail, name)
            }

            TrackerRowStatus.NeedsReconnect -> {
                stringResource(Res.string.tracking_reconnect_needed)
            }

            TrackerRowStatus.Connected -> {
                row.username?.let { stringResource(Res.string.tracking_connected_as, it) } ?: stringResource(Res.string.tracking_connected)
            }
        }
    MintLineRow(name, Modifier.testTag("tracking_row_${row.tracker.storedName}"), note = note) {
        when (row.status) {
            TrackerRowStatus.Disconnected -> {
                MintTextAction(
                    stringResource(Res.string.tracking_sign_in),
                    { onEvent(TrackingEvent.Connect(row.tracker)) },
                    tone = MintTone.Accent,
                )
            }

            TrackerRowStatus.Connecting -> {
                MintTextAction(stringResource(Res.string.tracking_cancel), { onEvent(TrackingEvent.CancelConnecting) })
            }

            TrackerRowStatus.NeedsReconnect -> {
                MintTextAction(
                    stringResource(Res.string.tracking_reconnect),
                    { onEvent(TrackingEvent.Connect(row.tracker)) },
                    tone = MintTone.Accent,
                )
                MintTextAction(
                    stringResource(Res.string.tracking_sign_out),
                    { onEvent(TrackingEvent.AskDisconnect(row.tracker)) },
                    tone = MintTone.Error,
                )
            }

            TrackerRowStatus.Connected -> {
                MintTextAction(
                    stringResource(Res.string.tracking_sign_out),
                    { onEvent(TrackingEvent.AskDisconnect(row.tracker)) },
                    tone = MintTone.Error,
                )
            }
        }
    }
}

@Composable
private fun Options(
    tracker: TrackerId,
    automation: TrackAutomationSettings,
    onEvent: (TrackingEvent) -> Unit,
) {
    val name = tracker.storedName
    MintSection(tracker.displayName)
    MintToggleRow(
        stringResource(Res.string.tracking_auto_link),
        automation.autoLinks(tracker),
        { onEvent(TrackingEvent.SetAutoLink(tracker, it)) },
        Modifier.testTag("tracking_auto_link_$name"),
        note = stringResource(Res.string.tracking_auto_link_note),
    )
    MintToggleRow(
        stringResource(Res.string.tracking_auto_status),
        automation.autoStatuses(tracker),
        { onEvent(TrackingEvent.SetAutoStatus(tracker, it)) },
        Modifier.testTag("tracking_auto_status_$name"),
        note = stringResource(Res.string.tracking_auto_status_note),
    )
    MintActionRow(
        stringResource(Res.string.tracking_library_row),
        { onEvent(TrackingEvent.OpenLibrary(tracker)) },
        Modifier.testTag("tracking_library_$name"),
        note = stringResource(Res.string.tracking_library_row_note),
    )
}

@Composable
private fun Rules(
    state: TrackingUiState,
    onEvent: (TrackingEvent) -> Unit,
) {
    val choices = TrackAutomationSettings.DROP_CHOICES
    val never = stringResource(Res.string.tracking_drop_never)
    val labels = choices.associateWith { if (it == 0) never else stringResource(Res.string.tracking_drop_days, it) }
    val report = state.automationReport
    MintSection(stringResource(Res.string.tracking_automation_title))
    MintLineRow(stringResource(Res.string.tracking_drop_after), Modifier.testTag("tracking_drop_after"))
    MintChoices(choices, state.automation.dropAfterDays, { labels.getValue(it) }, { onEvent(TrackingEvent.SetDropAfter(it)) })
    MintActionRow(
        stringResource(Res.string.tracking_check_now),
        { if (!state.automationRunning) onEvent(TrackingEvent.RunAutomation) },
        Modifier.testTag("tracking_check_now"),
        note = stringResource(if (state.automationRunning) Res.string.tracking_checking else Res.string.tracking_check_now_note),
    )
    MintBody(
        if (report != null) {
            stringResource(Res.string.tracking_last_check, report.linked, report.statusChanged, report.unmatched)
        } else {
            stringResource(Res.string.tracking_automation_note)
        },
        color = MintColors.Dim,
    )
}

@Composable
private fun CredentialsSheet(
    request: CredentialsRequest,
    onEvent: (TrackingEvent) -> Unit,
    animate: Boolean,
) {
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val dismiss = { if (!request.busy) onEvent(TrackingEvent.DismissCredentials) }
    MintSheet(
        dismiss,
        title = stringResource(Res.string.tracking_credentials_title, request.tracker.displayName),
        animate = animate,
        headerActions = {
            MintTextAction(stringResource(Res.string.tracking_cancel), dismiss, enabled = !request.busy)
            if (request.busy) {
                MintSpinner()
            } else {
                MintTextAction(
                    stringResource(Res.string.tracking_sign_in),
                    { onEvent(TrackingEvent.SubmitCredentials(identifier, password)) },
                    Modifier.testTag("tracking_credentials_submit"),
                    tone = MintTone.Accent,
                    enabled = identifier.isNotBlank() && password.isNotEmpty(),
                )
            }
        },
    ) {
        MintTextField(
            identifier,
            { if (!request.busy) identifier = it },
            Modifier.padding(top = 8.dp),
            placeholder = stringResource(Res.string.tracking_identifier),
            fieldModifier = Modifier.testTag("tracking_credentials_identifier"),
        )
        MintTextField(
            password,
            { if (!request.busy) password = it },
            Modifier.padding(top = 8.dp),
            placeholder = stringResource(Res.string.tracking_password),
            fieldModifier = Modifier.testTag("tracking_credentials_password"),
            visualTransformation = PasswordVisualTransformation(),
        )
        request.error?.let { MintBody(it, Modifier.padding(top = 8.dp), color = MintColors.ErrorInk) }
    }
}
