package moe.boundless.feature.sources.settings

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SettingsField
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.Tracer
import moe.boundless.core.webview.NoWebViewHost
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.sources.state.SourceSettingsRepository
import moe.boundless.data.sources.webview.SourceSessions
import moe.boundless.feature.sources.home.support.FirstLoadSpan
import moe.boundless.feature.sources.home.support.launchUninterrupted
import moe.boundless.feature.sources.settings.form.SourceSettingsModel
import moe.boundless.feature.sources.settings.form.keyOrNull
import moe.boundless.feature.sources.settings.form.loginSite
import moe.boundless.feature.sources.settings.form.readMultiSelectSetting
import moe.boundless.feature.sources.settings.form.toUiState
import moe.boundless.feature.sources.settings.form.toggledSelection
import moe.boundless.feature.sources.settings.form.uniqueByKey
import moe.boundless.feature.sources.settings.form.writeMultiSelectSetting

private const val NO_LOGIN_SAVED = "No login saved."
private const val LOGIN_NOT_KEPT = "You are logged in, but the login will not survive a relaunch."

/**
 * State holder of one source's settings: the fields it declares, the switches every source has, its login and removing it.
 *
 * A write to a setting, a login, forgetting a login and a remove finish even when the reader leaves the screen, and then
 * show no message (design section 4). The state is rendered off the main thread from one model, which also keeps a saved
 * secret out of it: the model reads the stored values and the state only says whether one is set.
 */
