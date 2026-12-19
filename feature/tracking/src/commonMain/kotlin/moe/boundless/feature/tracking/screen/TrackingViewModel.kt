package moe.boundless.feature.tracking.screen

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.tracking.TrackAutomationSettings
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.preferences.TrackAutomationPreferences
import moe.boundless.data.tracking.TrackerCallbackInbox
import moe.boundless.data.tracking.TrackerRegistry
import moe.boundless.data.tracking.TrackerSignInMethod
import moe.boundless.data.tracking.TrackingService
import moe.boundless.data.tracking.TrackingState
import moe.boundless.feature.tracking.TrackAutomation

/**
 * State holder of the Tracking page: the seven trackers and whether each is connected, with sign in through the browser or a
 * password, and sign out. Tracking lives on the Boundless account, so a signed out reader is sent to the Account page instead.
 */
public class TrackingViewModel internal constructor(
    private val service: TrackingService,
    private val registry: TrackerRegistry,
    inbox: TrackerCallbackInbox,
    private val dispatchers: DispatcherProvider,
    private val automation: TrackAutomation? = null,
    private val preferences: TrackAutomationPreferences? = null,
) : ScreenViewModel<TrackingUiState, TrackingEvent>() {
    private val mutableState = MutableStateFlow(TrackingUiState())
    override val state: StateFlow<TrackingUiState> = mutableState.asStateFlow()
    private val ids = IdSequence()

    init {
        viewModelScope.launch(dispatchers.default) {
            service.load()
            service.state.collect { tracking -> mutableState.update { it.merge(tracking) } }
        }
        preferences?.let { saved ->
            viewModelScope.launch(dispatchers.default) {
                saved.settings.collect { settings ->
                    mutableState.update { it.copy(automation = settings) }
                }
            }
        }
        automation?.let { runner ->
            viewModelScope.launch(dispatchers.default) {
                runner.running.collect { on ->
                    mutableState.update { it.copy(automationRunning = on) }
                }
            }
            viewModelScope.launch(dispatchers.default) {
                runner.last.collect { last ->
                    mutableState.update { it.copy(automationReport = last) }
                }
            }
        }
        viewModelScope.launch(dispatchers.default) {
            inbox.outcomes.collect { outcome ->
                val name = outcome.tracker.displayName
                tell(outcome.error ?: "Connected to $name.")
                inbox.consumed(outcome)
            }
        }
    }

    override fun onEvent(event: TrackingEvent) {
        when (event) {
            is TrackingEvent.Connect -> {
                connect(event.tracker)
            }

            is TrackingEvent.SubmitCredentials -> {
                submit(event)
            }

            TrackingEvent.DismissCredentials -> {
                mutableState.update {
                    if (it.credentials?.busy ==
                        true
                    ) {
                        it
                    } else {
                        it.copy(credentials = null)
                    }
                }
            }

            is TrackingEvent.AskDisconnect -> {
                mutableState.update { it.copy(pendingDisconnect = event.tracker) }
            }

            TrackingEvent.DismissDisconnect -> {
                mutableState.update { it.copy(pendingDisconnect = null) }
            }

            TrackingEvent.ConfirmDisconnect -> {
                disconnect()
            }

            TrackingEvent.CancelConnecting -> {
                service.cancelConnecting()
            }

            TrackingEvent.Retry -> {
                viewModelScope.launch(dispatchers.default) { service.load() }
            }

            TrackingEvent.OpenAccount -> {
                navigate(TrackingDestination.OpenAccount)
            }

            is TrackingEvent.SetAutoLink -> {
                change { it.withAutoLink(event.tracker, event.enabled) }
            }

            is TrackingEvent.SetAutoStatus -> {
                change { it.withAutoStatus(event.tracker, event.enabled) }
            }

            is TrackingEvent.SetDropAfter -> {
                change { it.copy(dropAfterDays = TrackAutomationSettings.clampDrop(event.days)) }
            }

            TrackingEvent.RunAutomation -> {
                val runner = automation ?: return
                if (mutableState.value.automationRunning) return
                viewModelScope.launch(dispatchers.default) { runner.run() }
            }

            is TrackingEvent.OpenLibrary -> {
                navigate(TrackingDestination.OpenLibrary(event.tracker))
            }

            is TrackingEvent.MessageShown -> {
                mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }

            is TrackingEvent.NavHandled -> {
                mutableState.update { if (it.navRequest?.id == event.id) it.copy(navRequest = null) else it }
            }
        }
    }

    private fun change(edit: (TrackAutomationSettings) -> TrackAutomationSettings) {
        val saved = preferences ?: return
        viewModelScope.launch(dispatchers.default) { saved.update(edit) }
    }

    private fun connect(tracker: TrackerId) {
        if (registry.of(tracker).signIn == TrackerSignInMethod.Credentials) {
            if (!mutableState.value.signedIn) return tell(NEEDS_ACCOUNT)
            mutableState.update { it.copy(credentials = CredentialsRequest(tracker)) }
            return
        }
        viewModelScope.launch(dispatchers.default) {
            when (val begun = service.begin(tracker)) {
                is Outcome.Failure -> tell(begun.error.message)
                is Outcome.Success -> navigate(TrackingDestination.OpenBrowser(begun.value.url))
            }
        }
    }

    private fun submit(event: TrackingEvent.SubmitCredentials) {
        val request = mutableState.value.credentials ?: return
        if (request.busy) return
        if (event.identifier.isBlank() || event.password.isEmpty()) {
            mutableState.update { it.copy(credentials = request.copy(error = "Enter your email or username and your password.")) }
            return
        }
        mutableState.update { it.copy(credentials = request.copy(busy = true, error = null)) }
        viewModelScope.launch(dispatchers.default) {
            when (val done = service.login(request.tracker, event.identifier, event.password)) {
                is Outcome.Failure -> {
                    mutableState.update { it.copy(credentials = request.copy(busy = false, error = done.error.message)) }
                }

                is Outcome.Success -> {
                    mutableState.update { it.copy(credentials = null) }
                    tell("Connected to ${request.tracker.displayName}.")
                }
            }
        }
    }

    private fun disconnect() {
        val tracker = mutableState.value.pendingDisconnect ?: return
        mutableState.update { it.copy(pendingDisconnect = null) }
        viewModelScope.launch(dispatchers.default) {
            when (val done = service.disconnect(tracker)) {
                is Outcome.Failure -> tell(done.error.message)
                is Outcome.Success -> tell("Signed out of ${tracker.displayName}.")
            }
        }
    }

    private fun navigate(destination: TrackingDestination) {
        mutableState.update { it.copy(navRequest = NavRequest(ids.next(), destination)) }
    }

    private fun tell(text: String) {
        mutableState.update { it.copy(message = UserMessage(ids.next(), text)) }
    }

    private fun TrackingUiState.merge(tracking: TrackingState): TrackingUiState =
        copy(
            isLoaded = tracking.loaded || !tracking.signedIn,
            signedIn = tracking.signedIn,
            loadFailed = tracking.loadFailed,
            rows =
                TrackerId.entries.map { tracker ->
                    val connection = tracking.connections[tracker]
                    TrackerRow(
                        tracker = tracker,
                        status =
                            when {
                                tracking.connecting == tracker -> TrackerRowStatus.Connecting
                                connection == null -> TrackerRowStatus.Disconnected
                                connection.needsReauth -> TrackerRowStatus.NeedsReconnect
                                else -> TrackerRowStatus.Connected
                            },
                        username = connection?.username,
                        usesPassword = registry.of(tracker).signIn == TrackerSignInMethod.Credentials,
                        canList = registry.of(tracker).hasLibraryList,
                    )
                },
        )

    private companion object {
        const val NEEDS_ACCOUNT = "Sign in to your Boundless account to connect a tracker."
    }
}
