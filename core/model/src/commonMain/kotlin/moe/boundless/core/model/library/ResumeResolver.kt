package moe.boundless.core.model.library

import moe.boundless.core.model.SourceChapter
import kotlin.math.abs

/** How a saved position found its chapter in the live list. */
public enum class ChapterMatch {
    Id,
    Number,
    Label,
    LegacyIndex,
    None,
}

/**
 * Where [ResumeResolver.resolve] landed. [index] is set when one chapter was determined. Otherwise [candidates] holds the
 * several chapters a label matched equally, or is empty, and [nearest] is the chapter closest by number when a number was
 * known.
 */
public data class ChapterResolution(
    val index: Int? = null,
    val match: ChapterMatch = ChapterMatch.None,
    val candidates: List<Int> = emptyList(),
    val nearest: Int? = null,
) {
    /** One chapter was determined. */
    val resolved: Boolean get() = index != null

    /** Several chapters matched the label equally and none was picked. */
    val ambiguous: Boolean get() = index == null && candidates.size > 1

    /**
     * Whether the saved position inside the chapter belongs to the chapter found. A label match may be a different release
     * of the chapter, so it never inherits a position.
     */
    val keepsProgress: Boolean get() = match == ChapterMatch.Id || match == ChapterMatch.Number || match == ChapterMatch.LegacyIndex
}

/** What to open for a saved position. [index] is null when no chapter could be determined. */
public data class ResumeTarget(
    val index: Int? = null,
    val progressFraction: Double = 0.0,
    /** The saved chapter was finished, so this is the one after it. */
    val advanced: Boolean = false,
    val resolution: ChapterResolution = ChapterResolution(),
) {
    /** A chapter was determined. */
    val resolved: Boolean get() = index != null

    /** The chapters to pick from when the label matched several. */
    val candidates: List<Int> get() = resolution.candidates

    /** The chapter closest by number, to highlight in a chooser. */
    val nearest: Int? get() = resolution.nearest
}

/**
 * Pure chapter resolution for reopening reading history, shared by the History tab and the series page's Continue button
 * (the Flutter `resume_resolver.dart`, test for test). Nothing here touches a store: callers hand in the live chapter list.
 */
public object ResumeResolver {
    /** Progress at or past this counts as having reached a chapter's end. */
    public const val FINISHED_FRACTION: Double = 0.98

    private const val NUMBER_TOLERANCE: Double = 1e-6
    private const val EDGE_FRACTION: Double = 0.02

    /** Lower case, punctuation and spacing collapsed to single spaces, for comparing two chapter labels. */
    public fun normalizeLabel(label: String): String {
        val out = StringBuilder(label.length)
        var gap = true
        for (ch in label) {
            if (ch.isLetterOrDigit()) {
                out.append(ch.lowercaseChar())
                gap = false
            } else if (!gap) {
                out.append(' ')
                gap = true
            }
        }
        return out.toString().trimEnd()
    }

    private fun known(number: Double?): Boolean = number != null && number != 0.0

    /**
     * Finds the chapter a saved position was made in. Tries, in order: the stable [chapterId]; the chapter [number] (0 and
     * null mean unknown, and on duplicate numbers the same label wins, else the last release); a unique [label]. A raw
     * [legacyIndex] is only trusted when [chapterId] is null, a row recorded before ids existed: for a row that had an id, an
     * index into a list that may since have been reordered would open the wrong chapter.
     */
    public fun resolve(
        chapters: List<SourceChapter>,
        chapterId: String? = null,
        number: Double? = null,
        label: String? = null,
        legacyIndex: Int? = null,
    ): ChapterResolution {
        if (chapters.isEmpty()) return ChapterResolution()
        if (chapterId != null) {
            val byId = chapters.indexOfFirst { it.id == chapterId }
            if (byId != -1) return ChapterResolution(index = byId, match = ChapterMatch.Id)
        }
        val wanted = if (label == null) "" else normalizeLabel(label)
        if (known(number)) {
            val hits = chapters.indices.filter { known(chapters[it].number) && abs(chapters[it].number - number!!) < NUMBER_TOLERANCE }
            if (hits.isNotEmpty()) {
                val sameLabel = if (wanted.isEmpty()) emptyList() else hits.filter { normalizeLabel(chapters[it].name) == wanted }
                val pick = if (sameLabel.isNotEmpty()) sameLabel.last() else hits.last()
                return ChapterResolution(index = pick, match = ChapterMatch.Number)
            }
        }
        if (wanted.isNotEmpty()) {
            val hits = chapters.indices.filter { normalizeLabel(chapters[it].name) == wanted }
            if (hits.size == 1) return ChapterResolution(index = hits.single(), match = ChapterMatch.Label)
            if (hits.size > 1) return ChapterResolution(candidates = hits)
        }
        if (chapterId == null && legacyIndex != null) {
            return ChapterResolution(index = legacyIndex.coerceIn(0, chapters.size - 1), match = ChapterMatch.LegacyIndex)
        }
        return ChapterResolution(nearest = nearestByNumber(chapters, number))
    }

