package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.reader.novel.MarkAnchors
import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.data.reader.NovelMarkChange
import moe.boundless.data.reader.NovelMarkDraft
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.session.ReaderHost

/**
 * Making, changing and removing marks (ported from `createMarksFromSelection`, `ProseSelectionActions` and the mark editor's
 * writes). Highlight and Note work on the held selection, in the colour and style the reading settings name; a note is trimmed,
 * and a blank one makes nothing, as the Flutter editor returns nothing for it. The selection is taken before the write is
 * awaited, so a selection made while it runs is not cleared by it. Marks are the reader's notes and not history, so incognito
 * stops none of this. A refused write, or a title that holds as many marks as it can, is a message in the store's own words.
 * Used on the lane only.
 */
internal class MarkEditing(
    private val host: ReaderHost,
    private val selection: HeldSelection,
) {
    /** The Highlight action of the selection menu. */
    suspend fun highlight() = make(note = "")

    /** The Note action: [text] is what the editor returned. The selection is dismissed whether or not a note was written. */
    suspend fun note(text: String) {
        val note = text.trim()
        if (note.isEmpty()) {
            selection.clear()
            return
        }
        make(note)
    }

    /** A new colour, style or note for a mark. A field that is null stays as it is, and nothing is written when all three are. */
    suspend fun edit(event: ReaderEvent.EditMark) {
        if (event.color == null && event.style == null && event.note == null) return
        val change = NovelMarkChange(color = event.color, style = event.style, note = event.note)
        refuse(host.services.marks.edit(event.markId, change))
    }

    suspend fun remove(markId: String) {
        refuse(host.services.marks.remove(markId))
    }

    private suspend fun make(note: String) {
        val chosen = selection.current() ?: return
        selection.clear()
        val anchor = MarkAnchors.build(chosen.paragraphs, chosen.paragraph, chosen.start, chosen.end) ?: return
        val look = host.settings.novels
        val place = ProseAnchor(chosen.paragraph, chosen.start)
        val draft =
            NovelMarkDraft(
                chapterId = chosen.chapterId,
                quote = anchor.quote,
                prefix = anchor.prefix,
                occurrence = anchor.occurrence,
                paragraph = anchor.paragraph,
                progress = ProseDocument(chosen.paragraphs).fractionOf(place),
                color = look.markColor,
                style = look.markStyle,
                note = note,
            )
        refuse(host.services.marks.add(host.chapter.series, draft))
    }

    // A failed write is the one thing the reader must hear about; a success is seen in the text.
    private fun refuse(outcome: Outcome<*>) {
        if (outcome is Outcome.Failure) host.message(outcome.error.message, isError = true)
    }
}
