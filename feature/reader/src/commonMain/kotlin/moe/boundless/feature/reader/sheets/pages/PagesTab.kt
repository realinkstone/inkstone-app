package moe.boundless.feature.reader.sheets.pages

import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.toScreenError
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.parseLockedChapterCountdown
import moe.boundless.feature.reader.ChapterPagesState
import moe.boundless.feature.reader.ChapterPagesView
import moe.boundless.feature.reader.open.ChapterPagesLoader
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.sheets.chapters.ChapterListing

/**
 * The Pages tab of the chapter sheet (ported from `_pages`, `_ensurePages` and `_stepPages`): the pages of any chapter of the
 * list as thumbnails. It starts on the chapter on screen, steps to the chapter before or after among the listed ones, and keeps
 * what each chapter answered, so stepping back shows the answer at once. Pages come through `ChapterPagesLoader`, a download
 * first and then the source, and a Retry asks again past the cache. A chapter that failed is asked again when the tab comes back
 * to it.
 *
 * Every request takes a number (the Flutter `_loadSeq`). An answer is kept only when it belongs to the latest request for its
 * chapter, so a slow answer for a request that was asked again never replaces the newer one, and an answer for a chapter left
 * behind is kept for that chapter without touching the one on screen. One instance serves one opening of the sheet; closing it
 * cancels what is still in flight. Used on the lane only.
 */
internal class PagesTab(
    private val host: ReaderHost,
    private val listing: ChapterListing,
    /** Told when an answer arrived, so the sheet publishes the state again. */
    private val changed: () -> Unit,
) {
    private sealed interface Answer {
        class Loading(
            val ticket: Int,
        ) : Answer

        class Done(
            val state: ChapterPagesState,
        ) : Answer
    }

    private val answers = HashMap<String, Answer>()
    private val loads = ArrayList<Job>()
    private var tickets = 0
    private var chapterId: String? = null

    /** Shows the tab: on the chapter it was on, else on the chapter on screen. The caller publishes. */
    fun show() {
        val id =
            chapterId ?: host.current.chapter
                ?.id
                ?.takeIf { listing.indexOf(it) >= 0 } ?: return
        chapterId = id
        ensure(id, refresh = false)
    }

    /** Moves to the listed chapter after ([forward]) or before the one the tab is on; nothing happens at an end. The caller publishes. */
    fun step(forward: Boolean) {
        val at = chapterId?.let(listing::indexOf) ?: return
        if (at < 0) return
        val stepper = PagesNeighbours.of(listing.listed, at)
        val to = (if (forward) stepper.next else stepper.previous) ?: return
        val id = listing.entries[to].chapter.id
        chapterId = id
        ensure(id, refresh = false)
    }

    /** Asks for the pages of the chapter the tab is on again, past the cache. The latest request is the one that answers. */
    fun retry() {
        val id = chapterId ?: return
        ensure(id, refresh = true)
    }

    /** What the tab shows now, or null before it was first shown. */
    fun view(): ChapterPagesView? {
        val id = chapterId ?: return null
        val at = listing.indexOf(id)
        if (at < 0) return null
        val stepper = PagesNeighbours.of(listing.listed, at)
        return ChapterPagesView(
            chapterId = id,
            label = listing.entries[at].label,
            position = stepper.position,
            count = stepper.count,
            previousId = stepper.previous?.let { listing.entries[it].chapter.id },
            nextId = stepper.next?.let { listing.entries[it].chapter.id },
            state = stateOf(id),
        )
    }

    /** The sheet closed: what is in flight is cancelled and nothing is kept. */
    fun stop() {
        loads.forEach { it.cancel() }
        loads.clear()
        answers.clear()
    }

    // The marker is the open chapter's only, and is worked out now so it is true to where the reader is when the tab is drawn.
    private fun stateOf(id: String): ChapterPagesState {
        val state = (answers[id] as? Answer.Done)?.state ?: return ChapterPagesState.Loading
        if (state !is ChapterPagesState.Ready) return state
        return state.copy(currentPage = OpenPage.of(host.current, id))
    }

    // A chapter that answered stays answered, except one that failed. A refresh asks again whatever it holds.
    private fun ensure(
        id: String,
        refresh: Boolean,
    ) {
        val existing = answers[id]
        val failed = existing is Answer.Done && existing.state is ChapterPagesState.Failed
        if (!refresh && existing != null && !failed) return
        tickets += 1
        val ticket = tickets
        answers[id] = Answer.Loading(ticket)
        loads.removeAll { it.isCompleted }
        loads += host.scope.launch(host.lane) { load(id, refresh, ticket) }
    }

    private suspend fun load(
        id: String,
        refresh: Boolean,
        ticket: Int,
    ) {
        val ready = host.session?.ready ?: return
        val outcome = ChapterPagesLoader.load(ready.client, host.services.seams.downloads, ChapterRef(host.chapter.series, id), refresh)
        // The lane ordered the steps and not this call: only the latest request for this chapter may answer.
        val now = answers[id]
        if (now !is Answer.Loading || now.ticket != ticket) return
        answers[id] = Answer.Done(answerOf(ready.source.id, id, outcome))
        changed()
    }

    private fun answerOf(
        sourceId: String,
        id: String,
        outcome: Outcome<ChapterContent>,
    ): ChapterPagesState =
        when (outcome) {
            is Outcome.Failure -> ChapterPagesState.Failed(outcome.error.toScreenError())
            is Outcome.Success -> contentOf(sourceId, id, outcome.value)
        }

    private fun contentOf(
        sourceId: String,
        id: String,
        content: ChapterContent,
    ): ChapterPagesState {
        if (content.pages.isNotEmpty()) {
            // One headers map shared by every page, as the comic body builds them: a chapter holds hundreds of references.
            val pages =
                content.pages.map {
                    ImageRef(
                        url = it,
                        sourceId = sourceId,
                        headers = content.headers,
                        scrambled = content.scrambled,
                    )
                }
            return ChapterPagesState.Ready(pages, currentPage = null)
        }
        if (!content.text.isNullOrBlank()) return ChapterPagesState.Text
        // The unlock time is worked out once, here, so drawing the tab again never starts the countdown over.
        val name = listing.entries[listing.indexOf(id)].chapter.name
        val countdown = parseLockedChapterCountdown(name) ?: return ChapterPagesState.Empty
        return ChapterPagesState.Locked(host.now() + countdown.inWholeMilliseconds)
    }
}
