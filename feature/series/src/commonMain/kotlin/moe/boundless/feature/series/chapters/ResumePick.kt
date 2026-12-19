package moe.boundless.feature.series.chapters

import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.library.ChapterChoice
import moe.boundless.core.model.library.ChapterChoices
import moe.boundless.core.model.library.ReadingAnchor
import moe.boundless.core.model.library.ResumeResolver

/**
 * Where the Continue button points. [index] is the chapter in the source's list, and the hide read and merge filters treat it
 * as the resume chapter. [undecided] is set when the saved position could not be pinned to one chapter: [index] is then only
 * the closest guess and a tap asks the reader which chapter.
 */
internal class ResumePick(
    val index: Int,
    val isContinue: Boolean,
    /** Where the reader stopped inside the chapter, 0 to 1. Zero for a chapter from the top and for a guess. */
    val progressFraction: Double = 0.0,
    val undecided: UndecidedResume? = null,
)

/** What the resolver left open, enough to build the question "Which chapter?" when the reader taps Continue. */
internal class UndecidedResume(
    /** The chapters one label matched equally, as indices into the source's list. Empty when nothing matched. */
    val candidates: List<Int>,
    /** The chapter closest by number, when the saved position had a number. */
    val nearest: Int?,
    /** The label the saved position had, to quote in the question. */
    val savedLabel: String,
)

/** The chapter with the lowest number, the first of them in the source's order on a tie. [chapters] must not be empty. */
private fun lowestNumbered(chapters: List<SourceChapter>): Int {
    var lowest = 0
    for (i in 1 until chapters.size) {
        if (chapters[i].number < chapters[lowest].number) lowest = i
    }
    return lowest
}

/**
 * The Continue button for the history row [anchor] points at (the Flutter `_resumeTarget`). The anchor is found in the live
 * list by [ResumeResolver]: by id, then number, then label, moving past a chapter that was finished. With no [anchor] the reader
 * starts at the lowest numbered chapter, so nothing sits before it and hide read drops nothing. Null for an empty list.
 */
internal fun resumePick(
    chapters: List<SourceChapter>,
    anchor: ReadingAnchor?,
    isRead: (chapterId: String) -> Boolean,
): ResumePick? {
    if (chapters.isEmpty()) return null
    val start = lowestNumbered(chapters)
    if (anchor == null) return ResumePick(start, isContinue = false)
    val target = ResumeResolver.resumeTarget(anchor, chapters, isRead)
    val index = target.index
    if (index != null) return ResumePick(index, isContinue = true, progressFraction = target.progressFraction)
    return ResumePick(
        index = target.nearest ?: start,
        isContinue = true,
        undecided = UndecidedResume(candidates = target.candidates, nearest = target.nearest, savedLabel = anchor.chapterLabel),
    )
}

/**
 * The question for an [undecided] resume: the chapters the label matched when several did, else the whole list with the closest
 * chapter by number highlighted. Titles read as the rows do. Built when the reader taps, not with the list.
 */
internal fun chapterChoices(
    seriesTitle: String,
    undecided: UndecidedResume,
    chapters: List<SourceChapter>,
): ChapterChoices {
    val ambiguous = undecided.candidates.size > 1
    val offered = if (ambiguous) undecided.candidates else chapters.indices.toList()
    val places = readingPlaces(chapters)
    return ChapterChoices(
        seriesTitle = seriesTitle,
        savedLabel = undecided.savedLabel,
        ambiguous = ambiguous,
        choices = offered.map { ChapterChoice(chapters[it].id, titleOf(chapters[it], places[it])) },
        highlightChapterId = undecided.nearest?.let { chapters[it].id },
    )
}
