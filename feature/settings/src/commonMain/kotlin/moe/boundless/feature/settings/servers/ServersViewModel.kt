package moe.boundless.feature.settings.servers

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.data.servers.ServerAddress
import moe.boundless.data.servers.ServerAddressResult
import moe.boundless.data.servers.ServerAuthKind
import moe.boundless.data.servers.ServerConnectionTester
import moe.boundless.data.servers.ServerDraft
import moe.boundless.data.servers.ServerKind
import moe.boundless.data.servers.ServerRepository
import moe.boundless.data.servers.ServerTestResult
import moe.boundless.data.servers.formatFingerprint

/**
 * State holder of Settings > Sources > Servers: the saved servers, the Add Server form with its test, trusting a self signed
 * certificate, the progress switch and removing a server. A server is saved only after the test of exactly what the form holds.
 */
public class ServersViewModel internal constructor(
    private val repository: ServerRepository,
    private val tester: ServerConnectionTester,
) : ScreenViewModel<ServersUiState, ServersEvent>() {
    private val mutableState = MutableStateFlow(ServersUiState())
    override val state: StateFlow<ServersUiState> = mutableState.asStateFlow()

    private var tested: ServerTestResult.Connected? = null
    private var pinned: String? = null
    private var shown: moe.boundless.data.servers.PresentedCertificate? = null

    init {
        viewModelScope.launch {
            repository.servers.collect { list ->
                val rows =
                    list.map {
                        ServerRow(
                            id = it.id,
                            label = it.label,
                            address = it.baseUrl,
                            syncProgress = it.syncProgress,
                            usesApiKey = it.authKind == ServerAuthKind.ApiKey,
                            kind = choiceOf(it.kind),
                            canSync = it.kind.syncsProgress,
                            hasLogin = it.authKind != ServerAuthKind.None,
                        )
                    }
                mutableState.update { it.copy(isLoaded = true, servers = rows) }
            }
        }
    }

    override fun onEvent(event: ServersEvent) {
        when (event) {
            ServersEvent.AddServer -> {
                open()
            }

            is ServersEvent.ChooseKind -> {
                edit(
                    resetPin = true,
                ) { it.copy(kind = event.kind, useApiKey = event.kind != ServerKindChoice.Opds) }
            }

            ServersEvent.CancelForm -> {
                close()
            }

            is ServersEvent.EditAddress -> {
                edit(resetPin = true) { it.copy(address = event.text) }
            }

            is ServersEvent.EditLabel -> {
                editKeepingTest { it.copy(label = event.text) }
            }

            is ServersEvent.ChooseApiKey -> {
                edit { it.copy(useApiKey = event.useApiKey) }
            }

            is ServersEvent.EditUsername -> {
                edit { it.copy(username = event.text) }
            }

            is ServersEvent.EditSecret -> {
                edit { it.copy(secret = event.text) }
            }

            ServersEvent.TestConnection -> {
                test()
            }

            ServersEvent.TrustCertificate -> {
                trust()
            }

            ServersEvent.Save -> {
                save()
            }

            is ServersEvent.SetSyncProgress -> {
                viewModelScope.launch { repository.update(event.id) { it.copy(syncProgress = event.on) } }
            }

            is ServersEvent.AskRemove -> {
                mutableState.update { s -> s.copy(removing = s.servers.firstOrNull { it.id == event.id }) }
            }

            ServersEvent.DismissRemove -> {
                mutableState.update { it.copy(removing = null) }
            }

            ServersEvent.ConfirmRemove -> {
                remove()
            }

            ServersEvent.DismissError -> {
                mutableState.update { it.copy(error = null) }
            }
        }
    }

    private fun open() {
        tested = null
        pinned = null
        shown = null
        mutableState.update { it.copy(form = ServerForm(), error = null) }
    }

    private fun close() {
        tested = null
        pinned = null
        shown = null
        mutableState.update { it.copy(form = null) }
    }

    // Editing what a test covered drops the test and the certificate the reader trusted for the old address.
    private fun edit(
        resetPin: Boolean = false,
        change: (ServerForm) -> ServerForm,
    ) {
        tested = null
        if (resetPin) pinned = null
        mutableState.update { s ->
            s.form?.let { form -> s.copy(form = change(form).copy(outcome = null, certificateTrusted = pinned != null)) } ?: s
        }
    }

    private fun editKeepingTest(change: (ServerForm) -> ServerForm) {
        mutableState.update { s -> s.form?.let { s.copy(form = change(it)) } ?: s }
    }

    private fun draftOf(form: ServerForm): ServerDraft? {
        val address = ServerAddress.parse(form.address) as? ServerAddressResult.Valid ?: return null
        val authKind =
            when {
                form.kind == ServerKindChoice.Opds -> if (form.username.isBlank()) ServerAuthKind.None else ServerAuthKind.Basic
                form.useApiKey -> ServerAuthKind.ApiKey
                else -> ServerAuthKind.Basic
            }
        return ServerDraft(
            kind = kindOf(form.kind),
            baseUrl = address.baseUrl,
            label = form.label,
            authKind = authKind,
            username = form.username.trim().takeIf { authKind == ServerAuthKind.Basic },
            pinnedCertSha256 = pinned,
        )
    }

    private fun test() {
        val form = mutableState.value.form ?: return
        if (!form.canTest) return
        val draft = draftOf(form)
        if (draft == null) {
            val message = (ServerAddress.parse(form.address) as? ServerAddressResult.Invalid)?.message.orEmpty()
            mutableState.update { it.copy(form = form.copy(outcome = ServerTestOutcome.Failed(message, authRefused = false))) }
            return
        }
        mutableState.update { it.copy(form = form.copy(testing = true, outcome = null)) }
        viewModelScope.launch {
            val result = tester.test(draft, form.secret)
            if (result is ServerTestResult.Connected) tested = result
            if (result is ServerTestResult.UntrustedCertificate) shown = result.certificate
            val outcome =
                when (result) {
                    is ServerTestResult.Connected -> {
                        ServerTestOutcome.Connected(result.libraries.size, result.plainRemote, result.catalogTitle)
                    }

                    is ServerTestResult.UntrustedCertificate -> {
                        ServerTestOutcome.UntrustedCertificate(formatFingerprint(result.certificate.sha256), result.certificate.subject)
                    }

                    is ServerTestResult.Failed -> {
                        ServerTestOutcome.Failed(result.message, result.authRefused)
                    }
                }
            mutableState.update { s -> s.form?.let { s.copy(form = it.copy(testing = false, outcome = outcome)) } ?: s }
        }
    }

    private fun trust() {
        val certificate = shown ?: return
        pinned = certificate.sha256
        mutableState.update { s -> s.form?.let { s.copy(form = it.copy(certificateTrusted = true, outcome = null)) } ?: s }
        test()
    }

    private fun save() {
        val form = mutableState.value.form ?: return
        val verified = tested ?: return
        val draft = draftOf(form) ?: return
        if (!form.canSave) return
        mutableState.update { it.copy(form = form.copy(saving = true)) }
        viewModelScope.launch {
            when (val saved = repository.add(draft, form.secret, verified)) {
                is Outcome.Success -> close()
                is Outcome.Failure -> mutableState.update { s -> s.copy(form = s.form?.copy(saving = false), error = saved.error.message) }
            }
        }
    }

    private fun remove() {
        val row = mutableState.value.removing ?: return
        mutableState.update { it.copy(removing = null) }
        viewModelScope.launch { repository.remove(row.id) }
    }

    private fun kindOf(choice: ServerKindChoice): ServerKind =
        when (choice) {
            ServerKindChoice.Komga -> ServerKind.Komga
            ServerKindChoice.Kavita -> ServerKind.Kavita
            ServerKindChoice.Opds -> ServerKind.Opds
        }

    private fun choiceOf(kind: ServerKind): ServerKindChoice =
        when (kind) {
            ServerKind.Komga -> ServerKindChoice.Komga
            ServerKind.Kavita -> ServerKindChoice.Kavita
            ServerKind.Opds -> ServerKindChoice.Opds
        }
}
