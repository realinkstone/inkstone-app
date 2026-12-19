package moe.boundless.ui.app.library

import moe.boundless.core.model.library.ChapterChoices

/** The rules of the episode question's list. */
internal object ChapterChoiceRules {
    /** The key of the episode at [index]. The position is part of it, because a source may repeat an id. */
    fun itemKey(
        index: Int,
        chapterId: String,
    ): String = "$index:$chapterId"

    /** Where the list opens: a little above the closest match, so it is in view, or the top when none is highlighted. */
    fun firstVisibleIndex(choices: ChapterChoices): Int {
        val highlight = choices.highlightChapterId ?: return 0
        val at = choices.choices.indexOfFirst { it.chapterId == highlight }
        return if (at < 0) 0 else (at - CONTEXT_ROWS).coerceAtLeast(0)
    }

    private const val CONTEXT_ROWS = 2
}
