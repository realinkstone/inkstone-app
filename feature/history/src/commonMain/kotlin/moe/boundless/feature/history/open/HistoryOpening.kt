package moe.boundless.feature.history.open

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.feature.history.HistoryDestination
import moe.boundless.feature.history.grouping.HistoryModel

/**
 * The holder's side of opening a title: it runs a [TitleOpener] for a record, turns the outcome into a navigation request, a
 * message or the question "Which chapter?", and answers the question. It works on the holder's model from the holder's lane, and
 * tells the holder what to publish through [request], [tell] and [changed].
 *
 * One open runs at a time, as the Flutter reopen does: a second tap while one is fetching is ignored, so two quick taps cannot
 * open two readers.
 */
internal class HistoryOpening(
    private val model: HistoryModel,
    private val opener: TitleOpener,
    private val request: (HistoryDestination) -> Unit,
    private val tell: (text: String, isError: Boolean) -> Unit,
    private val changed: () -> Unit,
) {
    private var opening = false

    /** Reopens [record] the way [mode] says. A null record is a row that is not listed, and nothing happens. */
    suspend fun open(
        record: HistoryRecord?,
        mode: OpenMode,
    ) {
        if (record == null || opening) return
        opening = true
        try {
            val source = model.installed.orEmpty().firstOrNull { it.id == record.series.sourceId }
            val rules = model.gate?.rules ?: ContentRules()
            when (val outcome = opener.open(OpenRequest(record, mode, source, rules))) {
                is OpenOutcome.Chapter -> request(HistoryDestination.OpenChapter(outcome.chapter))
                is OpenOutcome.Failed -> tell(outcome.message, true)
                is OpenOutcome.Question -> ask(record, outcome)
            }
        } finally {
            opening = false
        }
    }

    /** The reader picked [chapterId] in the question. It opens from the top. Anything the question did not offer is ignored. */
    fun choose(chapterId: String) {
        val series = model.choiceSeries ?: return
        val question = model.chapterChoices ?: return
        if (question.choices.none { it.chapterId == chapterId }) return
        forget()
        request(HistoryDestination.OpenChapter(ChapterRef(series, chapterId)))
    }

    /** The question was closed without an answer. */
    fun dismiss() {
        forget()
        changed()
    }

    private fun ask(
        record: HistoryRecord,
        outcome: OpenOutcome.Question,
    ) {
        model.chapterChoices = outcome.choices
        model.choiceSeries = record.series
        changed()
    }

    private fun forget() {
        model.chapterChoices = null
        model.choiceSeries = null
    }
}
