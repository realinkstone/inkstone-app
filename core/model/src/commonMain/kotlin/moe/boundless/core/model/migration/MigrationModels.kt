package moe.boundless.core.model.migration

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.library.HistoryRecord

/**
 * One run's choices, copied from the saved preferences when a run starts so a switch turned mid run cannot change what the run
 * does. Every carry over option defaults on and Deep Search off, so a reader who never opens the sheet gets the safest full move.
 */
public data class MigrationOptions(
    /** Retry a title that was not found with shorter versions of its name. */
    val deepSearch: Boolean = false,
    /** Mark the same chapter numbers read on the new source. */
    val carryReadProgress: Boolean = true,
    /** Keep Continue Reading and Last Read working on the new source. */
    val carryHistory: Boolean = true,
    /** Link the new title to the same tracker entries. */
    val carryTrackerLinks: Boolean = true,
    /** Keep the cover the reader picked on the new title. It needs nothing from the new source. */
    val carryCustomCover: Boolean = true,
) {
    /** Whether finishing a run needs the new source's chapter list. */
    public val needsNewChapters: Boolean get() = carryReadProgress || carryHistory
}

/** What an old title holds that a move can carry to its new copy. Read before the library row moves. */
public data class OldTitleData(
    /** Chapter number keys the reader finished, from the read chapters, the history rows and numbers an import knew. */
    val readKeys: Set<Int>,
    /** How many chapters were marked read, numbered or not. */
    val readCount: Int,
    /** The furthest history row, the one Continue resumes from, or null. */
    val history: HistoryRecord?,
    /** The number of that row's chapter, found in the old list when the row never recorded one. */
    val historyNumber: Double?,
    /** The newest history row's time, which the carried row keeps so Last Read does not jump. */
    val newestHistoryAtEpochMillis: Long?,
    val trackerLinks: List<TrackingLink>,
) {
    /** Whether the new chapter list is needed for the options. */
    public fun needsNewChapters(options: MigrationOptions): Boolean =
        (options.carryReadProgress && readKeys.isNotEmpty()) || (options.carryHistory && history != null)
}

/** What carrying one title's data over did. */
public data class TitleCarryResult(
    val chaptersMarkedRead: Int = 0,
    val historyCarried: Boolean = false,
    val trackerLinksCarried: Int = 0,
    /**
     * Reading progress or history was wanted but could not be carried: the new chapter list could not be fetched, or no old
     * chapter had a number the new source also has.
     */
    val progressSkipped: Boolean = false,
)

/** A whole run's tally, shown once after the move. */
public data class MigrationSummary(
    val moved: Int = 0,
    val chaptersMarkedRead: Int = 0,
    val historyCarried: Int = 0,
    val trackerLinksCarried: Int = 0,
    val progressSkipped: Int = 0,
) {
    /** This tally with one more title moved, carrying [result]. */
    public fun plus(result: TitleCarryResult): MigrationSummary =
        MigrationSummary(
            moved = moved + 1,
            chaptersMarkedRead = chaptersMarkedRead + result.chaptersMarkedRead,
            historyCarried = historyCarried + if (result.historyCarried) 1 else 0,
            trackerLinksCarried = trackerLinksCarried + result.trackerLinksCarried,
            progressSkipped = progressSkipped + if (result.progressSkipped) 1 else 0,
        )

    /** The sentences of the notice. */
    public fun describe(targetName: String): String =
        buildList {
            add("Moved ${count(moved, "title")} to $targetName.")
            if (chaptersMarkedRead > 0) add("Marked ${count(chaptersMarkedRead, "chapter")} read.")
            if (progressSkipped > 0) add("Reading progress could not be carried for ${count(progressSkipped, "title")}.")
        }.joinToString(" ")

    private fun count(
        n: Int,
        noun: String,
    ): String = "$n $noun${if (n == 1) "" else "s"}"
}

/** Everything the data layer needs to move one title: the old key, the new copy as the target source listed it, and what to carry. */
public data class TitleMove(
    val old: SeriesRef,
    val target: SeriesRef,
    val targetLabel: String,
    val title: String,
    val coverUrl: String?,
    val imageHeaders: Map<String, String>?,
    val genres: List<String>,
    val contentRating: ContentRating?,
    val status: String?,
    val medium: SourceMedium?,
    val knownChapterCount: Int?,
)

/** The rules that decide what a move carries over, pure so a test pins them. */
public object MigrationCarry {
    /**
     * Number keys of the old chapters the reader finished: every chapter in [oldChapters] that [isRead] confirms, every history
     * row of a read chapter that recorded its number (which still maps when the old chapter list is gone), and [importedKeys],
     * the numbers of chapters read in another app, which never had a chapter list here to look them up in.
     */
    public fun readNumberKeys(
        oldChapters: Collection<SourceChapter>,
        history: Collection<HistoryRecord>,
        isRead: (String) -> Boolean,
        importedKeys: Set<Int> = emptySet(),
    ): Set<Int> {
        val keys = HashSet<Int>(importedKeys)
        for (chapter in oldChapters) {
            if (!isRead(chapter.id)) continue
            MigrationMatching.chapterNumberKey(chapter.number)?.let(keys::add)
        }
        for (row in history) {
            if (!isRead(row.chapterId)) continue
            MigrationMatching.chapterNumberKey(row.chapterNumber)?.let(keys::add)
        }
        return keys
    }

    /** The new source's chapters whose number is in [keys]. A number the new source repeats marks every copy. */
    public fun chaptersForNumberKeys(
        keys: Set<Int>,
        newChapters: List<SourceChapter>,
    ): List<SourceChapter> {
        if (keys.isEmpty()) return emptyList()
        return newChapters.filter { MigrationMatching.chapterNumberKey(it.number) in keys }
    }

    /**
     * The history row that keeps Continue and Last Read working on the new title: the furthest chapter [source] reached, found
     * again in [newChapters] by number and re-keyed to the new ids. Null when the old row has no usable number or the new source
     * has no chapter with it. [oldChapterNumber] is the number to look for when [source] never recorded one. Reading time stays
     * on the old row so it is never counted twice.
     */
    public fun carriedHistory(
        source: HistoryRecord,
        oldChapterNumber: Double?,
        timestampEpochMillis: Long,
        newChapters: List<SourceChapter>,
        target: SeriesRef,
        targetLabel: String,
        title: String,
        coverUrl: String?,
    ): HistoryRecord? {
        val key = MigrationMatching.chapterNumberKey(source.chapterNumber ?: oldChapterNumber) ?: return null
        val index = newChapters.indexOfFirst { MigrationMatching.chapterNumberKey(it.number) == key }
        if (index == -1) return null
        val chapter = newChapters[index]
        return HistoryRecord(
            series = target,
            chapterId = chapter.id,
            sourceLabel = targetLabel,
            title = title,
            chapterLabel = chapter.labelAt(index),
            chapterIndex = index,
            chapterNumber = chapter.number,
            progressFraction = source.progressFraction,
            timeReadMs = 0L,
            isNovel = source.isNovel,
            timestampEpochMillis = timestampEpochMillis,
            updatedAtEpochMillis = timestampEpochMillis,
            coverUrl = coverUrl ?: source.coverUrl,
            contentRating = source.contentRating,
        )
    }
}
