package moe.boundless.feature.reader.sheets.chapters

import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.reader.ChapterNumbers
import moe.boundless.core.model.reader.ChapterOrder
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.splitLockedChapterTitle
import moe.boundless.feature.reader.ChapterSheetRow
import moe.boundless.feature.reader.open.OpenResult

/** What narrows the list the sheet shows. */
internal data class ListingFilter(
    /** The search text as typed. It is trimmed and compared ignoring case. */
    val query: String = "",
    val hideRead: Boolean = false,
    /** The ids of the chapters read now. */
    val read: Set<String> = emptySet(),
    /** The place in the listing of the chapter on screen, which Hide Read keeps, or null when there is none. */
    val resume: Int? = null,
)

/**
 * The chapters a sheet can list (ported from `_entries` and `filterChapterIndices` of the Flutter sheet): the reader's list, in
 * reading order, once per chapter id. A source may repeat an id, and the sheet keys its rows and its stepper by the id, so a
 * repeat is left out and the first place wins, as the marks sheet does. Each chapter is labelled once, as the dock labels it (its
 * name, or "Chapter N" by its place in the source's own list when the name is blank), and its lock suffix is split off. The merge
 * of repeated numbers follows Skip Duplicated Chapters and Skip Sub Chapters of the comic settings, and the order follows Chapter
 * Order; both are read when the sheet opens. Pure.
 */
internal class ChapterListing private constructor(
    val entries: List<Entry>,
    val order: ChapterOrder,
    private val mergeDuplicates: Boolean,
    private val mergeWholeNumbers: Boolean,
) {
    /** One chapter with the text its row shows and is searched by. */
    class Entry(
        val chapter: SourceChapter,
        /** The label without the lock suffix. */
        val label: String,
        /** The source's countdown text of an early access chapter, or null. */
        val lockLabel: String?,
        val numberText: String,
        val labelKey: String,
        val scanlatorKey: String?,
    )

    private val places: Map<String, Int> = HashMap<String, Int>().also { map -> entries.forEachIndexed { i, e -> map[e.chapter.id] = i } }

    /** The listed chapters with nothing hiding any of them but the merge of repeated numbers, in reading order. */
    val listed: List<Int> by lazy { visible(ListingFilter()) }

    /** The place of [chapterId] in the listing, or -1. */
    fun indexOf(chapterId: String): Int = places[chapterId] ?: -1

    /**
     * The places the filters leave, in reading order. A search matches the label, the scanlator (ignoring case) or the exact number
     * text. Hide Read removes the read chapters before the one on screen and keeps that one, every unread chapter and everything
     * after it; with no chapter on screen every read chapter goes. Repeated numbers are merged among the chapters that matched.
     */
    fun visible(filter: ListingFilter): List<Int> {
        val needle = filter.query.trim().lowercase()
        val resume = filter.resume
        val hide = filter.hideRead
        // The listing is in reading order, so a place is its own rank.
        val resumeRank = if (hide && resume != null && resume in entries.indices) resume else null

        fun matches(i: Int): Boolean {
            val entry = entries[i]
            if (needle.isNotEmpty() && !entry.labelKey.contains(needle) &&
                entry.scanlatorKey?.contains(needle) != true && entry.numberText != needle
            ) {
                return false
            }
            if (hide && i != resume && entry.chapter.id in filter.read && (resumeRank == null || i < resumeRank)) return false
            return true
        }

        val matched = entries.indices.filter(::matches)
        if (!mergeDuplicates && !mergeWholeNumbers) return matched
        // Merged among the matching chapters in reading order, so the display order cannot flip a tie.
        val kept = canonicalChapterIndices(matched.map { entries[it].chapter }, wholeNumber = mergeWholeNumbers)
        return matched.filterIndexed { position, _ -> position in kept }
    }

    /** The rows for [places] (in reading order) in the order the sheet shows them. */
    fun rows(
        places: List<Int>,
        read: Set<String>,
        currentId: String?,
    ): List<ChapterSheetRow> {
        val shown = if (order == ChapterOrder.NewestFirst) places.asReversed() else places
        return shown.map { i ->
            val entry = entries[i]
            val chapter = entry.chapter
            ChapterSheetRow(
                chapterId = chapter.id,
                label = entry.label,
                numberText = entry.numberText,
                isRead = chapter.id in read,
                isCurrent = chapter.id == currentId,
                lockedCountdown = entry.lockLabel,
                scanlator = chapter.scanlator?.takeIf { it.isNotBlank() },
                timeEpochMillis = chapter.timeEpochMillis,
            )
        }
    }

    /** Builds the listing of the opened title. */
    companion object {
        fun of(
            ready: OpenResult.Ready,
            comics: ComicReaderSettings,
        ): ChapterListing {
            val rawPlace = HashMap<String, Int>()
            ready.list.rawChapters.forEachIndexed { index, chapter -> if (chapter.id !in rawPlace) rawPlace[chapter.id] = index }
            val seen = HashSet<String>()
            val entries = ArrayList<Entry>(ready.list.chapters.size)
            ready.list.chapters.forEachIndexed { index, chapter ->
                if (!seen.add(chapter.id)) return@forEachIndexed
                val named = chapter.labelAt(rawPlace[chapter.id] ?: index)
                val split = splitLockedChapterTitle(named)
                entries.add(
                    Entry(
                        chapter = chapter,
                        label = split.title,
                        lockLabel = split.lockLabel,
                        numberText = ChapterNumbers.format(chapter.number),
                        labelKey = named.lowercase(),
                        scanlatorKey = chapter.scanlator?.lowercase(),
                    ),
                )
            }
            return ChapterListing(
                entries = entries,
                order = comics.chapterOrder,
                mergeDuplicates = comics.skipDuplicatedChapters && !comics.skipSubChapters,
                mergeWholeNumbers = comics.skipSubChapters,
            )
        }
    }
}
