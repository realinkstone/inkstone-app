package moe.boundless.feature.sources.home

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.sources.SavedRepoRepository
import moe.boundless.data.sources.deriveRepoName
import moe.boundless.data.sources.install.LaunchReports
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.install.UpdateCheckOutcome
import moe.boundless.data.sources.isValidRepoUrl
import moe.boundless.data.sources.normalizeRepoUrl
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.sources.home.support.FirstLoadSpan
import moe.boundless.feature.sources.home.support.SourcesHomeModel
import moe.boundless.feature.sources.home.support.launchUninterrupted
import moe.boundless.feature.sources.home.support.orderAfterMove
import moe.boundless.feature.sources.home.support.singleUpdateMessage
import moe.boundless.feature.sources.home.support.toUiState
import moe.boundless.feature.sources.home.support.updateSweepMessage

private const val EMPTY_REPO_MESSAGE = "Enter a repo URL first."
private const val INVALID_REPO_MESSAGE = "That doesn't look like a valid URL."

/**
 * State holder of the Sources screen: what is installed, which repositories the reader added, and the actions on both.
 *
 * Installs, updates and removes finish even when the reader leaves the screen, and then show no message (design section 4).
 * The state is rendered off the main thread from one model, so a store emitting while the reader acts never loses either.
 */
