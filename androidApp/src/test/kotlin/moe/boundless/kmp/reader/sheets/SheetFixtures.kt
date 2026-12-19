package moe.boundless.kmp.reader.sheets

import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.MarksChapter
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.feature.reader.ChapterPagesState
import moe.boundless.feature.reader.ChapterPagesView
import moe.boundless.feature.reader.ChapterSheetRow

/** Rows, marks and a Pages tab for the tests of the sheets' pure rules. */
internal object SheetFixtures {
    fun row(
        id: String = "c1",
        label: String = "Chapter 1",
        numberText: String = "1",
        isRead: Boolean = false,
        isCurrent: Boolean = false,
        lockedCountdown: String? = null,
        scanlator: String? = null,
        time: Long? = null,
    ): ChapterSheetRow = ChapterSheetRow(id, label, numberText, isRead, isCurrent, lockedCountdown, scanlator, time)

    fun view(
        position: Int = 3,
        count: Int = 40,
        previousId: String? = "c2",
        nextId: String? = "c4",
    ): ChapterPagesView = ChapterPagesView("c3", "Chapter 3", position, count, previousId, nextId, ChapterPagesState.Loading)

    val chapters: List<MarksChapter> =
        listOf(MarksChapter("c1", "Chapter 1"), MarksChapter("c2", "The Storm"), MarksChapter("c3", "Chapter 3"))

    fun mark(
        id: String,
        chapterId: String = "c1",
        kind: MarkKind = MarkKind.Highlight,
        quote: String = "a quoted line",
        note: String = "",
        paragraph: Int = 0,
        created: Long = 1_000L,
    ): NovelMark =
        NovelMark(
            id = id,
            chapterId = chapterId,
            kind = kind,
            quote = quote,
            note = note,
            paragraph = paragraph,
            color = MarkColor.Yellow,
            createdAtEpochMillis = created,
        )
}
