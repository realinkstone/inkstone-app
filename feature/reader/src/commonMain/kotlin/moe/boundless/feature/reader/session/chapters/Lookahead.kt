package moe.boundless.feature.reader.session.chapters

import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.reader.NetworkGate
import moe.boundless.core.model.reader.NetworkPolicy
import moe.boundless.core.model.reader.PagedProgress
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.open.ChapterPagesLoader
import moe.boundless.feature.reader.rules.ChapterTransitions
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.session.ReaderHost

/**
 * The next chapter's pages, fetched ahead and kept once (the Flutter prefetch trio). The viewport tells the session how far the
 * reader got; at the share the rules name, and once per chapter, the chapter a Next would open is asked for through the same
 * [ChapterPagesLoader] as every other load. The next load of that chapter takes the answer. An empty answer is never kept, so a
 * locked or empty chapter is asked again when it is opened. Used on the lane only.
 */
internal class Lookahead(
    private val host: ReaderHost,
    private val facts: SessionFacts,
) {
    private var requested: Boolean = false
    private var cached: Pair<Int, ChapterContent>? = null
    private var job: Job? = null
    private var epoch: Int = 0

    /** The reader is at [fraction] of the chapter on screen (and on [page]): asks for the next chapter when it is time. */
    fun onMoved(
        fraction: Double,
        page: Int?,
    ) {
        if (requested) return
        val ready = facts.ready ?: return
        val from = facts.index
        val hasNext = from + 1 < ready.list.chapters.size
        if (!hasNext || !due(ready.kind, fraction, page)) return
        // Preload Ahead covers the next chapter as well as the pages: Never asks for nothing before the chapter is opened.
        val policy = policyOf(ready.kind)
        if (policy == NetworkGate.Never) return
        requested = true
        val mine = epoch
        job = host.scope.launch(host.lane) { fetch(from, mine, policy) }
    }

    private fun policyOf(kind: ReaderKind): NetworkGate =
        when (kind) {
            ReaderKind.Comic -> host.current.comicSettings.preloadPolicy
            ReaderKind.Novel -> host.current.novelSettings.preloadPolicy
        }

    /** The answer kept for chapter [index], handed over once. Anything else kept goes with it, as every load starts afresh. */
    fun take(index: Int): ChapterContent? {
        val hit = cached?.takeIf { it.first == index }?.second
        reset()
        return hit
    }

    /** Forgets the request and the answer, and stops a fetch still running. */
    fun reset() {
        job?.cancel()
        job = null
        requested = false
        cached = null
        epoch += 1
    }

    private fun due(
        kind: ReaderKind,
        fraction: Double,
        page: Int?,
    ): Boolean {
        val nav = host.settings.comics.chapterNavigation
        val state = host.current
        return when (kind) {
            ReaderKind.Comic -> {
                val cells = cellCount()
                val paged = state.comicSettings.readingMode.isPaged
                // A paged chapter of one cell is already at its end, though the history keeps 0 for it.
                val share = if (paged && cells == 1) PagedProgress.prefetchFractionOf(page ?: 0, cells) else fraction
                ChapterTransitions.shouldPrefetchNext(share, nav, alreadyRequested = false, hasNext = true)
            }

            ReaderKind.Novel -> {
                val pageCount = state.progress.pageCount
                val paged = host.settings.novels.readingMode.isPaged && pageCount > 0
                ChapterTransitions.shouldPrefetchNovel(
                    nav = nav,
                    paged = paged,
                    page = (page ?: 0).toDouble(),
                    pageCount = pageCount,
                    scrollProgress = fraction,
                    alreadyRequested = false,
                    hasNext = true,
                )
            }
        }
    }

    // The cells a paged comic has: what the flow reported, else the pages of the chapter on screen.
    private fun cellCount(): Int {
        val reported = host.current.progress.cellCount
        if (reported > 0) return reported
        val body = host.current.body as? ReaderBody.Comic ?: return 0
        return body.book.chapters
            .firstOrNull { it.chapterId == facts.idAt(facts.index) }
            ?.pages
            ?.size ?: 0
    }

    private suspend fun fetch(
        from: Int,
        mine: Int,
        policy: NetworkGate,
    ) {
        // The connection is read now, as the last one seen may be unknown, which every gate allows.
        if (policy != NetworkGate.Always && !NetworkPolicy.allows(policy, host.services.network.refresh())) return
        val ready = facts.ready ?: return
        val chapters = ready.list.chapters
        val read = facts.readIds()
        val target =
            host.settings.comics.chapterNavigation
                .stepIndex(from, chapters.size, forward = true) { chapters[it].id in read }
        val ref = target?.let { facts.refAt(it) } ?: return
        val answer = ChapterPagesLoader.load(ready.client, host.services.seams.downloads, ref)
        if (mine != epoch) return
        if (answer is Outcome.Success && answer.value.hasContent()) cached = target to answer.value
    }

    private fun ChapterContent.hasContent(): Boolean = pages.isNotEmpty() || !text.isNullOrBlank()
}
