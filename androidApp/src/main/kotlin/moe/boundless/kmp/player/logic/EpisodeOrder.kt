package moe.boundless.kmp.player.logic

import moe.boundless.core.model.SourceChapter

/** The order episodes are played in. */
internal object EpisodeOrder {
    /**
     * Lowest number first, so "next" is always the following episode whichever way the source lists them (many list the newest
     * first). A source whose numbers do not tell the episodes apart keeps its own order.
     */
    fun playOrder(chapters: List<SourceChapter>): List<SourceChapter> {
        val numbers = chapters.map { it.number }
        return if (numbers.toSet().size > 1) chapters.sortedBy { it.number } else chapters
    }

    /** "5" for 5.0 and "5.5" for 5.5: a number as a person writes an episode. */
    fun numberText(number: Double): String = if (number == number.toLong().toDouble()) number.toLong().toString() else number.toString()
}
