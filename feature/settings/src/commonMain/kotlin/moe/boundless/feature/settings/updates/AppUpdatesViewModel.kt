package moe.boundless.feature.settings.updates

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.updates.AppUpdateStatus
import moe.boundless.core.model.updates.UpdateCheckResult
import moe.boundless.core.model.updates.UpdateInfo

/** What a check the reader asked for found, shown once. */
public sealed interface UpdateOutcome {
    /** The running version is the newest. */
    public data object UpToDate : UpdateOutcome

    /** The release could not be read. */
    public data object Failed : UpdateOutcome

    /** A newer release exists. */
    public data class Available(
        val update: UpdateInfo,
    ) : UpdateOutcome
}

/** Everything the update banner and the About row show. */
public data class AppUpdatesUiState(
    /** A check the reader asked for is running. */
    val checking: Boolean = false,
    /** The newer release the banner announces, or null when there is none or its banner was dismissed. */
    val banner: UpdateInfo? = null,
    /** The newer release found so far, dismissed or not, for the About row. */
    val available: UpdateInfo? = null,
    /** What the last check the reader asked for found, until the screen has shown it. */
    val outcome: UpdateOutcome? = null,
)

/** What the update banner and the About row can do. */
public sealed interface AppUpdatesEvent {
    /** The silent check at launch behind the banner. A second one in the same process does nothing. */
    public data class CheckAtLaunch(
        val currentVersion: String,
    ) : AppUpdatesEvent

    /** A check the reader asked for: its result is shown as an [UpdateOutcome]. */
    public data class CheckNow(
        val currentVersion: String,
    ) : AppUpdatesEvent

    /** Hides the banner of the release it announces. */
    public data object DismissBanner : AppUpdatesEvent

    /** The screen showed the outcome. */
    public data object OutcomeShown : AppUpdatesEvent
}

/** State holder over the process wide [UpdateCenter]: the launch check, the check the reader asks for and the banner. */
public class AppUpdatesViewModel internal constructor(
    private val center: UpdateCenter,
) : ScreenViewModel<AppUpdatesUiState, AppUpdatesEvent>() {
    private val mutableState = MutableStateFlow(AppUpdatesUiState())
    override val state: StateFlow<AppUpdatesUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(center.banner, center.available) { banner, available -> banner to available }.collect { (banner, available) ->
                mutableState.update { it.copy(banner = banner, available = available) }
            }
        }
    }

    override fun onEvent(event: AppUpdatesEvent) {
        when (event) {
            is AppUpdatesEvent.CheckAtLaunch -> {
                checkAtLaunch(event.currentVersion)
            }

            is AppUpdatesEvent.CheckNow -> {
                checkNow(event.currentVersion)
            }

            AppUpdatesEvent.DismissBanner -> {
                val version = mutableState.value.banner?.version ?: return
                viewModelScope.launch { runDetached(onFailure = {}) { center.dismiss(version) } }
            }

            AppUpdatesEvent.OutcomeShown -> {
                mutableState.update { it.copy(outcome = null) }
            }
        }
    }

    private fun checkAtLaunch(version: String) {
        viewModelScope.launch { runDetached(onFailure = {}) { center.checkAtLaunch(version) } }
    }

    private fun checkNow(version: String) {
        if (mutableState.value.checking) return
        mutableState.update { it.copy(checking = true) }
        viewModelScope.launch {
            val result = runCatching { center.check(version) }.getOrDefault(UpdateCheckResult.Failed)
            mutableState.update { it.copy(checking = false, outcome = outcomeOf(result)) }
        }
    }

    private fun outcomeOf(result: UpdateCheckResult): UpdateOutcome =
        when (result.status) {
            AppUpdateStatus.Available -> result.update?.let { UpdateOutcome.Available(it) } ?: UpdateOutcome.Failed
            AppUpdateStatus.UpToDate -> UpdateOutcome.UpToDate
            AppUpdateStatus.Failed -> UpdateOutcome.Failed
        }
}