public class SourcesHomeViewModel internal constructor(
    private val installed: InstalledSourceRepository,
    private val savedRepos: SavedRepoRepository,
    private val installer: SourceInstaller,
    private val launchReports: LaunchReports,
    tracer: Tracer,
    private val dispatchers: DispatcherProvider,
) : ScreenViewModel<SourcesHomeUiState, SourcesHomeEvent>() {
    private val model = MutableStateFlow(SourcesHomeModel())
    private val mutableState = MutableStateFlow(SourcesHomeUiState())
    override val state: StateFlow<SourcesHomeUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()
    private val firstLoad = FirstLoadSpan(tracer, TraceNames.SCREEN_SOURCES)
    private var addingRepo = false

    init {
        viewModelScope.launch {
            installed.installed.collect { list ->
                model.update {
                    it.copy(
                        installed =
                            list
                                .filterNot { source ->
                                    source.builtIn
                                }.distinctBy { source -> source.id },
                        installedLoaded = true,
                    )
                }
            }
        }
        viewModelScope.launch {
            savedRepos.repos.collect { list ->
                model.update { it.copy(repos = list.distinctBy { repo -> repo.url }, reposLoaded = true) }
            }
        }
        viewModelScope.launch {
            launchReports.report.collect { report -> model.update { it.copy(report = report) } }
        }
        viewModelScope.launch {
            model.map { it.toUiState() }.flowOn(dispatchers.default).collect { next ->
                mutableState.value = next
                if (next.isLoaded) firstLoad.end()
            }
        }
    }

    override fun onEvent(event: SourcesHomeEvent) {
        when (event) {
            is SourcesHomeEvent.MediumFilterChanged -> {
                model.update { it.copy(mediumFilter = event.filter) }
            }

            is SourcesHomeEvent.TogglePinned -> {
                togglePinned(event.sourceId)
            }

            is SourcesHomeEvent.Move -> {
                move(event.sourceId, event.direction)
            }

            is SourcesHomeEvent.CheckForUpdate -> {
                checkForUpdate(event.sourceId)
            }

            SourcesHomeEvent.CheckForUpdates -> {
                checkForUpdates()
            }

            is SourcesHomeEvent.RemoveSource -> {
                removeSource(event.sourceId)
            }

            is SourcesHomeEvent.OpenSettings -> {
                navigate(SourcesDestination.SourceSettings(event.sourceId))
            }

            is SourcesHomeEvent.AddRepoUrlChanged -> {
                model.update {
                    it.copy(
                        addRepoUrl = event.url,
                        addRepoError = null,
                        pendingRepo = null,
                    )
                }
            }

            SourcesHomeEvent.AddRepo -> {
                askToAddRepo()
            }

            SourcesHomeEvent.ConfirmAddRepo -> {
                addRepo()
            }

            SourcesHomeEvent.CancelAddRepo -> {
                model.update { it.copy(pendingRepo = null) }
            }

            SourcesHomeEvent.DismissLaunchReport -> {
                viewModelScope.launch { launchReports.dismiss() }
            }

            is SourcesHomeEvent.RemoveRepo -> {
                viewModelScope.launch { savedRepos.remove(event.url) }
            }

            is SourcesHomeEvent.OpenRepo -> {
                navigate(SourcesDestination.RepoCatalog(event.url))
            }

            is SourcesHomeEvent.MessageShown -> {
                model.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }

            is SourcesHomeEvent.NavHandled -> {
                model.update { if (it.navRequest?.id == event.id) it.copy(navRequest = null) else it }
            }
        }
    }

    override fun onCleared() {
        firstLoad.end()
        super.onCleared()
    }

    private fun togglePinned(sourceId: String) {
        val source = model.value.installed.firstOrNull { it.id == sourceId } ?: return
        viewModelScope.launch { installed.setPinned(sourceId, !source.pinned) }
    }

    private fun move(
        sourceId: String,
        direction: MoveDirection,
    ) {
        val order = model.value.orderAfterMove(sourceId, direction) ?: return
        viewModelScope.launch { installed.setOrder(order) }
    }

    private fun navigate(destination: SourcesDestination) {
        val request = NavRequest(ids.next(), destination)
        model.update { it.copy(navRequest = request) }
    }

    // A good address is held until the reader accepts the terms: nothing reaches the saved list before that.
    private fun askToAddRepo() {
        if (addingRepo) return
        val url = normalizeRepoUrl(model.value.addRepoUrl)
        val problem =
            when {
                url.isEmpty() -> EMPTY_REPO_MESSAGE
                !isValidRepoUrl(url) -> INVALID_REPO_MESSAGE
                else -> null
            }
        if (problem != null) {
            model.update { it.copy(addRepoError = problem, pendingRepo = null) }
            return
        }
        model.update { it.copy(addRepoError = null, pendingRepo = PendingRepoItem(url, deriveRepoName(url), RepoTerms.statements)) }
    }

    private fun addRepo() {
        if (addingRepo) return
        val url = model.value.pendingRepo?.url ?: return
        model.update { it.copy(pendingRepo = null) }
        addingRepo = true
        viewModelScope.launch {
            try {
                // Saving an address that is already saved only refreshes its name.
                savedRepos.save(SavedRepo(url = url, name = deriveRepoName(url)))
            } finally {
                addingRepo = false
            }
            val request = NavRequest(ids.next(), SourcesDestination.RepoCatalog(url))
            model.update { it.copy(addRepoUrl = "", addRepoError = null, navRequest = request) }
        }
    }

    private fun checkForUpdate(sourceId: String) {
        if (model.value.checkingUpdateId != null) return
        model.update { it.copy(checkingUpdateId = sourceId) }
        viewModelScope.launchUninterrupted(
            work = { installed.get(sourceId)?.let { source -> SingleCheck(source, installer.checkForUpdate(source)) } },
            publish = { check ->
                val message = check?.let { singleCheckMessage(it) }
                model.update { it.copy(checkingUpdateId = null, message = message ?: it.message) }
            },
        )
    }

    private fun checkForUpdates() {
        if (model.value.updateCheck == UpdateCheckStatus.Checking) return
        model.update { it.copy(updateCheck = UpdateCheckStatus.Checking) }
        viewModelScope.launchUninterrupted(
            work = { installer.checkForUpdates() },
            publish = { result ->
                val message = say(updateSweepMessage(result))
                model.update { it.copy(updateCheck = UpdateCheckStatus.Idle, message = message) }
            },
        )
    }

    private fun removeSource(sourceId: String) {
        viewModelScope.launchUninterrupted(
            work = { installer.remove(sourceId) },
            publish = { outcome ->
                // A removal that worked shows as the source leaving the list.
                if (outcome is Outcome.Failure) {
                    val message = say(outcome.error.message, isError = true)
                    model.update { it.copy(message = message) }
                }
            },
        )
    }

    private fun singleCheckMessage(check: SingleCheck): UserMessage =
        when (val outcome = check.outcome) {
            is Outcome.Success -> say(singleUpdateMessage(check.source.name, outcome.value))
            is Outcome.Failure -> say(outcome.error.message, isError = true)
        }

    private fun say(
        text: String,
        isError: Boolean = false,
    ): UserMessage = UserMessage(id = ids.next(), text = text, isError = isError)

    private class SingleCheck(
        val source: InstalledSource,
        val outcome: Outcome<UpdateCheckOutcome>,
    )
}
