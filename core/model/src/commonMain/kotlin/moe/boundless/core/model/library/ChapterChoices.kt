package moe.boundless.core.model.library

/** One chapter a reader can pick when a saved position could not be pinned to a single chapter. */
public data class ChapterChoice(
    val chapterId: String,
    /** The chapter's name, "Chapter N" by reading order when the source left it blank. */
    val title: String,
)

/**
 * The question "which chapter?" that a screen asks when the resume resolver found several chapters with the same label or
 * none at all (design section 9). The Library tab, the History tab and the series page share it.
 */
public data class ChapterChoices(
    /** The title the question is about. */
    val seriesTitle: String,
    /** The label the saved position had, to quote in the question. */
    val savedLabel: String,
    /** True when the saved label matched several chapters, false when the source no longer lists it. */
    val ambiguous: Boolean,
    val choices: List<ChapterChoice>,
    /** The chapter to highlight: the closest by number. Null when none is closer than the rest. */
    val highlightChapterId: String?,
)
