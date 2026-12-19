package moe.boundless.feature.series.library

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LinkedSource
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.LinkedSources
import moe.boundless.data.library.TrackerStatuses
import moe.boundless.feature.series.DuplicateChoice
import moe.boundless.feature.series.DuplicatePrompt
import moe.boundless.feature.series.chapters.SeriesPage
import kotlin.coroutines.CoroutineContext

/**
 * The heart of the series page (design section 5.4): saves the title from the details the page holds, or removes it at once,
 * with no confirmation, as the Flutter heart did. One call runs at a time, so a second tap meanwhile is ignored. The call
 * finishes even when the screen goes away, and only a screen that is still there hears the result.
 *
 * A save of a title the library already holds from another source asks first (the Flutter duplicate guard), unless the reader
 * turned that off: the question is [SeriesPage.duplicate] and its answer is [resolve].
 *
 * It writes into the [page] and calls [publish], all on [lane], so the page needs no lock.
 */
internal class SeriesSaver(
    private val series: SeriesRef,
    private val library: LibraryRepository,
    private val linkedSources: LinkedSources?,
    private val page: SeriesPage,
    private val ids: IdSequence,
    private val scope: CoroutineScope,
    private val lane: CoroutineContext,
    private val publish: () -> Unit,
    private val trackerStatuses: TrackerStatuses? = null,
) {
    /** The heart was tapped. A title that is not shown ready cannot be saved, and a saved one can be removed from any phase. */
    fun toggle() {
        if (page.libraryBusy) return
        val saving = !page.inLibrary
        val entry = if (saving) page.entryToSave(series) ?: return else null
        page.libraryBusy = true
        publish()
        scope.launch(lane) {
            if (entry != null && page.warnOnDuplicateAdd) {
                val asked = askAboutDuplicate(entry)
                if (!isActive) return@launch
                if (asked) {
                    page.libraryBusy = false
                    publish()
                    return@launch
                }
            }
            finish(entry, saving)
        }
    }

    /** The answer to the duplicate question. Anything but a question that is open is ignored. */
    fun resolve(choice: DuplicateChoice) {
        val prompt = page.duplicate ?: return
        if (page.libraryBusy) return
        page.duplicate = null
        when (choice) {
            DuplicateChoice.Cancel -> {
                publish()
            }

            DuplicateChoice.AddSeparate -> {
                val entry = page.entryToSave(series) ?: return publish()
                page.libraryBusy = true
                publish()
                scope.launch(lane) { finish(entry, saving = true) }
            }

            DuplicateChoice.LinkInstead -> {
                val links = linkedSources ?: return publish()
                val label = page.source?.name ?: series.sourceId
                page.libraryBusy = true
                publish()
                scope.launch(lane) {
                    val linked = withContext(NonCancellable) { links.add(prompt.owner, LinkedSource(series, label)) }
                    if (!isActive) return@launch
                    page.libraryBusy = false
                    when (linked) {
                        is Outcome.Failure -> page.message = linked.error.toMessage(ids)
                        is Outcome.Success -> page.message = UserMessage(ids.next(), "Linked to ${prompt.ownerLabel}.")
                    }
                    publish()
                }
            }
        }
    }

    /** Asks the library whether the title is saved under another source. True when it is, with the question open on the page. */
    private suspend fun askAboutDuplicate(entry: NewLibraryEntry): Boolean {
        val links = linkedSources ?: return false
        val found =
            (withContext(NonCancellable) { links.matchFromOtherSource(entry.title, series.sourceId) } as? Outcome.Success)?.value
                ?: return false
        page.duplicate = DuplicatePrompt(title = entry.title, owner = found.owner, ownerLabel = found.sourceLabel)
        return true
    }

    private suspend fun finish(
        entry: NewLibraryEntry?,
        saving: Boolean,
    ) {
        val failure =
            withContext(NonCancellable) {
                val result = if (entry == null) library.remove(listOf(series)) else library.add(entry)
                if (entry != null && result is Outcome.Success) keepTrackerStatus()
                result.failureOrNull()
            }
        if (!currentCoroutineContext().isActive) return
        page.libraryBusy = false
        if (failure == null) page.inLibrary = saving else page.message = failure.toMessage(ids)
        publish()
    }

    /** A tracker that already answered on this page goes on the new row too, so the Library card says what the page says. */
    private suspend fun keepTrackerStatus() {
        val store = trackerStatuses ?: return
        if (page.trackerStatus == MangaStatus.Unknown || page.trackerAnsweredAtMillis <= 0L) return
        store.note(series, page.trackerStatus, page.trackerAnsweredAtMillis)
    }
}
