package moe.boundless.feature.library.screen

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.getOrNull
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadOrigin
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.feature.library.LibraryBulkAction
import moe.boundless.feature.library.LibraryBulkProgress
import moe.boundless.feature.library.LibraryCard
import moe.boundless.feature.library.LibrarySelection

/** Titles whose chapter lists Mark as Read fetches at once. */
internal const val BULK_PARALLEL_TITLES: Int = 3

/**
 * The bulk actions of the selection bar (design section 5.1): remove, mark read, mark unread and pin. One runs at a time (a
 * second event while one runs is ignored), its progress is `state.bulk`, and it finishes even when the screen goes away: the work
 * runs inside `NonCancellable`, and the result is told only to a screen that is still there. A success leaves selection mode; a
 * failure keeps the selection and says why.
 *
 * Everything but the stores' own calls runs on the holder's lane.
 */
internal class LibraryBulk(
    private val model: LibraryModel,
    private val library: LibraryRepository,
    private val readMarks: ReadMarks,
    private val runtime: SourceRuntime,
    private val scope: CoroutineScope,
    private val lane: CoroutineDispatcher,
    private val notify: (text: String, isError: Boolean) -> Unit,
    private val onChanged: () -> Unit,
) {
    private sealed interface Result {
        data class Done(
            val text: String?,
        ) : Result

        data class Failed(
            val error: AppError,
        ) : Result
    }

    /** Removes the picked titles in one transaction. The view has confirmed. */
    fun removeSelected() {
        val series = selectedCards().map { it.series }
        run(LibraryBulkAction.Remove, series) {
            when (val outcome = library.remove(series)) {
                is Outcome.Success -> Result.Done(text = null)
                is Outcome.Failure -> Result.Failed(outcome.error)
            }
        }
    }

    /** Pins the picked titles, or unpins them when they are all pinned already. */
    fun togglePinSelected() {
        val cards = selectedCards()
        val pin = !cards.all { it.pinned }
        val series = cards.map { it.series }
        run(LibraryBulkAction.Pin, series) {
            when (val outcome = library.setPinned(series, pin)) {
                is Outcome.Success -> Result.Done(LibraryTexts.pinned(series.size, pin))
                is Outcome.Failure -> Result.Failed(outcome.error)
            }
        }
    }

    /** Takes every read mark off the picked titles. It needs no chapter list, so it is one call. */
    fun markSelectedUnread() {
        val series = selectedCards().map { it.series }
        run(LibraryBulkAction.MarkUnread, series) {
            when (val outcome = readMarks.markAllUnread(series)) {
                is Outcome.Success -> {
                    Result.Done(if (outcome.value == 0) LibraryTexts.NOTHING_UNREAD else LibraryTexts.markedUnread(outcome.value))
                }

                is Outcome.Failure -> {
                    Result.Failed(outcome.error)
                }
            }
        }
    }

    /** Marks every chapter of the picked titles read, fetching each title's chapter list from its source. */
    fun markSelectedRead() {
        val series = selectedCards().map { it.series }
        run(LibraryBulkAction.MarkRead, series) { markRead(series) }
    }

    private fun selectedCards(): List<LibraryCard> = model.cards.filter { it.key in model.selection.keys }

    private fun run(
        action: LibraryBulkAction,
        series: List<SeriesRef>,
        work: suspend () -> Result,
    ) {
        if (model.bulk != null || series.isEmpty()) return
        model.bulk = LibraryBulkProgress(action, done = 0, total = series.size)
        onChanged()
        scope.launch(lane) {
            val result = withContext(NonCancellable) { work() }
            // A screen that went away is not told: the stores hold the result and a new screen reads it.
            if (!isActive) return@launch
            if (result is Result.Done) reachedTotal()
            finish(result)
        }
    }

    private fun finish(result: Result) {
        model.bulk = null
        when (result) {
            is Result.Done -> {
                model.selection = LibrarySelection()
                result.text?.let { notify(it, false) }
            }

            is Result.Failed -> {
                notify(result.error.message, true)
            }
        }
        onChanged()
    }

    /** The one step actions jump to the total once the call is back. */
    private fun reachedTotal() {
        val bulk = model.bulk ?: return
        model.bulk = bulk.copy(done = bulk.total)
        onChanged()
    }

    /**
     * Three titles at a time and one per source, so a source is asked politely and a slow one does not hold the rest. A title whose
     * source is gone, off or locked, or whose list does not come, is skipped. A mark that cannot be written stops the rest and
     * fails the action; the marks already written stay.
     */
    private suspend fun markRead(series: List<SeriesRef>): Result =
        coroutineScope {
            val installed = model.installed.associateBy { it.id }
            val global = Semaphore(BULK_PARALLEL_TITLES)
            val perSource = series.map { it.sourceId }.toSet().associateWith { Semaphore(1) }
            var failure: AppError? = null
            var chapters = 0
            var titles = 0
            series
                .map { title ->
                    async {
                        perSource.getValue(title.sourceId).withPermit {
                            global.withPermit {
                                if (failure == null) {
                                    when (val marked = markTitle(title, installed[title.sourceId])) {
                                        is Outcome.Success -> {
                                            if (marked.value > 0) {
                                                chapters += marked.value
                                                titles += 1
                                            }
                                        }

                                        is Outcome.Failure -> {
                                            failure = marked.error
                                        }
                                    }
                                }
                            }
                        }
                        val bulk = model.bulk
                        if (bulk != null) model.bulk = bulk.copy(done = bulk.done + 1)
                        onChanged()
                    }
                }.awaitAll()
            val error = failure
            when {
                error != null -> Result.Failed(error)
                chapters == 0 -> Result.Done(LibraryTexts.NOTHING_READ)
                else -> Result.Done(LibraryTexts.markedRead(chapters, titles))
            }
        }

    /** How many chapters of [title] were newly marked read: zero for a skipped title, a failure only for a mark that was refused. */
    private suspend fun markTitle(
        title: SeriesRef,
        source: InstalledSource?,
    ): Outcome<Int> {
        if (source == null || !source.enabled || model.rules.isSourceLocked(source)) return Outcome.Success(0)
        val client = runtime.clientFor(title.sourceId).getOrNull() ?: return Outcome.Success(0)
        val list = client.chapters(title.mangaId).getOrNull() ?: return Outcome.Success(0)
        if (list.isEmpty()) return Outcome.Success(0)
        return readMarks.markRead(title, list.map { it.id }.distinct(), ReadOrigin.Manual)
    }
}
