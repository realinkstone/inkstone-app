package moe.boundless.feature.reader.sheets.chapters

import moe.boundless.core.model.SourceChapter
import kotlin.math.floor

/**
 * Chapter indices ordered by reading position: number ascending, ties in source order. A stable order, so a repeated number always
 * resolves the same way. The reader's own list is already sorted this way, so for it an index is its own reading rank.
 */
internal fun readingOrder(chapters: List<SourceChapter>): List<Int> =
    chapters.indices.sortedWith(compareBy<Int> { chapters[it].number }.thenBy { it })

/**
 * The one rule for which chapter represents a repeated number (ported from `canonicalChapterIndices`), shared in spirit with the
 * series page so both show the same chapter. Returns the indices into [chapters] that survive. The last occurrence in reading
 * order wins. A number of 0 is what a source with no chapter numbers reports, so those chapters are never merged. With
 * [wholeNumber], 5, 5.1 and 5.2 form one group and a plain whole number beats a .x sibling. The sheet never lets the open chapter
 * stand for its own group (`resumeWinsGroup` is false there), so there is no preferred index.
 */
internal fun canonicalChapterIndices(
    chapters: List<SourceChapter>,
    wholeNumber: Boolean,
): Set<Int> {
    val winner = HashMap<Double, Int>()
    val hasWhole = HashSet<Double>()
    val kept = HashSet<Int>()
    for (i in readingOrder(chapters)) {
        val number = chapters[i].number
        if (number <= 0.0) {
            kept.add(i)
            continue
        }
        if (!wholeNumber) {
            winner[number] = i
            continue
        }
        val whole = floor(number)
        if (number == whole) {
            winner[whole] = i
            hasWhole.add(whole)
        } else if (whole !in hasWhole) {
            winner[whole] = i
        }
    }
    kept.addAll(winner.values)
    return kept
}
