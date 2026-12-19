package moe.boundless.feature.history.open

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.library.ChapterChoice
import moe.boundless.core.model.library.ChapterChoices
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.ReadingAnchor
import moe.boundless.core.model.library.ResumeResolver
import moe.boundless.core.model.library.ResumeTarget
import moe.boundless.core.model.raisedContentRating
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.sources.runtime.SourceRuntime

/** Which of the two ways to reopen a record is wanted. */
internal enum class OpenMode {
    /** Exactly the saved chapter, finished or not (the Flutter `openHistoryEntry`). */
    Open,

    /** The Continue action: the chapter after a finished one (the Flutter `resumeHistoryEntry`). */
    Resume,
}

/** What to open: the [record] to reopen, and the facts about its source and the rules the open is judged by. */
internal class OpenRequest(
    val record: HistoryRecord,
    val mode: OpenMode,
    /** The installed source of the record, or null when it is not installed. */
    val source: InstalledSource?,
    /** The rules of the History surface (the Library's). */
    val rules: ContentRules,
)

/** How an open ended. */
internal sealed interface OpenOutcome {
    /** The chapter to open, from its saved place. The reader asks `ReadingHistory.positionOf` for the place. */
    data class Chapter(
        val chapter: ChapterRef,
    ) : OpenOutcome

    /** The saved chapter could not be pinned to one chapter: ask the reader which. */
    data class Question(
        val choices: ChapterChoices,
    ) : OpenOutcome

    /** Nothing opens. [message] is safe to show as written. */
    data class Failed(
        val message: String,
    ) : OpenOutcome
}

/**
 * Reopens a title from History (design section 9, the History copy of the title opener, not shared with the Library on purpose).
 * It checks the source and the content rules, fetches the live chapter list and the details through the runtime, and resolves
 * the saved chapter against the list: exactly as saved for [OpenMode.Open], one past a finished chapter for [OpenMode.Resume].
 * A record that cannot be pinned to one chapter becomes a question. Every failure is an [OpenOutcome.Failed] with a sentence;
 * nothing throws and a cancelled call propagates.
 */
internal class TitleOpener(
    private val runtime: SourceRuntime,
    private val readMarks: ReadMarks,
) {
    /** Runs the open described by [request]. */
    suspend fun open(request: OpenRequest): OpenOutcome {
        val record = request.record
        val source = request.source ?: return OpenOutcome.Failed(HistoryTexts.SOURCE_MISSING)
        if (!source.enabled) return OpenOutcome.Failed(HistoryTexts.SOURCE_OFF)
        if (request.rules.isSourceLocked(source)) return OpenOutcome.Failed(HistoryTexts.SOURCE_LOCKED)
        // The rating stored on the record settles the common case before anything is fetched.
        if (request.rules.actionFor(record.series, source, record.contentRating) == ContentAction.Hide) {
            return OpenOutcome.Failed(HistoryTexts.HIDDEN)
        }

        val client =
            when (val loaded = runtime.clientFor(record.series.sourceId)) {
                is Outcome.Failure -> return OpenOutcome.Failed(loaded.error.message)
                is Outcome.Success -> loaded.value
            }
        // Fetched together, as the Flutter reopen does: the details give the live rating for the same gate a fresh open runs.
        val (listed, detailed) =
            coroutineScope {
                val chapters = async { client.chapters(record.series.mangaId) }
                val details = async { client.details(record.series.mangaId) }
                chapters.await() to details.await()
            }
        val chapters =
            when (listed) {
                is Outcome.Failure -> return OpenOutcome.Failed(listed.error.message)
                is Outcome.Success -> listed.value
            }
        val details =
            when (detailed) {
                is Outcome.Failure -> return OpenOutcome.Failed(detailed.error.message)
                is Outcome.Success -> detailed.value
            }
        val rating = raisedContentRating(record.contentRating, details.contentRating)
        if (request.rules.actionFor(record.series, source, rating, details.tags) == ContentAction.Hide) {
            return OpenOutcome.Failed(HistoryTexts.HIDDEN)
        }
        if (chapters.isEmpty()) return OpenOutcome.Failed(HistoryTexts.noChapters(record.title))

        val anchor = anchorOf(record)
        val target =
            when (request.mode) {
                OpenMode.Open -> {
                    ResumeResolver.openTarget(anchor, chapters)
                }

                OpenMode.Resume -> {
                    val read = readMarks.observe(record.series).first().readChapterIds
                    ResumeResolver.resumeTarget(anchor, chapters) { it in read }
                }
            }
        val index = target.index
        if (index != null) return OpenOutcome.Chapter(ChapterRef(record.series, chapters[index].id))
        return OpenOutcome.Question(choicesOf(record.title, anchor, chapters, target))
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

    /** The question: the chapters the label matched when several did, else the whole list with the closest highlighted. */
    private fun choicesOf(
        title: String,
        anchor: ReadingAnchor,
        chapters: List<SourceChapter>,
        target: ResumeTarget,
    ): ChapterChoices {
        val ambiguous = target.candidates.size > 1
        val offered = if (ambiguous) target.candidates else chapters.indices.toList()
        return ChapterChoices(
            seriesTitle = title,
            savedLabel = anchor.chapterLabel,
            ambiguous = ambiguous,
            choices = offered.map { ChapterChoice(chapters[it].id, chapters[it].labelAt(it)) },
            highlightChapterId = target.nearest?.let { chapters[it].id },
        )
    }
}
