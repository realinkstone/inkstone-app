package moe.boundless.desktop.ui.network

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.rememberScopedHolder
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.settings.network.security.SecurityCheckState
import moe.boundless.feature.settings.network.security.SecurityChecksEvent
import moe.boundless.feature.settings.network.security.SecurityChecksUiState
import moe.boundless.feature.settings.network.security.SecurityChecksViewModel
import moe.boundless.feature.settings.network.security.SecurityRow
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import java.text.DateFormat
import java.util.Date

private const val OUTCOME_MILLIS = 4_000L

/**
 * The Security Checks sheet of the Network page: what each site stands at. Windows has no browser yet to finish a check in
 * ([canVerify] false), so a site that needs one says so and its button is off; a saved check can still be forgotten.
 */
@Composable
internal fun SecurityChecksSheet(
    canVerify: Boolean,
    onDismiss: () -> Unit,
) {
    val holder = rememberScopedHolder<SecurityChecksViewModel>(key = "security-checks")
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: SecurityChecksEvent -> holder.onEvent(event) } }
    SecurityChecksContent(state, send, canVerify, onDismiss)
}

/** The Security Checks sheet for a given [state], without a state holder. */
@Composable
internal fun SecurityChecksContent(
    state: SecurityChecksUiState,
    send: (SecurityChecksEvent) -> Unit,
    canVerify: Boolean,
    onDismiss: () -> Unit,
) {
    val sendNow by rememberUpdatedState(send)
    LaunchedEffect(state.outcome) {
        if (state.outcome == null) return@LaunchedEffect
        delay(OUTCOME_MILLIS)
        sendNow(SecurityChecksEvent.OutcomeShown)
    }
    MintHost {
        MintSheet(onDismiss = onDismiss, title = NetworkText.CHECKS_TITLE, animate = !LocalReduceMotion.current) {
            MintBody(NetworkText.CHECKS_INTRO)
            state.outcome?.let { MintBody(NetworkText.outcome(it), color = LocalMintAccent.current) }
            if (!canVerify) MintBody(NetworkText.NO_BROWSER, color = MintColors.Dim)
            if (state.rows.isEmpty()) MintBody(NetworkText.NOTHING, color = MintColors.Dim)
            Group(NetworkText.CHECKS_NEEDS, state.needsYou, state, canVerify, send) { NetworkText.NEEDS_REASON }
            Group(NetworkText.CHECKS_CHECKING, state.checking, state, canVerify, send) { NetworkText.CHECKING_REASON }
            Group(NetworkText.CHECKS_FAILED, state.failed, state, canVerify, send) { NetworkText.failedReason(timeOf(it.untilEpochMillis)) }
            Group(NetworkText.CHECKS_VERIFIED, state.verified, state, canVerify, send) {
                NetworkText.verifiedUntil(timeOf(it.untilEpochMillis))
            }
            Spacer(Modifier.height(18.dp))
            MintBody(NetworkText.CHECKS_FOOTER, color = MintColors.Dim)
        }
    }
}

@Composable
private fun Group(
    title: String,
    rows: List<SecurityRow>,
    state: SecurityChecksUiState,
    canVerify: Boolean,
    send: (SecurityChecksEvent) -> Unit,
    subtitle: (SecurityRow) -> String,
) {
    if (rows.isEmpty()) return
    MintSection(title)
    for (row in rows) {
        key(row.origin) {
            MintLineRow(row.host, note = subtitle(row)) { RowAction(row, state, canVerify, send) }
        }
    }
}

@Composable
private fun RowAction(
    row: SecurityRow,
    state: SecurityChecksUiState,
    canVerify: Boolean,
    send: (SecurityChecksEvent) -> Unit,
) {
    val busy = state.verifying != null
    when (row.state) {
        SecurityCheckState.NeedsYou, SecurityCheckState.Failed -> {
            if (state.verifying == row.origin) {
                MintSpinner()
            } else {
                MintTextAction(
                    if (row.state == SecurityCheckState.NeedsYou) NetworkText.VERIFY else NetworkText.TRY_NOW,
                    { send(SecurityChecksEvent.Verify(row.origin)) },
                    tone = MintTone.Accent,
                    enabled = canVerify && !busy,
                )
            }
        }

        SecurityCheckState.Verified -> {
            MintTextAction(NetworkText.FORGET, { send(SecurityChecksEvent.Forget(row.origin)) }, tone = MintTone.Dim)
        }

        SecurityCheckState.Checking -> {
            MintSpinner()
        }
    }
}

private fun timeOf(epochMillis: Long?): String =
    epochMillis?.let { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it)) }.orEmpty()
