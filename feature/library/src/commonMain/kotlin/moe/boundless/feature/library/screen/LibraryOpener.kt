package moe.boundless.feature.library.screen

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.library.ChapterChoice
import moe.boundless.core.model.library.ChapterChoices
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.ReadingAnchor
import moe.boundless.core.model.library.ResumeResolver
import moe.boundless.core.model.library.ResumeTarget
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.feature.library.LibraryDestination

/**
 * Opens the chapter a title should continue at (design section 9, the Library's copy of the title opener). It takes the newest
 * history row of the title, fetches the live chapter list through the runtime, checks the source and the content rules, and
 * resolves the row against the list: the chapter after a finished one, or a question when the row cannot be pinned to one chapter.
 * A title with no history opens its page. A source that is gone, off or locked, and a title the rules hide, are a message.
 *
 * Everything but the stores' own calls runs on the holder's lane. One open runs at a time: a second tap meanwhile is ignored.
 */
internal class LibraryOpener(
    private val model: LibraryModel,
    private val history: ReadingHistory,
    private val readMarks: ReadMarks,
    private val pages: LibraryPages,
    private val runtime: SourceRuntime,
    private val ids: IdSequence,
    private val scope: CoroutineScope,
    private val lane: CoroutineDispatcher,
    private val notify: (text: String, isError: Boolean) -> Unit,
    private val onChanged: () -> Unit,
) {
    private var opening = false

    /** The Continue card of [series] was tapped. */
    fun resume(series: SeriesRef) {
        if (opening) return
        opening = true
        scope.launch(lane) {
            try {
                open(series)
            } finally {
                opening = false
            }
        }
    }

    /** The reader picked [chapterId] in the question. It opens from the top. */
    fun choose(chapterId: String) {
        val series = model.choiceSeries ?: return
        val question = model.chapterChoices ?: return
        if (question.choices.none { it.chapterId == chapterId }) return
        model.chapterChoices = null
        model.choiceSeries = null
        request(LibraryDestination.OpenChapter(ChapterRef(series, chapterId)))
    }

    /** The question was closed without an answer. */
    fun dismiss() {
        model.chapterChoices = null
        model.choiceSeries = null
        onChanged()
    }

    private fun request(destination: LibraryDestination) {
        model.navRequest = NavRequest(ids.next(), destination)
        onChanged()
    }

    private suspend fun open(series: SeriesRef) {
        val newest = history.recordsFor(series).firstOrNull()
        if (newest == null) {
            request(LibraryDestination.OpenSeries(series))
            return
        }
        val source = model.installed.firstOrNull { it.id == series.sourceId } ?: return notify(LibraryTexts.SOURCE_MISSING, true)
        if (!source.enabled) return notify(LibraryTexts.SOURCE_OFF, true)
        if (model.rules.isSourceLocked(source)) return notify(LibraryTexts.SOURCE_LOCKED, true)
        val row = (pages.rows(listOf(series)) as? Outcome.Success)?.value?.firstOrNull()
        val title = row?.title ?: newest.title
        if (model.rules.actionFor(series, source, row?.contentRating ?: newest.contentRating, row?.genres.orEmpty()) ==
            ContentAction.Hide
        ) {
            return notify(LibraryTexts.HIDDEN, true)
        }
        val client =
            when (val loaded = runtime.clientFor(series.sourceId)) {
                is Outcome.Failure -> return notify(loaded.error.message, true)
                is Outcome.Success -> loaded.value
            }
        val chapters =
            when (val listed = client.chapters(series.mangaId)) {
                is Outcome.Failure -> return notify(listed.error.message, true)
                is Outcome.Success -> listed.value
            }
        if (chapters.isEmpty()) return notify(LibraryTexts.noChapters(title), true)
        val read = readMarks.observe(series).first().readChapterIds
        val anchor = anchorOf(newest)
        val target = ResumeResolver.resumeTarget(anchor, chapters) { it in read }
        val index = target.index
        if (index != null) {
            request(LibraryDestination.OpenChapter(ChapterRef(series, chapters[index].id)))
        } else {
            model.chapterChoices = choicesOf(title, anchor, chapters, target)
            model.choiceSeries = series
            onChanged()
        }
    }

    private fun anchorOf(row: HistoryRecord): ReadingAnchor =
        ReadingAnchor(
            chapterId = row.chapterId,
            chapterNumber = row.chapterNumber,
            chapterLabel = row.chapterLabel,
            chapterIndex = row.chapterIndex,
            progressFraction = row.progressFraction,
            timestampEpochMillis = row.timestampEpochMillis,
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
