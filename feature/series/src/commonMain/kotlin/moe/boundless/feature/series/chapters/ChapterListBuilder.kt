package moe.boundless.feature.series.chapters

import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.library.ReadingAnchor
import moe.boundless.core.model.splitLockedChapterTitle
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.ResumeAction

/** Everything the chapter list is built from. [chapters] are unique by id, in the order the source gave them. */
internal class ChapterListInput(
    val chapters: List<SourceChapter>,
    val isNovel: Boolean,
    val readIds: Set<String>,
    /** How far the reader got in each chapter they opened and did not finish, 0 to 1. */
    val inProgress: Map<String, Double>,
    /** The history row the Continue button resumes from: the furthest chapter opened. Null when the reader has not started. */
    val anchor: ReadingAnchor?,
    val hideRead: Boolean,
    val mergeDuplicates: Boolean,
    val newestFirst: Boolean,
    val query: String,
    val scanlator: String?,
    val language: String? = null,
)

/** The chapter list as the state shows it, and the Continue button that goes with it. */
internal class BuiltChapters(
    val rows: List<ChapterRow>,
    val total: Int,
    val scanlators: List<String>,
    val languages: List<String>,
    val hasDuplicates: Boolean,
    val canSort: Boolean,
    val resume: ResumeAction?,
    /** Set when the Continue button cannot name one chapter: a tap asks "Which chapter?". */
    val undecided: UndecidedResume?,
)

/**
 * The order the list runs in, as indices into [chapters]. Ascending is a stable sort by number and newest first is that list
 * reversed. A novel keeps the order the source gave.
 */
internal fun displayOrder(
    chapters: List<SourceChapter>,
    newestFirst: Boolean,
    isNovel: Boolean,
): List<Int> {
    if (isNovel) return chapters.indices.toList()
    val ascending = readingOrder(chapters)
    return if (newestFirst) ascending.asReversed() else ascending
}

/** Builds the rows the filters leave, the group list, whether merging would change anything, and the resume action. */
internal fun buildChapters(input: ChapterListInput): BuiltChapters {
    val chapters = input.chapters
    val pick = resumePick(chapters, input.anchor) { it in input.readIds }
    val places = readingPlaces(chapters)
    val visible =
        filterChapterIndices(
            chapters = chapters,
            order = displayOrder(chapters, input.newestFirst, input.isNovel),
            isRead = { it.id in input.readIds },
            resumeIndex = pick?.index,
            hideRead = input.hideRead,
            mergeDuplicates = input.mergeDuplicates,
            query = input.query,
            scanlator = input.scanlator,
            language = input.language,
        )
    return BuiltChapters(
        rows = visible.map { chapterRow(chapters[it], places[it], input.readIds, input.inProgress, isResume = it == pick?.index) },
        total = chapters.size,
        scanlators = chapterScanlators(chapters),
        languages = chapterLanguages(chapters),
        hasDuplicates = hasDuplicateChapters(chapters),
        canSort = !input.isNovel,
        resume = pick?.let { resumeAction(chapters[it.index], places[it.index], it) },
        undecided = pick?.undecided,
    )
}

/**
 * Each chapter's place in reading order, counting from zero: [places] at a source index is the position that chapter takes
 * when the list runs by number ascending. It is the same on every sort, so a chapter keeps its label when the list flips.
 */
internal fun readingPlaces(chapters: List<SourceChapter>): IntArray {
    val places = IntArray(chapters.size)
    readingOrder(chapters).forEachIndexed { place, index -> places[index] = place }
    return places
}

/** The name without its lock countdown, as the rows read it. */
internal fun titleOf(
    chapter: SourceChapter,
    place: Int,
): String = titleOf(splitLockedChapterTitle(chapter.name).title, chapter, place)

/**
 * [clean], the name without its lock countdown. A name that is blank, or only the countdown, reads "Chapter N" by the
 * chapter's place in reading order, the same on an oldest first and a newest first list.
 */
private fun titleOf(
    clean: String,
    chapter: SourceChapter,
    place: Int,
): String = if (clean.isNotBlank()) clean else chapter.copy(name = "").labelAt(place)

private fun resumeAction(
    chapter: SourceChapter,
    place: Int,
    pick: ResumePick,
): ResumeAction = ResumeAction(chapter.id, titleOf(chapter, place), pick.isContinue, pick.progressFraction)

private fun chapterRow(
    chapter: SourceChapter,
    place: Int,
    readIds: Set<String>,
    inProgress: Map<String, Double>,
    isResume: Boolean,
): ChapterRow {
    val isRead = chapter.id in readIds
    val split = splitLockedChapterTitle(chapter.name)
    return ChapterRow(
        id = chapter.id,
        title = titleOf(split.title, chapter, place),
        numberText = if (chapter.number > 0.0) chapterNumberText(chapter.number) else "",
        timeEpochMillis = chapter.timeEpochMillis,
        scanlator = chapter.scanlator?.trim()?.ifEmpty { null },
        volume = chapter.volume?.trim()?.ifEmpty { null },
        isRead = isRead,
        lockedCountdown = split.lockLabel,
        isResume = isResume,
        // A finished chapter shows no bar, whatever was saved when the reader left it.
        progressFraction = if (isRead) 0.0 else inProgress[chapter.id] ?: 0.0,
        language = chapter.language,
        thumbnail = chapter.thumbnail,
    )
}
