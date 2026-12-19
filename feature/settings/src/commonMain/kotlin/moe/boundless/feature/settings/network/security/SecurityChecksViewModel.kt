package moe.boundless.feature.settings.network.security

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.data.sources.webview.challenge.CheckPhase
import moe.boundless.data.sources.webview.challenge.SecurityChecks
import moe.boundless.data.sources.webview.challenge.SiteCheck

/** State holder of the Security Checks sheet: what each site's check stands at, and the browser the reader opens to finish one. */
public class SecurityChecksViewModel internal constructor(
    private val checks: SecurityChecks,
) : ScreenViewModel<SecurityChecksUiState, SecurityChecksEvent>() {
    private val mutableState = MutableStateFlow(SecurityChecksUiState())
    override val state: StateFlow<SecurityChecksUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            checks.sites.collect { sites -> mutableState.update { it.copy(isLoaded = true, rows = sites.map(::rowOf)) } }
        }
    }

    override fun onEvent(event: SecurityChecksEvent) {
        when (event) {
            is SecurityChecksEvent.Verify -> verify(event.origin)
            is SecurityChecksEvent.Forget -> forget(event.origin)
            SecurityChecksEvent.OutcomeShown -> mutableState.update { it.copy(outcome = null) }
        }
    }

    private fun verify(origin: String) {
        if (mutableState.value.verifying != null) return
        mutableState.update { it.copy(verifying = origin, outcome = null) }
        viewModelScope.launch {
            val cleared = checks.verify(origin)
            mutableState.update {
                it.copy(verifying = null, outcome = if (cleared) SecurityOutcome.Verified else SecurityOutcome.NotCleared)
            }
        }
    }

    private fun forget(origin: String) {
        viewModelScope.launch {
            val forgotten = checks.forget(origin) is Outcome.Success
            mutableState.update { it.copy(outcome = if (forgotten) SecurityOutcome.Forgotten else SecurityOutcome.ForgetFailed) }
        }
    }

    private fun rowOf(site: SiteCheck) =
        SecurityRow(
            origin = site.origin,
            host = site.host,
            state =
                when (site.phase) {
                    CheckPhase.Checking -> SecurityCheckState.Checking
                    CheckPhase.NeedsYou -> SecurityCheckState.NeedsYou
                    CheckPhase.Failed -> SecurityCheckState.Failed
                    CheckPhase.Verified -> SecurityCheckState.Verified
                },
            untilEpochMillis = site.untilEpochMillis,
        )
}
