package moe.boundless.feature.library.screen

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.data.library.LibraryUpdateRunner
import kotlin.time.Duration.Companion.milliseconds

/** How long pull to refresh holds its spinner while the check carries on. */
private val PULL_RELEASE = 2500.milliseconds

private val MANUAL_CHECK = LibraryUpdateRequest(trigger = UpdateTrigger.Manual)

/**
 * The two ways the reader asks for an update check on the Library tab (design section 5.1): pull to refresh and the Check for
 * Updates button. Both run a manual check through the shared runner, which joins a check that is already running. The progress
 * of a running check is the state's `update`, mirrored by the holder. Runs on the holder's lane.
 */
internal class LibraryUpdateChecks(
    private val model: LibraryModel,
    private val runner: LibraryUpdateRunner,
    private val scope: CoroutineScope,
    private val lane: CoroutineDispatcher,
    private val notify: (text: String, isError: Boolean) -> Unit,
    private val onChanged: () -> Unit,
) {
    private var checking = false

    /** Pull to refresh: the spinner lets go when the check ends or after 2.5 seconds, while the check carries on. Silent. */
    fun pull() {
        if (model.isRefreshing) return
        model.isRefreshing = true
        onChanged()
        val check = scope.launch(lane) { runner.run(MANUAL_CHECK) }
        scope.launch(lane) {
            withTimeoutOrNull(PULL_RELEASE) { check.join() }
            model.isRefreshing = false
            onChanged()
        }
    }

    /** The Check for Updates button: waits for the check and says what it found. A second tap meanwhile does nothing. */
    fun check() {
        if (checking) return
        checking = true
        scope.launch(lane) {
            val outcome =
                try {
                    runner.run(MANUAL_CHECK)
                } finally {
                    checking = false
                }
            if (!isActive) return@launch
            when (outcome) {
                is Outcome.Success -> notify(LibraryTexts.updateResult(outcome.value), false)
                is Outcome.Failure -> notify(outcome.error.message, true)
            }
        }
    }
}
