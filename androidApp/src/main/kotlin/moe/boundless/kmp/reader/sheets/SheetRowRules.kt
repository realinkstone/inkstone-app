package moe.boundless.kmp.reader.sheets

import moe.boundless.feature.reader.ChapterSheetRow

/** What a chapter row says about its chapter, in the order a screen reader speaks it. */
internal enum class RowFact {
    Current,
    Read,
    Unread,
    Locked,
}

/** The mark before the label of a chapter row. */
internal enum class RowMark {
    /** The chapter on screen. */
    Current,

    /** A chapter already read. */
    Read,

    /** Nothing, but the room stays so the labels align. */
    None,
}

/** What the chapter sheet decides about its rows and its count, apart from drawing (ported from `_ChapterRow` and `_headerRow`). Pure. */
internal object SheetRowRules {
    /** Rows before the current one that stay in view above it when the sheet scrolls to it. */
    const val CONTEXT_ROWS: Int = 3

    private const val META_SEPARATOR = " · "

    /** The mark of [row]: the chapter on screen wins over a read check. */
    fun mark(row: ChapterSheetRow): RowMark =
        when {
            row.isCurrent -> RowMark.Current
            row.isRead -> RowMark.Read
            else -> RowMark.None
        }

    /** The facts a screen reader speaks for [row]. */
    fun facts(row: ChapterSheetRow): List<RowFact> =
        buildList {
            if (row.isCurrent) add(RowFact.Current)
            add(if (row.isRead) RowFact.Read else RowFact.Unread)
            if (row.lockedCountdown != null) add(RowFact.Locked)
        }

    /** The parts of the line under the label: the chapter number, the release date, then the group. A blank part is left out. */
    fun meta(
        row: ChapterSheetRow,
        numberLabel: String?,
        dateText: String?,
    ): List<String> = listOfNotNull(numberLabel, dateText, row.scanlator).filter { it.isNotBlank() }

    /** The line under the label, or null when the row has nothing to put there. */
    fun metaLine(
        row: ChapterSheetRow,
        numberLabel: String?,
        dateText: String?,
    ): String? = meta(row, numberLabel, dateText).takeIf { it.isNotEmpty() }?.joinToString(META_SEPARATOR)

    /** The chapter number to print before the label, or null when the source gave none. */
    fun numberText(row: ChapterSheetRow): String? = row.numberText.takeIf { it.isNotBlank() }

    /** Whether the label is dimmed: a read chapter that is not the one on screen. */
    fun dimmed(row: ChapterSheetRow): Boolean = row.isRead && !row.isCurrent

    /** The first row to show so that [currentRow] has [CONTEXT_ROWS] rows above it, or 0 when there is no such row in [rowCount]. */
    fun firstVisibleFor(
        currentRow: Int,
        rowCount: Int,
    ): Int = if (currentRow in 0 until rowCount) (currentRow - CONTEXT_ROWS).coerceAtLeast(0) else 0

    /**
     * The number the header shows beside the title: how many rows are listed, and out of how many chapters when a search or Hide
     * Read narrows the list. [total] is the chapters of the reader's list, or null when it is not known.
     */
    fun count(
        shown: Int,
        total: Int?,
        narrowed: Boolean,
    ): SheetCount = SheetCount(shown, total?.takeIf { narrowed && it >= shown })

    /** The text of the confirm alert, as a choice the view words: with the place of the chapter when it is known. */
    fun markQuestion(
        label: String,
        position: Int?,
        count: Int?,
    ): MarkQuestion = MarkQuestion(label, position?.takeIf { count != null && it in 0 until count }, count)
}

/** A count for the header: [shown] rows, of [total] when the list is narrowed. */
internal data class SheetCount(
    val shown: Int,
    val total: Int?,
)

/** The question before chapters are marked read. [position] counts from 0 and is null when the place of the chapter is not known. */
internal data class MarkQuestion(
    val label: String,
    val position: Int?,
    val count: Int?,
)
