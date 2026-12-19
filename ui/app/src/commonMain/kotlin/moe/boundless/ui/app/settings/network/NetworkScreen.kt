package moe.boundless.ui.app.settings.network

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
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
import moe.boundless.feature.settings.network.ConnectionTestState
import moe.boundless.feature.settings.network.NetworkEvent
import moe.boundless.feature.settings.network.NetworkUiState
import moe.boundless.feature.settings.network.security.SecurityCheckState
import moe.boundless.feature.settings.network.security.SecurityChecksEvent
import moe.boundless.feature.settings.network.security.SecurityChecksUiState
import moe.boundless.feature.settings.network.security.SecurityOutcome
import moe.boundless.feature.settings.network.security.SecurityRow
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.network_assume_online
import moe.boundless.ui.app.resources.network_assume_online_note
import moe.boundless.ui.app.resources.network_auto_open
import moe.boundless.ui.app.resources.network_auto_open_note
import moe.boundless.ui.app.resources.network_cancel
import moe.boundless.ui.app.resources.network_checks_checking
import moe.boundless.ui.app.resources.network_checks_checking_reason
import moe.boundless.ui.app.resources.network_checks_done
import moe.boundless.ui.app.resources.network_checks_empty
import moe.boundless.ui.app.resources.network_checks_failed
import moe.boundless.ui.app.resources.network_checks_failed_reason
import moe.boundless.ui.app.resources.network_checks_footer
import moe.boundless.ui.app.resources.network_checks_forget
import moe.boundless.ui.app.resources.network_checks_intro
import moe.boundless.ui.app.resources.network_checks_needs
import moe.boundless.ui.app.resources.network_checks_needs_reason
import moe.boundless.ui.app.resources.network_checks_title
import moe.boundless.ui.app.resources.network_checks_try_now
import moe.boundless.ui.app.resources.network_checks_verified
import moe.boundless.ui.app.resources.network_checks_verified_until
import moe.boundless.ui.app.resources.network_checks_verify
import moe.boundless.ui.app.resources.network_connected
import moe.boundless.ui.app.resources.network_connection
import moe.boundless.ui.app.resources.network_keep_verified
import moe.boundless.ui.app.resources.network_keep_verified_note
import moe.boundless.ui.app.resources.network_ok
import moe.boundless.ui.app.resources.network_outcome_forget_failed
import moe.boundless.ui.app.resources.network_outcome_forgotten
import moe.boundless.ui.app.resources.network_outcome_not_cleared
import moe.boundless.ui.app.resources.network_outcome_verified
import moe.boundless.ui.app.resources.network_reset
import moe.boundless.ui.app.resources.network_reset_body
import moe.boundless.ui.app.resources.network_reset_confirm
import moe.boundless.ui.app.resources.network_reset_done
import moe.boundless.ui.app.resources.network_reset_note
import moe.boundless.ui.app.resources.network_reset_title
import moe.boundless.ui.app.resources.network_security
import moe.boundless.ui.app.resources.network_security_failed
import moe.boundless.ui.app.resources.network_security_needs_many
import moe.boundless.ui.app.resources.network_security_needs_one
import moe.boundless.ui.app.resources.network_security_nothing
import moe.boundless.ui.app.resources.network_security_review
import moe.boundless.ui.app.resources.network_security_verified
import moe.boundless.ui.app.resources.network_sync
import moe.boundless.ui.app.resources.network_sync_footer
import moe.boundless.ui.app.resources.network_test
import moe.boundless.ui.app.resources.network_test_note
import moe.boundless.ui.app.resources.network_title
import moe.boundless.ui.app.resources.network_wifi_only
import moe.boundless.ui.app.resources.network_wifi_only_note
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Network page. */
public object NetworkTags {
    public const val SCREEN: String = "network_screen"
    public const val TEST: String = "network_test"
    public const val REVIEW: String = "network_checks_review"
    public const val RESET: String = "network_checks_reset"
}

