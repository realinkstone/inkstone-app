package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.novel.ProseMatch
import moe.boundless.feature.reader.NovelText

/** The stretch of a paragraph the voice is on while Read Aloud runs: [start] and [end] are UTF-16 units of the paragraph. */
internal data class ReadingRange(
    val paragraph: Int,
    val start: Int,
    val end: Int,
)

/**
 * Keeps the decorations of the chapter on screen and rebuilds them only when the text, the marks, the hits or the page tone changed.
 * Placing marks reads the whole chapter once, so it is not repeated for a change of the current hit or of the scroll.
 */
internal class DecorationCache {
    private var paragraphs: List<String>? = null
    private var marks: List<NovelMark>? = null
    private var matches: List<ProseMatch>? = null
    private var current = NONE
    private var dark = false
    private var reading: ReadingRange? = null

    /** The decorations to draw now. */
    var set: DecorationSet = DecorationSet.None
        private set

    /** Brings the set up to date with [text] on a [darkPage] or a light one. Returns whether it changed. */
    fun update(
        text: NovelText,
        darkPage: Boolean,
        readingNow: ReadingRange? = null,
    ): Boolean {
        val same =
            paragraphs === text.paragraphs &&
                (marks === text.marks || marks == text.marks) &&
                (matches === text.matches || matches == text.matches) &&
                current == text.currentMatch &&
                dark == darkPage &&
                reading == readingNow
        if (same) return false
        paragraphs = text.paragraphs
        marks = text.marks
        matches = text.matches
        current = text.currentMatch
        dark = darkPage
        reading = readingNow
        val next =
            if (text.marks.isEmpty() && text.matches.isEmpty() && readingNow == null) {
                DecorationSet(emptyMap(), emptyMap(), darkPage)
            } else {
                DecorationSet(
                    Decorations.ofChapter(text.paragraphs, text.marks, text.matches, text.currentMatch, readingNow),
                    text.marks.filter { it.kind != MarkKind.Bookmark }.associateBy { it.id },
                    darkPage,
                )
            }
        val changed = next.byParagraph != set.byParagraph || next.marks != set.marks || next.darkPage != set.darkPage
        set = next
        return changed
    }

    private companion object {
        const val NONE = -2
    }
}
