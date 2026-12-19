package moe.boundless.core.model.reader.novel

import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle

/** What a mark of a novel is. */
public enum class MarkKind {
    Highlight,
    Note,
    Bookmark,
}

/**
 * A highlight, a note or a bookmark in a novel chapter, anchored by its text, not by a position (the Flutter `NovelMark`): the
 * quoted text, the 24 characters before it, which occurrence of the quote it is, and the paragraph it was made in. The anchor
 * survives a change of font, size, window or a re fetch of the chapter, and a mark whose text is gone is listed unlocated.
 */
public data class NovelMark(
    val id: String,
    val chapterId: String,
    val kind: MarkKind = MarkKind.Highlight,
    /** The marked text, whitespace collapsed. For a bookmark the excerpt of the line it sits on. */
    val quote: String = "",
    /** Up to 24 characters of the collapsed text just before the quote, to tell repeated quotes apart. */
    val prefix: String = "",
    /** How many identical quotes come before this one in its paragraph. */
    val occurrence: Int = 0,
    val paragraph: Int = 0,
    /** How far through the chapter the mark is, 0 to 1, for sorting and for jumping into a chapter that is not open. */
    val progress: Double = 0.0,
    val color: MarkColor = MarkColor.Yellow,
    val style: MarkStyle = MarkStyle.Highlighter,
    val note: String = "",
    val createdAtEpochMillis: Long = 0L,
    val updatedAtEpochMillis: Long = 0L,
) {
    /** Limits of the store. */
    public companion object {
        /** The longest note, in characters. */
        public const val NOTE_MAX: Int = 5000

        /** The most marks one title keeps. */
        public const val MAX_PER_TITLE: Int = 5000
    }
}
