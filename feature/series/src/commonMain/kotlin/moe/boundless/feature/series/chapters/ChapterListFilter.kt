package moe.boundless.feature.series.chapters

import moe.boundless.core.model.SourceChapter
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.truncate

/** Past this a whole number no longer prints exactly through a Long. */
private const val EXACT_WHOLE_LIMIT = 1.0e15

/**
 * Chapter indices ordered by reading position: number ascending, ties in source order. A stable order, so a repeated number
 * always resolves the same way.
 */
internal fun readingOrder(chapters: List<SourceChapter>): List<Int> =
    chapters.indices.sortedWith(compareBy<Int> { chapters[it].number }.thenBy { it })

/**
 * The one rule for which chapter represents a repeated number. Returns the indices into [chapters] that survive.
 *
 * The last occurrence in reading order wins. A number of 0 is what a source with no chapter numbers reports, so those chapters
 * are never merged. With [wholeNumber], 5, 5.1 and 5.2 form one group and a plain whole number beats a .x sibling; the page
 * leaves it off until the downloads slice. [preferred] is the chapter the reader will resume at: it represents its own group.
 */
internal fun canonicalChapterIndices(
    chapters: List<SourceChapter>,
    wholeNumber: Boolean = false,
    preferred: Int? = null,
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
    if (preferred != null && preferred in chapters.indices) {
        val number = chapters[preferred].number
        if (number > 0.0) {
            winner[if (wholeNumber) floor(number) else number]?.let { kept.remove(it) }
            kept.add(preferred)
        }
    }
    return kept
}

/** Whether merging duplicates would remove anything from [chapters]. */
internal fun hasDuplicateChapters(
    chapters: List<SourceChapter>,
    wholeNumber: Boolean = false,
): Boolean = canonicalChapterIndices(chapters, wholeNumber).size < chapters.size

/** The distinct scanlation groups of [chapters], most chapters first, then by name ignoring case. Blank groups are ignored. */
internal fun chapterScanlators(chapters: List<SourceChapter>): List<String> {
    val counts = LinkedHashMap<String, Int>()
    for (chapter in chapters) {
        val group = chapter.scanlator?.trim()
        if (group.isNullOrEmpty()) continue
        counts[group] = (counts[group] ?: 0) + 1
    }
    return counts.keys.sortedWith(compareByDescending<String> { counts.getValue(it) }.thenBy { it.lowercase() })
}

/** The distinct languages of [chapters], most chapters first, then by code. Chapters with no language are ignored. */
internal fun chapterLanguages(chapters: List<SourceChapter>): List<String> {
    val counts = LinkedHashMap<String, Int>()
    for (chapter in chapters) {
        val language = chapter.language ?: continue
        counts[language] = (counts[language] ?: 0) + 1
    }
    return counts.keys.sortedWith(compareByDescending<String> { counts.getValue(it) }.thenBy { it })
}

/** A chapter number as a reader writes it: 12, 12.5. */
internal fun chapterNumberText(number: Double): String =
    if (number.isFinite() && abs(number) < EXACT_WHOLE_LIMIT &&
        number == truncate(number)
    ) {
        number.toLong().toString()
    } else {
        number.toString()
    }

/**
 * The chapters a list shows, as indices into the untouched [chapters] in the order of [order], so every caller that indexes
 * the original list keeps working.
 *
 * [order] is the unfiltered display order. [resumeIndex] is the chapter the reader is on or will resume at: hide read keeps
 * it, every unread chapter and everything after it in reading order, and merging lets it represent its own group unless
 * [resumeWinsGroup] is false. With no [resumeIndex] every read chapter goes. [query] matches a chapter's name or its exact
 * number, [scanlator] limits the list to one group and [language] to one language, both before duplicates are merged.
 */
internal fun filterChapterIndices(
    chapters: List<SourceChapter>,
    order: List<Int>,
    isRead: (SourceChapter) -> Boolean,
    resumeIndex: Int? = null,
    hideRead: Boolean = false,
    mergeDuplicates: Boolean = false,
    mergeWholeNumbers: Boolean = false,
    resumeWinsGroup: Boolean = true,
    query: String = "",
    scanlator: String? = null,
    language: String? = null,
): List<Int> {
    val needle = query.trim().lowercase()
    val rank = IntArray(chapters.size)
    if (hideRead && resumeIndex != null) {
        readingOrder(chapters).forEachIndexed { position, index -> rank[index] = position }
    }
    val resumeRank = if (hideRead && resumeIndex != null && resumeIndex in chapters.indices) rank[resumeIndex] else null

    fun matches(i: Int): Boolean {
        val chapter = chapters[i]
        if (scanlator != null && chapter.scanlator?.trim() != scanlator) return false
        if (language != null && chapter.language != language) return false
        if (needle.isNotEmpty() && !chapter.name.lowercase().contains(needle) && chapterNumberText(chapter.number) != needle) return false
        if (hideRead && i != resumeIndex && isRead(chapter) && (resumeRank == null || rank[i] < resumeRank)) return false
        return true
    }

    var indices = order.filter(::matches)
    if (mergeDuplicates || mergeWholeNumbers) {
        // Merged among the matching chapters in source order, so a group chip's own copy wins and the display order cannot
        // flip a tie.
        val matched = indices.sorted()
        val kept =
            canonicalChapterIndices(
                chapters = matched.map { chapters[it] },
                wholeNumber = mergeWholeNumbers,
                preferred = if (resumeIndex == null || !resumeWinsGroup) null else matched.indexOf(resumeIndex),
            )
        val survivors = kept.mapTo(HashSet()) { matched[it] }
        indices = indices.filter { it in survivors }
    }
    return indices
}
