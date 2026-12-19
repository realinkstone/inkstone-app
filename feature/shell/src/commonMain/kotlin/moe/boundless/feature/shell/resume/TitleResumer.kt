package moe.boundless.feature.shell.resume

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.ReadingAnchor
import moe.boundless.core.model.library.ResumeResolver
import moe.boundless.core.model.raisedContentRating
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.sources.runtime.SourceRuntime

/** Where a resume ends. The shell has no message or chooser of its own, so every way out is a page. */
internal sealed interface ResumeOutcome {
    /** The chapter to open, from its saved place. The reader asks `ReadingHistory.positionOf` for the place. */
    data class Chapter(
        val chapter: ChapterRef,
    ) : ResumeOutcome

    /** The page of the title: it asks the chapter question, explains a missing source and blocks a hidden title itself. */
    data class SeriesPage(
        val series: SeriesRef,
    ) : ResumeOutcome
}

/**
 * Resumes a title from the shell (design section 9, the shell's copy of the title opener, not shared with the Library or History on
 * purpose). It checks the source and the content rules, fetches the live chapter list and the details through the runtime, and
 * resolves the newest record against the list, one past a finished chapter. Whatever stops it, a source that is gone, off or
 * locked, a title the rules hide, a failed fetch, a list with no chapters, a record that cannot be pinned to one chapter, ends on
 * the title's page. Nothing throws and a cancelled call propagates.
 */
internal class TitleResumer(
    private val runtime: SourceRuntime,
    private val readMarks: ReadMarks,
) {
    /** Resumes [record], whose installed [source] is null when it is not installed, under [rules] (the Library surface's). */
    suspend fun resume(
        record: HistoryRecord,
        source: InstalledSource?,
        rules: ContentRules,
    ): ResumeOutcome {
        val series = record.series
        val page = ResumeOutcome.SeriesPage(series)
        if (source == null || !source.enabled || rules.isSourceLocked(source)) return page
        // The rating stored on the record settles the common case before anything is fetched.
        if (rules.actionFor(series, source, record.contentRating) == ContentAction.Hide) return page

        val client = (runtime.clientFor(series.sourceId) as? Outcome.Success)?.value ?: return page
        // Fetched together, as the Flutter reopen does: the details give the live rating for the same gate a fresh open runs.
        val (listed, detailed) =
            coroutineScope {
                val chapters = async { client.chapters(series.mangaId) }
                val details = async { client.details(series.mangaId) }
                chapters.await() to details.await()
            }
        val chapters = (listed as? Outcome.Success)?.value ?: return page
        val details = (detailed as? Outcome.Success)?.value ?: return page
        val rating = raisedContentRating(record.contentRating, details.contentRating)
        if (rules.actionFor(series, source, rating, details.tags) == ContentAction.Hide) return page
        if (chapters.isEmpty()) return page

        val read = readMarks.observe(series).first().readChapterIds
        val index = ResumeResolver.resumeTarget(anchorOf(record), chapters) { it in read }.index ?: return page
        return ResumeOutcome.Chapter(ChapterRef(series, chapters[index].id))
    }

    private fun anchorOf(record: HistoryRecord): ReadingAnchor =
        ReadingAnchor(
            chapterId = record.chapterId,
            chapterNumber = record.chapterNumber,
            chapterLabel = record.chapterLabel,
            chapterIndex = record.chapterIndex,
            progressFraction = record.progressFraction,
            timestampEpochMillis = record.timestampEpochMillis,
        )
}
