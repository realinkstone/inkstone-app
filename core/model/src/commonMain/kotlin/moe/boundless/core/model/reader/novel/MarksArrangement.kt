package moe.boundless.core.model.reader.novel

/** A chapter the marks sheet can name and open: its id and the label the reader shows for it. The list's order is reading order. */
public data class MarksChapter(
    val id: String,
    val label: String,
)

/** The tabs of the marks sheet. */
public enum class MarksTab {
    All,
    Highlights,
    Notes,
    Bookmarks,
}

/** How the marks sheet orders its rows. */
public enum class MarksSort {
    /** Reading order of the chapters, then the place in the chapter. */
    Chapter,

    /** Newest first. */
    Time,
}

/**
 * What the marks sheet shows and which rows can do what (ported from `novel_marks_sheet.dart`): the tab, the sort and the
 * search are the view's own state, and this decides the rows from them, so both platforms list the same marks in the same order.
 */
public object MarksArrangement {
    /** Whether [mark] belongs on [tab]. A note is also a highlight; a bookmark is neither. */
    public fun inTab(
        mark: NovelMark,
        tab: MarksTab,
    ): Boolean =
        when (tab) {
            MarksTab.All -> true
            MarksTab.Highlights -> mark.kind != MarkKind.Bookmark
            MarksTab.Notes -> mark.kind == MarkKind.Note
            MarksTab.Bookmarks -> mark.kind == MarkKind.Bookmark
        }

    /**
     * The marks of [tab] that match [query] (the text, the note or the chapter name, any case), in [sort] order. [chapters] is the
     * title's chapters in reading order; a mark of a chapter that is not listed sorts after the listed ones, by chapter id.
     */
    public fun arrange(
        marks: List<NovelMark>,
        tab: MarksTab,
        sort: MarksSort,
        chapters: List<MarksChapter>,
        query: String = "",
    ): List<NovelMark> {
        val order = HashMap<String, Int>()
        val labels = HashMap<String, String>()
        chapters.forEachIndexed { index, chapter ->
            order[chapter.id] = index
            labels[chapter.id] = chapter.label.lowercase()
        }
        val needle = query.trim().lowercase()
        val shown =
            marks.filter { mark ->
                inTab(mark, tab) &&
                    (
                        needle.isEmpty() ||
                            mark.quote.lowercase().contains(needle) ||
                            mark.note.lowercase().contains(needle) ||
                            (labels[mark.chapterId] ?: "").contains(needle)
                    )
            }
        return when (sort) {
            MarksSort.Time -> shown.sortedWith(::newestFirst)
            MarksSort.Chapter -> shown.sortedWith { a, b -> byChapter(a, b, order, chapters.size) }
        }
    }

    /** The label of the chapter [chapterId] in [chapters], or null when it cannot be opened (the view says it is unavailable). */
    public fun chapterLabel(
        chapterId: String,
        chapters: List<MarksChapter>,
    ): String? = chapters.firstOrNull { it.id == chapterId }?.label

    /** Whether the row at [index] of [shown] starts a chapter group in the By Chapter sort. */
    public fun startsGroup(
        shown: List<NovelMark>,
        index: Int,
    ): Boolean = index == 0 || shown[index - 1].chapterId != shown[index].chapterId

    /** A note is asked about before it is deleted; a plain highlight or a bookmark goes at once. */
    public fun deleteNeedsConfirm(mark: NovelMark): Boolean = mark.note.trim().isNotEmpty()

    /** Share as Card is offered for a mark with text to quote; a bookmark has none. */
    public fun canShareCard(mark: NovelMark): Boolean = mark.kind != MarkKind.Bookmark && mark.quote.trim().isNotEmpty()

    private fun newestFirst(
        a: NovelMark,
        b: NovelMark,
    ): Int =
        if (a.createdAtEpochMillis != b.createdAtEpochMillis) {
            b.createdAtEpochMillis.compareTo(a.createdAtEpochMillis)
        } else {
            a.id.compareTo(b.id)
        }

    private fun byChapter(
        a: NovelMark,
        b: NovelMark,
        order: Map<String, Int>,
        unlisted: Int,
    ): Int {
        val ca = order[a.chapterId] ?: unlisted
        val cb = order[b.chapterId] ?: unlisted
        if (ca != cb) return ca.compareTo(cb)
        if (ca == unlisted && a.chapterId != b.chapterId) return a.chapterId.compareTo(b.chapterId)
        if (a.paragraph != b.paragraph) return a.paragraph.compareTo(b.paragraph)
        return if (a.createdAtEpochMillis != b.createdAtEpochMillis) {
            a.createdAtEpochMillis.compareTo(b.createdAtEpochMillis)
        } else {
            a.id.compareTo(b.id)
        }
    }
}
