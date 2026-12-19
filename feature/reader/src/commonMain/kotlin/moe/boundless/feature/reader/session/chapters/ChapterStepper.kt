package moe.boundless.feature.reader.session.chapters

import moe.boundless.core.common.Outcome
import moe.boundless.core.common.toScreenError
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.ReaderToastIcon
import moe.boundless.feature.reader.open.ChapterBodies
import moe.boundless.feature.reader.open.ChapterPagesLoader
import moe.boundless.feature.reader.rules.ChapterNavigator
import moe.boundless.feature.reader.rules.ChapterStep
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.session.ChapterSteps
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.StepCause
import moe.boundless.feature.reader.session.presence.PresenceReporter
import moe.boundless.feature.reader.session.progress.HistoryRows
import moe.boundless.feature.reader.session.progress.ProgressWriter
import moe.boundless.feature.reader.session.progress.ReadingTime

/**
 * Changing the chapter on screen: Next and Previous by the navigation rules, a jump from a sheet, a reload and the retry of a
 * body that failed. Every way in ends in one load. Each load takes a ticket, and an answer that comes back after a newer load
 * began, or after the reader started leaving, publishes nothing. A step while a load runs is ignored, so a mashed Next never
 * skips a chapter. Used on the lane only.
 */
internal class ChapterStepper(
    private val host: ReaderHost,
    private val facts: SessionFacts,
    private val progress: ProgressWriter,
    private val time: ReadingTime,
    private val presence: PresenceReporter,
    private val lookahead: Lookahead,
) : ChapterSteps {
    private var generation: Int = 0
    private var busy: Boolean = false

    /** A chapter opened: whatever an earlier open had in flight is forgotten. */
    fun reset() {
        generation += 1
        busy = false
        lookahead.reset()
    }

    /** The reader is leaving: a load still running publishes nothing. */
    fun stop() {
        generation += 1
        busy = false
        lookahead.reset()
    }

    override suspend fun step(
        forward: Boolean,
        cause: StepCause,
    ): Boolean {
        val ready = facts.ready ?: return false
        if (!claim()) return false
        var handedOver = false
        try {
            val from = facts.index
            val chapters = ready.list.chapters
            val read = facts.readIds()
            val nav = host.settings.comics.chapterNavigation
            when (val next = ChapterNavigator.step(from, chapters.size, forward, nav) { chapters[it].id in read }) {
                is ChapterStep.End -> {
                    if (next.finishesChapter && facts.bodyShown()) progress.finishChapter(chapters[from].id)
                    host.toast(next.message, if (forward) ReaderToastIcon.CaughtUp else ReaderToastIcon.FirstChapter)
                }

                is ChapterStep.To -> {
                    val finishes = facts.bodyShown() && ChapterNavigator.stepsForward(from, next.index, next.skipped)
                    val landing = if (StepLandings.landsAtEnd(ready.kind, forward, cause)) StepLanding.End else StepLanding.Saved
                    handedOver = true
                    move(from, next.index, finishes, landing, next.skipped, read)
                }
            }
        } finally {
            if (!handedOver) busy = false
        }
        return true
    }

    override suspend fun open(
        chapterId: String,
        page: Int?,
    ) {
        val ready = facts.ready ?: return
        val to = ready.list.indexOf(chapterId)
        if (to < 0) return
        val from = facts.index
        if (to == from) {
            showPage(chapterId, page)
            return
        }
        if (!claim()) return
        var handedOver = false
        try {
            val read = facts.readIds()
            // A jump claims nothing about the chapters it skips, and a page picked from the grid claims nothing at all.
            val finishes = page == null && facts.bodyShown() && ChapterNavigator.stepsForward(from, to, skipped = 0)
            val landing = if (page != null) StepLanding.Page(page) else StepLanding.Saved
            handedOver = true
            move(from, to, finishes, landing, skipped = 0, read = read)
        } finally {
            if (!handedOver) busy = false
        }
    }

    override suspend fun reload() {
        if (facts.ready == null || facts.closed) return
        // The holder's own first load is running and cannot be superseded from here; one of this session's own can.
        if (!busy && host.current.body is ReaderBody.Loading) return
        reloadOnScreen()
    }

    /** `Retry` of the reader once it is open: only a body that failed or came back empty is tried again. */
    suspend fun retry() {
        val body = host.current.body
        if (body !is ReaderBody.Failed && body !is ReaderBody.Empty) return
        reload()
    }

    /** The early access countdown ended: the chapter is loaded again past the cache. */
    suspend fun unlocked() {
        if (host.current.body !is ReaderBody.Locked) return
        reload()
    }

    /**
     * A chapter other than the one on screen came into view in a stitched strip, [at] its own share (null when the report did not
     * say): it becomes the chapter on screen, the time so far goes to the one left, and its row is written there. False when the
     * id is not in the reader's list.
     */
    suspend fun enterInView(
        chapterId: String,
        at: Double?,
    ): Boolean {
        val ready = facts.ready ?: return false
        val to = ready.list.indexOf(chapterId)
        if (to < 0) return false
        time.credit()
        val before = host.session?.index ?: to
        host.session?.index = to
        host.update { it.copy(chapter = facts.chapterAt(to)) }
        progress.entered(to, seed = null, freshBook = false, at = at)
        presence.chapterOpened(HistoryRows.sessionOf(host.chapter.series, ready, to, progress.currentFraction))
        announce(to, skipped = 0, forward = to > before)
        return true
    }

    private fun claim(): Boolean {
        if (facts.closed || busy || host.current.body is ReaderBody.Loading) return false
        busy = true
        return true
    }

    private suspend fun move(
        from: Int,
        to: Int,
        finishes: Boolean,
        landing: StepLanding,
        skipped: Int,
        read: Set<String>,
    ) {
        // The time so far belongs to the chapter left, and so does its last position (or its end, when it was finished). Each of
        // these waits on a recorder or a seam, and the reader may have closed by the time it answers: nothing is opened then.
        time.credit()
        if (facts.closed) return
        val leftId = facts.idAt(from)
        if (finishes && leftId != null) progress.finishChapter(leftId) else progress.leaving()
        if (facts.closed) return
        announce(to, skipped, forward = to > from)
        enter(to, landing, read)
    }

    private suspend fun enter(
        index: Int,
        landing: StepLanding,
        read: Set<String>,
    ) {
        val ready = facts.ready ?: return
        val session = host.session ?: return
        val ref = facts.refAt(index) ?: return
        session.index = index
        generation += 1
        val ticket = generation
        busy = true
        val cached = lookahead.take(index)
        host.update {
            it.copy(chapter = facts.chapterAt(index), body = ReaderBody.Loading, progress = ReaderProgress(), error = null)
        }
        val position = if (landing == StepLanding.Saved) host.services.history.positionOf(ref) else null
        val resolved = StepLandings.resolve(landing, position, markedRead = ref.chapterId in read)
        if (ticket != generation || facts.closed) return
        // The row and the clock start with the chapter, not when its pages arrive, so a hung load delays neither.
        progress.entered(index, resolved.seed)
        presence.chapterOpened(HistoryRows.sessionOf(host.chapter.series, ready, index, progress.currentFraction))
        if (ticket != generation) return
        val answer: Outcome<ChapterContent> =
            cached?.let { Outcome.Success(it) }
                ?: ChapterPagesLoader.load(ready.client, host.services.seams.downloads, ref)
        publish(ticket, index, resolved, answer)
    }

    private suspend fun reloadOnScreen() {
        val ready = facts.ready ?: return
        val index = facts.index
        val ref = facts.refAt(index) ?: return
        generation += 1
        val ticket = generation
        busy = true
        lookahead.reset()
        host.update { it.copy(body = ReaderBody.Loading, error = null) }
        // The stitched strip is gone with the book it belonged to.
        progress.stitched(false)
        val resolved = StepLandings.resolve(StepLanding.Keep(progress.currentFraction), position = null, markedRead = false)
        val answer = ChapterPagesLoader.load(ready.client, host.services.seams.downloads, ref, bypassCache = true)
        publish(ticket, index, resolved, answer)
    }

    // Publishes the answer of the load that owns [ticket]; an older load, or one that outlived the reader, publishes nothing.
    private suspend fun publish(
        ticket: Int,
        index: Int,
        resolved: ResolvedLanding,
        answer: Outcome<ChapterContent>,
    ) {
        if (ticket != generation || facts.closed) return
        val ready = facts.ready ?: return
        val chapter = ready.list.chapters[index]
        // A novel's text goes through the text replacement rules first, which can take a moment, so the load is checked again.
        val replaced =
            if (answer is Outcome.Success) {
                replaced(
                    ready.kind,
                    ChapterRef(host.chapter.series, chapter.id),
                    answer.value,
                )
            } else {
                null
            }
        if (ticket != generation || facts.closed) return
        busy = false
        val shown = host.current.chapter
        val body =
            when (answer) {
                is Outcome.Success -> {
                    val content = replaced ?: answer.value
                    val pagedComic = host.current.comicSettings.readingMode.isPaged
                    val place = StepLandings.place(resolved, ready.kind, pagedComic, content.pages.size)
                    val landing = place?.let { ReaderLanding(host.ids.next(), chapter.id, page = it.page, fraction = it.fraction) }
                    ChapterBodies.of(
                        kind = ready.kind,
                        sourceId = ready.source.id,
                        chapter = chapter,
                        label = shown?.label ?: chapter.name,
                        content = content,
                        nowEpochMillis = host.now(),
                        landing = landing,
                        endsSeries = shown?.hasNext == false,
                        nextLabel = shown?.nextLabel,
                        firstLineIndent = host.settings.novels.firstLineIndent,
                        previousLabel = shown?.previousLabel,
                    )
                }

                is Outcome.Failure -> {
                    ReaderBody.Failed(answer.error.toScreenError())
                }
            }
        host.update { it.copy(body = body) }
    }

    private suspend fun replaced(
        kind: ReaderKind,
        ref: ChapterRef,
        content: ChapterContent,
    ): ChapterContent {
        val replace = host.services.replace
        val text = content.text
        if (kind != ReaderKind.Novel || replace == null || text.isNullOrEmpty()) return content
        return content.copy(text = replace.content(ref, text))
    }

    // A page of the chapter already on screen is shown in place, not loaded again; a novel has no page to show.
    private fun showPage(
        chapterId: String,
        page: Int?,
    ) {
        if (page == null) return
        val book = (host.current.body as? ReaderBody.Comic)?.book ?: return
        val pages =
            book.chapters
                .firstOrNull { it.chapterId == chapterId }
                ?.pages
                ?.size ?: return
        if (pages > 0) host.command(ReaderCommand.ShowPage(chapterId, page.coerceIn(0, pages - 1)))
    }

    // Names the chapter reached: the chapter itself on the title card when it is on, in a comic and in a novel, and the skipped read
    // chapters in a toast always.
    private fun announce(
        index: Int,
        skipped: Int,
        forward: Boolean,
    ) {
        val message = ChapterNavigator.skippedMessage(skipped)
        if (message != null) host.toast(message, ReaderToastIcon.SkippedChapters)
        if (!host.settings.comics.chapterTitleCard) return
        facts.chapterAt(index)?.let { host.arrive(it, forward) }
    }
}