/** The Network page in Mint: the connection test, Sync Only on Wi-Fi and the security checks. */
@Composable
public fun NetworkScreen(
    state: NetworkUiState,
    onEvent: (NetworkEvent) -> Unit,
    onBack: (() -> Unit)?,
    onReviewChecks: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var confirmReset by remember { mutableStateOf(false) }
    Box(modifier.testTag(NetworkTags.SCREEN)) {
        MintSettingsPage(stringResource(Res.string.network_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            MintSection(stringResource(Res.string.network_connection))
            val testing = state.test is ConnectionTestState.Testing
            MintLineRow(stringResource(Res.string.network_test), note = stringResource(Res.string.network_test_note)) {
                if (testing) {
                    MintSpinner()
                } else {
                    MintTextAction(
                        stringResource(Res.string.network_test),
                        { onEvent(NetworkEvent.RunTest) },
                        Modifier.testTag(NetworkTags.TEST),
                        tone = MintTone.Accent,
                    )
                }
            }
            when (val test = state.test) {
                is ConnectionTestState.Connected -> {
                    MintBody(stringResource(Res.string.network_connected, test.millis), color = MintColors.Bone)
                }

                is ConnectionTestState.Failed -> {
                    MintBody(test.message, color = MintColors.Error)
                }

                else -> {}
            }

            val desktop = LocalMintDesktop.current
            MintSection(stringResource(Res.string.network_sync))
            if (!desktop) {
                MintToggleRow(
                    stringResource(Res.string.network_wifi_only),
                    state.syncWifiOnly,
                    { onEvent(NetworkEvent.SetSyncWifiOnly(it)) },
                    note = stringResource(Res.string.network_wifi_only_note),
                )
            }
            MintToggleRow(
                stringResource(Res.string.network_assume_online),
                state.assumeOnline,
                { onEvent(NetworkEvent.SetAssumeOnline(it)) },
                note = stringResource(Res.string.network_assume_online_note),
            )
            if (!desktop) MintBody(stringResource(Res.string.network_sync_footer), color = MintColors.Dim)

            MintSection(stringResource(Res.string.network_security))
            MintActionRow(
                stringResource(Res.string.network_security_review),
                onReviewChecks,
                Modifier.testTag(NetworkTags.REVIEW),
                trailing = "→",
                note = securitySummary(state),
            )
            MintToggleRow(
                stringResource(Res.string.network_auto_open),
                state.autoOpenSecurityChecks,
                { onEvent(NetworkEvent.SetAutoOpenSecurityChecks(it)) },
                note = stringResource(Res.string.network_auto_open_note),
            )
            MintToggleRow(
                stringResource(Res.string.network_keep_verified),
                state.keepSitesVerified,
                { onEvent(NetworkEvent.SetKeepSitesVerified(it)) },
                note = stringResource(Res.string.network_keep_verified_note),
            )
            MintActionRow(
                stringResource(Res.string.network_reset),
                { confirmReset = true },
                Modifier.testTag(NetworkTags.RESET),
                note = stringResource(Res.string.network_reset_note),
            )
        }
        if (confirmReset) {
            MintDialog(
                stringResource(Res.string.network_reset_title),
                { confirmReset = false },
                message = stringResource(Res.string.network_reset_body),
                animate = animate,
            ) {
                MintTextAction(stringResource(Res.string.network_cancel), { confirmReset = false }, tone = MintTone.Dim)
                MintTextAction(
                    stringResource(Res.string.network_reset_confirm),
                    {
                        confirmReset = false
                        onEvent(NetworkEvent.ResetSecurityMemory)
                    },
                    tone = MintTone.Error,
                )
            }
        }
        if (state.securityMemoryReset) {
            MintDialog(
                stringResource(Res.string.network_reset_done),
                { onEvent(NetworkEvent.SecurityMemoryResetShown) },
                animate = animate,
            ) {
                MintTextAction(
                    stringResource(Res.string.network_ok),
                    { onEvent(NetworkEvent.SecurityMemoryResetShown) },
                    tone = MintTone.Accent,
                )
            }
        }
    }
}

@Composable
private fun securitySummary(state: NetworkUiState): String {
    val parts = mutableListOf<String>()
    if (state.securityVerified > 0) parts += stringResource(Res.string.network_security_verified, state.securityVerified)
    if (state.securityNeedsYou == 1) {
        parts += stringResource(Res.string.network_security_needs_one)
    } else if (state.securityNeedsYou > 1) {
        parts += stringResource(Res.string.network_security_needs_many, state.securityNeedsYou)
    }
    if (state.securityFailed > 0) parts += stringResource(Res.string.network_security_failed, state.securityFailed)
    return if (parts.isEmpty()) stringResource(Res.string.network_security_nothing) else parts.joinToString(", ")
}

/** The Security Checks sheet of the Network page: what each site stands at, and the browser the reader opens to finish a check. */
@Composable
public fun SecurityChecksSheet(
    state: SecurityChecksUiState,
    onEvent: (SecurityChecksEvent) -> Unit,
    onDismiss: () -> Unit,
    time: (Long) -> String,
    animate: Boolean = true,
) {
    MintSheet(
        onDismiss,
        title = stringResource(Res.string.network_checks_title),
        doneLabel = stringResource(Res.string.network_checks_done),
        animate = animate,
    ) {
        if (!state.isLoaded) {
            Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
            return@MintSheet
        }
        MintBody(stringResource(Res.string.network_checks_intro), Modifier.padding(top = 12.dp), MintColors.Dim)
        state.outcome?.let {
            MintBody(
                stringResource(
                    when (it) {
                        SecurityOutcome.Verified -> Res.string.network_outcome_verified
                        SecurityOutcome.NotCleared -> Res.string.network_outcome_not_cleared
                        SecurityOutcome.Forgotten -> Res.string.network_outcome_forgotten
                        SecurityOutcome.ForgetFailed -> Res.string.network_outcome_forget_failed
                    },
                ),
                Modifier.padding(top = 6.dp).testTag("network_checks_outcome"),
                MintColors.Bone,
            )
        }
        if (state.rows.isEmpty()) MintBody(stringResource(Res.string.network_checks_empty), Modifier.padding(top = 6.dp), MintColors.Dim)
        CheckGroup(stringResource(Res.string.network_checks_needs), state.needsYou, state, onEvent) {
            stringResource(Res.string.network_checks_needs_reason)
        }
        CheckGroup(stringResource(Res.string.network_checks_checking), state.checking, state, onEvent) {
            stringResource(Res.string.network_checks_checking_reason)
        }
        CheckGroup(stringResource(Res.string.network_checks_failed), state.failed, state, onEvent) {
            stringResource(Res.string.network_checks_failed_reason, it.untilEpochMillis?.let(time).orEmpty())
        }
        CheckGroup(stringResource(Res.string.network_checks_verified), state.verified, state, onEvent) {
            stringResource(Res.string.network_checks_verified_until, it.untilEpochMillis?.let(time).orEmpty())
        }
        MintBody(stringResource(Res.string.network_checks_footer), Modifier.padding(top = 14.dp), MintColors.Dim)
    }
}

@Composable
private fun CheckGroup(
    title: String,
    rows: List<SecurityRow>,
    state: SecurityChecksUiState,
    onEvent: (SecurityChecksEvent) -> Unit,
    reason: @Composable (SecurityRow) -> String,
) {
    if (rows.isEmpty()) return
    MintSection(title)
    for (row in rows) {
        MintLineRow(row.host, Modifier.testTag("network_checks_row_${row.host}"), note = reason(row)) {
            when (row.state) {
                SecurityCheckState.NeedsYou, SecurityCheckState.Failed -> {
                    if (state.verifying == row.origin) {
                        MintSpinner()
                    } else {
                        MintTextAction(
                            stringResource(
                                if (row.state ==
                                    SecurityCheckState.NeedsYou
                                ) {
                                    Res.string.network_checks_verify
                                } else {
                                    Res.string.network_checks_try_now
                                },
                            ),
                            { onEvent(SecurityChecksEvent.Verify(row.origin)) },
                            enabled = state.verifying == null,
                            tone = MintTone.Accent,
                        )
                    }
                }

                SecurityCheckState.Verified -> {
                    MintTextAction(
                        stringResource(Res.string.network_checks_forget),
                        { onEvent(SecurityChecksEvent.Forget(row.origin)) },
                        tone = MintTone.Dim,
                    )
                }

                SecurityCheckState.Checking -> {
                    MintSpinner()
                }
            }
        }
    }
}
