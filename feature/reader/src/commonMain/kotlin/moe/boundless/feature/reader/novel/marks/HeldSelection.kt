package moe.boundless.feature.reader.novel.marks

import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.session.ReaderHost

/** The text selected in one paragraph of a chapter, with the paragraphs it was selected in. */
internal class SelectedText(
    val chapterId: String,
    val paragraphs: List<String>,
    val paragraph: Int,
    val start: Int,
    val end: Int,
)

/**
 * The selection the platform last reported. It is held here and nowhere else (the state has no field for it): `Selection` says
 * where it is, and a later `AddHighlight`, `AddNote` or `ShareAsCard` works on it. It belongs to the text it was made in, so a
 * chapter change, or a text that was laid out again with other paragraphs (First Line Indent moves every offset), drops it.
 * Used on the lane only.
 */
internal class HeldSelection(
    private val host: ReaderHost,
) {
    private var held: SelectedText? = null

    /** Keeps the selection of [event], or forgets it when the paragraph is -1. */
    fun hold(event: ReaderEvent.Selection) {
        val text = (host.current.body as? ReaderBody.Novel)?.text
        held =
            if (text == null || event.paragraph < 0) {
                null
            } else {
                SelectedText(text.chapterId, text.paragraphs, event.paragraph, event.start, event.end)
            }
    }

    /** The selection, when the text it was made in is still the text on screen. */
    fun current(): SelectedText? {
        val selected = held ?: return null
        val text = (host.current.body as? ReaderBody.Novel)?.text
        if (text == null || text.chapterId != selected.chapterId || text.paragraphs !== selected.paragraphs) {
            held = null
            return null
        }
        return selected
    }

    fun clear() {
        held = null
    }
}
