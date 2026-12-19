package moe.boundless.feature.downloads.folder

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.data.downloads.DownloadsLocation
import moe.boundless.data.downloads.DownloadsRelocator
import moe.boundless.feature.downloads.engine.DownloadEngine
import okio.Path
import okio.Path.Companion.toPath

// The longest a page fetch runs, and a margin: how long a move waits for the chapters in flight to stop after their page.
private const val SETTLE_MILLIS = 45_000L

/** Everything the Download Location page shows. */
public data class DownloadsFolderUiState(
    /** The folder saved chapters are in now. */
    val current: String = "",
    /** True while that is the app's own folder and not one the reader chose. */
    val isDefault: Boolean = true,
    /** The chosen folder could not be opened, so the app's own is in use. */
    val fellBack: Boolean = false,
    /** Chapters are being moved to the new folder; null when nothing is. */
    val moving: Float? = null,
    val message: UserMessage? = null,
)

/** What the reader can do on the Download Location page. */
public sealed interface DownloadsFolderEvent {
    /** Moves the saved chapters to [path], a folder the platform's picker returned, and uses it from the next start. */
    public data class Choose(
        val path: String,
    ) : DownloadsFolderEvent

    /** Moves the saved chapters back to the app's own folder. */
    public data object UseDefault : DownloadsFolderEvent

    public data object DismissMessage : DownloadsFolderEvent
}

/** The Download Location page: where saved chapters are kept, and moving them to another folder. */
public class DownloadsFolderViewModel internal constructor(
    private val location: DownloadsLocation,
    private val relocator: DownloadsRelocator,
    private val engine: DownloadEngine,
    private val store: DownloadStore,
    private val dispatchers: DispatcherProvider,
) : ScreenViewModel<DownloadsFolderUiState, DownloadsFolderEvent>() {
    private val mutableState = MutableStateFlow(DownloadsFolderUiState())
    override val state: StateFlow<DownloadsFolderUiState> = mutableState.asStateFlow()
    private val ids = IdSequence()

    init {
        viewModelScope.launch { refresh() }
    }

    override fun onEvent(event: DownloadsFolderEvent) {
        when (event) {
            is DownloadsFolderEvent.Choose -> move(event.path.toPath())
            DownloadsFolderEvent.UseDefault -> move(null)
            DownloadsFolderEvent.DismissMessage -> mutableState.update { it.copy(message = null) }
        }
    }

    private suspend fun refresh() {
        val shown =
            withContext(dispatchers.io) {
                val chosen = location.usingChosen()
                Triple(location.current().toString(), !chosen, location.chosen() != null && !chosen)
            }
        mutableState.update { it.copy(current = shown.first, isDefault = shown.second, fellBack = shown.third) }
    }

    // [target] is null for the app's own folder. The chapters move first, the choice is saved only after they arrived, so a failure
    // leaves everything as it was. Downloads are paused meanwhile and resumed after.
    private fun move(target: Path?) {
        if (mutableState.value.moving != null) return
        mutableState.update { it.copy(moving = 0f, message = null) }
        viewModelScope.launch {
            val wasPaused = store.isPaused()
            engine.pauseAll()
            // A pause stops each chapter in flight after its page, so the move waits for them: a page that landed after its folder was
            // copied was lost with the old folder, and one that landed after the switch found no part file and failed its chapter.
            val settled = withTimeoutOrNull(SETTLE_MILLIS) { engine.state.first { it.active.isEmpty() } } != null
            if (!settled) {
                if (!wasPaused) engine.resumeAll()
                val wait = UserMessage(ids.next(), "A download is still finishing a page. Try again in a moment.", isError = true)
                mutableState.update { it.copy(moving = null, message = wait) }
                return@launch
            }
            val result =
                withContext(dispatchers.io) {
                    val from = location.current()
                    val to = target ?: location.defaultPath
                    val moved = relocator.move(from, to) { done, total -> showMoved(done, total) }
                    if (moved is Outcome.Success) location.choose(target)
                    moved
                }
            if (!wasPaused) engine.resumeAll()
            when (result) {
                is Outcome.Success -> {
                    refresh()
                    mutableState.update {
                        it.copy(moving = null, message = UserMessage(ids.next(), "Moved. New downloads go to the new folder."))
                    }
                }

                is Outcome.Failure -> {
                    val failed = UserMessage(ids.next(), result.error.message, isError = true)
                    mutableState.update { it.copy(moving = null, message = failed) }
                }
            }
        }
    }

    private fun showMoved(
        done: Long,
        total: Long,
    ) {
        mutableState.update { it.copy(moving = if (total > 0) done.toFloat() / total else 1f) }
    }
}
