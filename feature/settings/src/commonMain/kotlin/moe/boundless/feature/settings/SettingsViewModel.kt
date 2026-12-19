package moe.boundless.feature.settings

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.preferences.AppPreferences
import moe.boundless.core.preferences.ContentPreferences
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.TraceSpan
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountState
import moe.boundless.data.content.AccountGate
import moe.boundless.data.sources.webview.SourceSessions

private const val LOGINS_CLEARED = "Cleared saved logins and browser data."
private const val CREATOR_ROLE = "creator"

/**
 * State holder of the Settings tab: how titles of each rating are shown, whether adult sources are offered, and the two
 * sources preferences.
 *
 * The content section shows what the reader saved and, beside it, whether a floor makes that choice moot, so a view can
 * disable a picker and say why. Clearing the saved logins finishes even when the reader leaves the screen, and then shows
 * no message (design section 4).
 */
public class SettingsViewModel internal constructor(
    private val contentPreferences: ContentPreferences,
    private val account: AccountGate,
    private val appPreferences: AppPreferences,
    private val sessions: SourceSessions,
    tracer: Tracer,
    private val accounts: AccountRepository? = null,
) : ScreenViewModel<SettingsUiState, SettingsEvent>() {
    private val mutableState = MutableStateFlow(SettingsUiState())
    override val state: StateFlow<SettingsUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()
    private var firstLoad: TraceSpan? = tracer.begin(TraceNames.SCREEN_SETTINGS)

    init {
        accounts?.let { repository ->
            viewModelScope.launch {
                repository.state.collect { account ->
                    val creator = (account as? AccountState.SignedIn)?.profile?.role?.key == CREATOR_ROLE
                    mutableState.update { it.copy(isCreator = creator) }
                }
            }
        }
        viewModelScope.launch {
            combine(contentPreferences.settings, account.signedIn, appPreferences.autoUpdateSourcesOnLaunch, ::Loaded).collect { loaded ->
                mutableState.update {
                    it.copy(
                        content = loaded.settings.toSection(),
                        sources = it.sources.copy(autoUpdateOnLaunch = loaded.autoUpdate),
                        isLoaded = true,
                    )
                }
                endFirstLoad()
            }
        }
    }

    override fun onEvent(event: SettingsEvent) {
        when (event) {
            is SettingsEvent.SetRatingAction -> viewModelScope.launch { contentPreferences.setAction(event.rating, event.action) }
            is SettingsEvent.SetShowAdultSources -> viewModelScope.launch { contentPreferences.setShowAdultSources(event.enabled) }
            is SettingsEvent.SetAutoUpdateOnLaunch -> viewModelScope.launch { appPreferences.setAutoUpdateSourcesOnLaunch(event.enabled) }
            SettingsEvent.ClearSavedLogins -> clearSavedLogins()
            is SettingsEvent.OpenRow -> open(event.row)
            is SettingsEvent.MessageShown -> mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            is SettingsEvent.NavHandled -> mutableState.update { if (it.navRequest?.id == event.id) it.copy(navRequest = null) else it }
        }
    }

    override fun onCleared() {
        endFirstLoad()
        super.onCleared()
    }

    private fun endFirstLoad() {
        firstLoad?.end()
        firstLoad = null
    }

    private fun open(row: SettingsRow) {
        val destination =
            when (row) {
                SettingsRow.Sources -> SettingsDestination.Sources
                SettingsRow.Navigation -> SettingsDestination.Navigation
                SettingsRow.LibraryUpdates -> SettingsDestination.LibraryUpdates
                SettingsRow.Appearance -> SettingsDestination.Appearance
                SettingsRow.AccountSync -> SettingsDestination.AccountSync
                SettingsRow.RecentUpdates -> SettingsDestination.RecentUpdates
                SettingsRow.Upcoming -> SettingsDestination.Upcoming
                SettingsRow.Statistics -> SettingsDestination.Statistics
                SettingsRow.Backup -> SettingsDestination.Backup
                SettingsRow.LocalFiles -> SettingsDestination.LocalFiles
                SettingsRow.Servers -> SettingsDestination.Servers
                SettingsRow.Downloads -> SettingsDestination.Downloads
                SettingsRow.Tracking -> SettingsDestination.Tracking
                SettingsRow.AppLock -> SettingsDestination.AppLock
                SettingsRow.ParentalControls -> SettingsDestination.ParentalControls
                SettingsRow.SourceSafety -> SettingsDestination.SourceSafety
                SettingsRow.ErrorLog -> SettingsDestination.ErrorLog
                SettingsRow.Notifications -> SettingsDestination.Notifications
                SettingsRow.Network -> SettingsDestination.Network
                SettingsRow.Translation -> SettingsDestination.Translation
                SettingsRow.Permissions -> SettingsDestination.Permissions
            }
        val request = NavRequest(ids.next(), destination)
        mutableState.update { it.copy(navRequest = request) }
    }

    private fun clearSavedLogins() {
        if (mutableState.value.sources.isClearingLogins) return
        mutableState.update { it.copy(sources = it.sources.copy(isClearingLogins = true)) }
        viewModelScope.launchUninterrupted(
            work = { sessions.forgetAll() },
            publish = { outcome ->
                val message =
                    when (outcome) {
                        is Outcome.Success -> UserMessage(id = ids.next(), text = LOGINS_CLEARED)
                        is Outcome.Failure -> UserMessage(id = ids.next(), text = outcome.error.message, isError = true)
                    }
                mutableState.update { it.copy(sources = it.sources.copy(isClearingLogins = false), message = message) }
            },
        )
    }

    /** What the three stores last said; [combine] hands it over once each of them has spoken. */
    private class Loaded(
        val settings: ContentSettings,
        val signedIn: Boolean,
        val autoUpdate: Boolean,
    )
}

/** The two floors, beside the saved choices: mature waits for a sign in, restricted for the unlock. */
private fun ContentSettings.toSection(): ContentSection =
    ContentSection(
        unknownAction = unknownAction,
        matureAction = matureAction,
        restrictedAction = restrictedAction,
        matureLocked = false,
        restrictedLocked = false,
        showAdultSources = showAdultSources,
        canShowAdultSources = true,
    )

/**
 * Runs [work] to its end even when the screen goes away, then hands its result to [publish] only while the screen is still
 * there (design section 4). Clearing logins has several steps, and a cancellation between two of them leaves some behind.
 */
private fun <T> CoroutineScope.launchUninterrupted(
    work: suspend () -> T,
    publish: (T) -> Unit,
): Job =
    launch {
        val result = withContext(NonCancellable) { work() }
        if (isActive) publish(result)
    }
