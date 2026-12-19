package moe.boundless.feature.settings.network

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.network.ConnectionTestResult
import moe.boundless.core.network.ConnectionTester
import moe.boundless.core.preferences.NetworkPreferences
import moe.boundless.data.sources.webview.challenge.CheckPhase
import moe.boundless.data.sources.webview.challenge.SecurityChecks

/**
 * State holder of the Network page: the Wi-Fi only and Treat This Device as Online switches, the connection test, and the Security
 * Checks group (its two switches, the summary of how many sites stand where, and Reset Security Check Memory). Without [security] the
 * summary stays empty and the reset does nothing, as in a build with no web view.
 */
public class NetworkViewModel internal constructor(
    private val preferences: NetworkPreferences,
    private val tester: ConnectionTester,
    private val security: SecurityChecks? = null,
) : ScreenViewModel<NetworkUiState, NetworkEvent>() {
    private val mutableState = MutableStateFlow(NetworkUiState())
    override val state: StateFlow<NetworkUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            preferences.settings.collect { settings ->
                mutableState.update {
                    it.copy(
                        isLoaded = true,
                        syncWifiOnly = settings.syncWifiOnly,
                        assumeOnline = settings.assumeOnline,
                        autoOpenSecurityChecks = settings.autoOpenSecurityChecks,
                        keepSitesVerified = settings.keepSitesVerified,
                    )
                }
            }
        }
        security?.let { checks ->
            viewModelScope.launch {
                checks.sites.collect { sites ->
                    mutableState.update {
                        it.copy(
                            securityVerified = sites.count { site -> site.phase == CheckPhase.Verified },
                            securityNeedsYou = sites.count { site -> site.phase == CheckPhase.NeedsYou },
                            securityFailed = sites.count { site -> site.phase == CheckPhase.Failed },
                        )
                    }
                }
            }
        }
    }

    override fun onEvent(event: NetworkEvent) {
        when (event) {
            is NetworkEvent.SetSyncWifiOnly -> {
                viewModelScope.launch { preferences.update { it.copy(syncWifiOnly = event.on) } }
            }

            is NetworkEvent.SetAssumeOnline -> {
                viewModelScope.launch { preferences.update { it.copy(assumeOnline = event.on) } }
            }

            is NetworkEvent.SetAutoOpenSecurityChecks -> {
                viewModelScope.launch { preferences.update { it.copy(autoOpenSecurityChecks = event.on) } }
            }

            is NetworkEvent.SetKeepSitesVerified -> {
                viewModelScope.launch { preferences.update { it.copy(keepSitesVerified = event.on) } }
            }

            NetworkEvent.ResetSecurityMemory -> {
                viewModelScope.launch {
                    security?.resetMemory()
                    mutableState.update { it.copy(securityMemoryReset = true) }
                }
            }

            NetworkEvent.SecurityMemoryResetShown -> {
                mutableState.update { it.copy(securityMemoryReset = false) }
            }

            NetworkEvent.RunTest -> {
                runTest()
            }
        }
    }

    private fun runTest() {
        if (!mutableState.value.canTest) return
        mutableState.update { it.copy(test = ConnectionTestState.Testing) }
        viewModelScope.launch {
            val result = tester.test()
            mutableState.update {
                it.copy(
                    test =
                        when (result) {
                            is ConnectionTestResult.Connected -> ConnectionTestState.Connected(result.millis)
                            is ConnectionTestResult.Failed -> ConnectionTestState.Failed(result.message)
                        },
                )
            }
        }
    }
}