public class SourceSettingsViewModel internal constructor(
    private val sourceId: String,
    private val installed: InstalledSourceRepository,
    private val settings: SourceSettingsRepository,
    private val installer: SourceInstaller,
    private val sessions: SourceSessions,
    private val webViewHosts: WebViewHostRegistry,
    tracer: Tracer,
    private val dispatchers: DispatcherProvider,
) : ScreenViewModel<SourceSettingsUiState, SourceSettingsEvent>() {
    private val model = MutableStateFlow(SourceSettingsModel())
    private val mutableState = MutableStateFlow(SourceSettingsUiState())
    override val state: StateFlow<SourceSettingsUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()
    private val firstLoad = FirstLoadSpan(tracer, TraceNames.SCREEN_SOURCE_SETTINGS)

    // Two quick taps on one multi select must both count, so a write reads the stored value and writes it under this lock.
    private val writes = Mutex()

    init {
        viewModelScope.launch {
            installed.installed.collect { list ->
                val source = list.firstOrNull { it.id == sourceId }
                model.update { it.copy(source = source, installedLoaded = true) }
            }
        }
        viewModelScope.launch {
            settings.observe(sourceId).collect { values -> model.update { it.copy(values = values, valuesLoaded = true) } }
        }
        followLogin()
        viewModelScope.launch {
            model.map { it.toUiState(canLogIn = webViewHosts.host !== NoWebViewHost) }.flowOn(dispatchers.default).collect { next ->
                mutableState.value = next
                if (next.phase != SettingsPhase.Loading) firstLoad.end()
            }
        }
    }

    override fun onEvent(event: SourceSettingsEvent) {
        when (event) {
            is SourceSettingsEvent.SetText -> {
                commit(event.key) { field, stored ->
                    event.value.takeIf { field is SettingsField.Text && it != stored.orEmpty() }
                }
            }

            is SourceSettingsEvent.SetToggle -> {
                commit(event.key) { field, _ -> event.checked.toString().takeIf { field is SettingsField.Toggle } }
            }

            is SourceSettingsEvent.SetSelect -> {
                commit(event.key) { field, _ -> event.value.takeIf { field is SettingsField.Select } }
            }

            is SourceSettingsEvent.ToggleMulti -> {
                commit(event.key) { field, stored ->
                    if (field is SettingsField.MultiSelect) {
                        writeMultiSelectSetting(toggledSelection(readMultiSelectSetting(stored, field.default), event.value))
                    } else {
                        null
                    }
                }
            }

            is SourceSettingsEvent.SetEnabled -> {
                viewModelScope.launch { installed.setEnabled(sourceId, event.enabled) }
            }

            is SourceSettingsEvent.SetAlwaysIncognito -> {
                viewModelScope.launch { installed.setAlwaysIncognito(sourceId, event.enabled) }
            }

            is SourceSettingsEvent.SetAllowAllHosts -> {
                viewModelScope.launch { installed.setAllowAllHosts(sourceId, event.enabled) }
            }

            is SourceSettingsEvent.SetRatingOverride -> {
                viewModelScope.launch { installed.setRatingOverride(sourceId, event.rating) }
            }

            SourceSettingsEvent.LogIn -> {
                logIn()
            }

            SourceSettingsEvent.ClearSavedLogin -> {
                clearSavedLogin()
            }

            SourceSettingsEvent.Remove -> {
                remove()
            }

            is SourceSettingsEvent.MessageShown -> {
                model.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }

            is SourceSettingsEvent.NavHandled -> {
                model.update { if (it.navRequest?.id == event.id) it.copy(navRequest = null) else it }
            }
        }
    }

    override fun onCleared() {
        firstLoad.end()
        super.onCleared()
    }

    /** Follows whether the source's website has a saved session, and follows the website if an update changes it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun followLogin() {
        viewModelScope.launch {
            model
                .map { it.source?.loginSite() }
                .distinctUntilChanged()
                .flatMapLatest { site -> if (site == null) flowOf(false) else sessions.hasSession(site) }
                .collect { loggedIn -> model.update { it.copy(loggedIn = loggedIn) } }
        }
    }

    /**
     * Writes one setting of the field with [key] through the installer, which reloads the source so its next call sees it.
     * [valueFor] gets the field and the text stored now and answers what to write, or null for nothing, which is how a text
     * that did not change, or an event that does not fit the field, causes no write and no reload. A key the source does not
     * declare is ignored.
     */
    private fun commit(
        key: String,
        valueFor: (SettingsField, String?) -> String?,
    ) {
        val field =
            model.value.source
                ?.settingsSchema
                ?.uniqueByKey()
                ?.firstOrNull { it.keyOrNull() == key } ?: return
        viewModelScope.launchUninterrupted(
            work = {
                writes.withLock {
                    val value = valueFor(field, settings.get(sourceId, key))
                    if (value == null) null else installer.setSetting(sourceId, key, value)
                }
            },
            publish = { outcome ->
                // A refused write leaves the stored value as it was, so the field shows what it had; the message says why.
                if (outcome is Outcome.Failure) showError(outcome.error.message)
            },
        )
    }

    private fun logIn() {
        val site = loginSiteIfIdle() ?: return
        if (webViewHosts.host === NoWebViewHost) return
        model.update { it.copy(accountBusy = true) }
        viewModelScope.launchUninterrupted(
            work = { sessions.logIn(site) },
            publish = { outcome ->
                val message = loginMessage(outcome)
                model.update { it.copy(accountBusy = false, message = message ?: it.message) }
            },
        )
    }

    private fun clearSavedLogin() {
        val site = loginSiteIfIdle() ?: return
        model.update { it.copy(accountBusy = true) }
        viewModelScope.launchUninterrupted(
            work = { sessions.forget(site) },
            publish = { outcome ->
                val message = (outcome as? Outcome.Failure)?.let { say(it.error.message, isError = true) }
                model.update { it.copy(accountBusy = false, message = message ?: it.message) }
            },
        )
    }

    /** The website of the account row when a login or a clear may start now: it has one, and none is running. */
    private fun loginSiteIfIdle(): String? {
        val current = model.value
        return if (current.accountBusy) null else current.source?.loginSite()
    }

    private fun remove() {
        val current = model.value
        if (current.isRemoving || current.source == null) return
        model.update { it.copy(isRemoving = true) }
        viewModelScope.launchUninterrupted(
            work = { installer.remove(sourceId) },
            publish = { outcome ->
                when (outcome) {
                    is Outcome.Success -> {
                        val close = NavRequest(ids.next(), SourceSettingsDestination.Close)
                        model.update { it.copy(isRemoving = false, removed = true, navRequest = close) }
                    }

                    is Outcome.Failure -> {
                        val message = say(outcome.error.message, isError = true)
                        model.update { it.copy(isRemoving = false, message = message) }
                    }
                }
            },
        )
    }

    /** What to tell the reader after a login: nothing when it worked, why not when it did not. */
    private fun loginMessage(outcome: Outcome<Boolean>): UserMessage? =
        when (outcome) {
            is Outcome.Success -> {
                if (outcome.value) null else say(NO_LOGIN_SAVED)
            }

            is Outcome.Failure -> {
                val error = outcome.error
                // The login works until the app closes, so it is not the failure the other kinds are.
                val text = if (error is AppError.Storage) "$LOGIN_NOT_KEPT ${error.message}" else error.message
                say(text, isError = true)
            }
        }

    private fun showError(text: String) {
        val message = say(text, isError = true)
        model.update { it.copy(message = message) }
    }

    private fun say(
        text: String,
        isError: Boolean = false,
    ): UserMessage = UserMessage(id = ids.next(), text = text, isError = isError)
}
