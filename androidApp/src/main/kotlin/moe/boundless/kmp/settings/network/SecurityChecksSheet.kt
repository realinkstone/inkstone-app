package moe.boundless.kmp.settings.network

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import moe.boundless.feature.settings.network.security.SecurityCheckState
import moe.boundless.feature.settings.network.security.SecurityChecksEvent
import moe.boundless.feature.settings.network.security.SecurityChecksUiState
import moe.boundless.feature.settings.network.security.SecurityChecksViewModel
import moe.boundless.feature.settings.network.security.SecurityOutcome
import moe.boundless.feature.settings.network.security.SecurityRow
import moe.boundless.kmp.R
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.tag
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import org.koin.compose.viewmodel.koinViewModel
import java.text.DateFormat
import java.util.Date

/** The Security Checks sheet of the Network page: what each site stands at, and the browser the reader opens to finish a check. */
@Composable
internal fun SecurityChecksSheet(onDismiss: () -> Unit) {
    val viewModel = koinViewModel<SecurityChecksViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    SecurityChecksSheetContent(state = state, onEvent = viewModel::onEvent, onDismiss = onDismiss)
}

@Composable
internal fun SecurityChecksSheetContent(
    state: SecurityChecksUiState,
    onEvent: (SecurityChecksEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    LaunchedEffect(state.outcome) {
        if (state.outcome != null) {
            delay(OUTCOME_MS)
            onEvent(SecurityChecksEvent.OutcomeShown)
        }
    }
    MintHost {
        MintSheet(
            onDismiss = onDismiss,
            modifier = Modifier.tag(NetworkTags.CHECKS_SHEET),
            title = stringResource(R.string.checks_title),
            animate = !rememberReduceMotion(),
        ) {
            MintBody(stringResource(R.string.checks_intro))
            state.outcome?.let { MintBody(outcomeText(it), Modifier.tag(NetworkTags.CHECKS_OUTCOME), LocalMintAccent.current) }
            if (state.rows.isEmpty()) MintBody(stringResource(R.string.checks_empty), color = MintColors.Dim)
            Group(R.string.checks_section_needs, state.needsYou, state, onEvent) { stringResource(R.string.checks_needs_reason) }
            Group(R.string.checks_section_checking, state.checking, state, onEvent) { stringResource(R.string.checks_checking_reason) }
            Group(R.string.checks_section_failed, state.failed, state, onEvent) { row ->
                stringResource(R.string.checks_failed_reason, row.untilEpochMillis?.let(::timeOf).orEmpty())
            }
            Group(R.string.checks_section_verified, state.verified, state, onEvent) { row ->
                stringResource(R.string.checks_verified_until, row.untilEpochMillis?.let(::timeOf).orEmpty())
            }
            Spacer(Modifier.height(18.dp))
            MintBody(stringResource(R.string.checks_footer), color = MintColors.Dim)
        }
    }
}

@Composable
private fun Group(
    title: Int,
    rows: List<SecurityRow>,
    state: SecurityChecksUiState,
    onEvent: (SecurityChecksEvent) -> Unit,
    subtitle: @Composable (SecurityRow) -> String,
) {
    if (rows.isEmpty()) return
    MintSection(stringResource(title))
    for (row in rows) {
        key(row.origin) {
            MintLineRow(row.host, Modifier.tag(NetworkTags.CHECKS_ROW_PREFIX + row.host), note = subtitle(row)) {
                RowAction(row, state, onEvent)
            }
        }
    }
}

@Composable
private fun RowAction(
    row: SecurityRow,
    state: SecurityChecksUiState,
    onEvent: (SecurityChecksEvent) -> Unit,
) {
    val busy = state.verifying != null
    when (row.state) {
        SecurityCheckState.NeedsYou, SecurityCheckState.Failed -> {
            if (state.verifying == row.origin) {
                MintSpinner()
            } else {
                MintTextAction(
                    stringResource(if (row.state == SecurityCheckState.NeedsYou) R.string.checks_verify else R.string.checks_try_now),
                    { onEvent(SecurityChecksEvent.Verify(row.origin)) },
                    tone = MintTone.Accent,
                    enabled = !busy,
                )
            }
        }

        SecurityCheckState.Verified -> {
            MintTextAction(stringResource(R.string.checks_forget), { onEvent(SecurityChecksEvent.Forget(row.origin)) }, tone = MintTone.Dim)
        }

        SecurityCheckState.Checking -> {
            MintSpinner()
        }
    }
}

@Composable
private fun outcomeText(outcome: SecurityOutcome): String =
    stringResource(
        when (outcome) {
            SecurityOutcome.Verified -> R.string.checks_outcome_verified
            SecurityOutcome.NotCleared -> R.string.checks_outcome_not_cleared
            SecurityOutcome.Forgotten -> R.string.checks_outcome_forgotten
            SecurityOutcome.ForgetFailed -> R.string.checks_outcome_forget_failed
        },
    )

private fun timeOf(epochMillis: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(epochMillis))

private const val OUTCOME_MS = 4_000L