    private fun nearestByNumber(
        chapters: List<SourceChapter>,
        number: Double?,
    ): Int? {
        if (!known(number)) return null
        var best: Int? = null
        var bestGap = Double.POSITIVE_INFINITY
        for (i in chapters.indices) {
            if (!known(chapters[i].number)) continue
            val gap = abs(chapters[i].number - number!!)
            if (gap < bestGap) {
                bestGap = gap
                best = i
            }
        }
        return best
    }

    /**
     * Whether a saved position means the chapter was finished. A chapter marked read also counts, but only when the saved
     * position is at an edge: a read chapter reopened and left halfway should resume halfway.
     */
    public fun isFinishedPosition(
        progressFraction: Double,
        markedRead: Boolean,
    ): Boolean = progressFraction >= FINISHED_FRACTION || (markedRead && progressFraction <= EDGE_FRACTION)

    /** The progress a history row shows: a finished chapter reads 1 whatever was last saved, so older rows that kept 0 read right. */
    public fun shownProgress(
        progressFraction: Double,
        markedRead: Boolean,
    ): Double {
        val fraction = progressFraction.coerceIn(0.0, 1.0)
        return if (isFinishedPosition(fraction, markedRead)) 1.0 else fraction
    }

    /**
     * The chapter that follows [index] in reading order: the smallest chapter number above it, the last release when several
     * share it. Null when this is the last chapter or the number is unknown.
     */
    public fun nextChapterIndex(
        chapters: List<SourceChapter>,
        index: Int,
    ): Int? {
        val current = chapters[index].number
        if (!known(current)) return null
        var bestNumber: Double? = null
        var best: Int? = null
        for (i in chapters.indices) {
            val n = chapters[i].number
            if (!known(n) || n <= current + NUMBER_TOLERANCE) continue
            if (bestNumber == null || n < bestNumber - NUMBER_TOLERANCE) {
                bestNumber = n
                best = i
            } else if (abs(n - bestNumber) <= NUMBER_TOLERANCE) {
                best = i
            }
        }
        return best
    }

    /**
     * The resume path: resolves [anchor] in [chapters], then moves past a finished chapter to the next one. A plain explicit
     * open of a chapter uses [openTarget] instead and never advances.
     */
    public fun resumeTarget(
        anchor: ReadingAnchor,
        chapters: List<SourceChapter>,
        isRead: (chapterId: String) -> Boolean,
    ): ResumeTarget {
        val resolution = resolveAnchor(chapters, anchor)
        val index = resolution.index ?: return ResumeTarget(resolution = resolution)
        if (!resolution.keepsProgress) return ResumeTarget(index = index, resolution = resolution)
        val fraction = anchor.progressFraction
        if (isFinishedPosition(fraction, markedRead = isRead(chapters[index].id))) {
            val next = nextChapterIndex(chapters, index)
            if (next != null) return ResumeTarget(index = next, advanced = true, resolution = resolution)
        }
        return ResumeTarget(index = index, progressFraction = fraction, resolution = resolution)
    }

    /** The explicit open: exactly the saved chapter, at its saved position, whether or not it was finished. */
    public fun openTarget(
        anchor: ReadingAnchor,
        chapters: List<SourceChapter>,
    ): ResumeTarget {
        val resolution = resolveAnchor(chapters, anchor)
        val index = resolution.index ?: return ResumeTarget(resolution = resolution)
        return ResumeTarget(
            index = index,
            progressFraction = if (resolution.keepsProgress) anchor.progressFraction else 0.0,
            resolution = resolution,
        )
    }

    private fun resolveAnchor(
        chapters: List<SourceChapter>,
        anchor: ReadingAnchor,
    ): ChapterResolution =
        resolve(
            chapters = chapters,
            chapterId = anchor.chapterId,
            number = anchor.chapterNumber,
            label = anchor.chapterLabel,
            legacyIndex = anchor.chapterIndex,
        )
}
