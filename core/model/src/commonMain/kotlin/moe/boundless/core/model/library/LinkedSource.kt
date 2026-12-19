package moe.boundless.core.model.library

import moe.boundless.core.model.SeriesRef

/**
 * The copy another source holds of a saved title (the Flutter `LinkedSource`). A bare pointer: [series] has its own chapter ids
 * and numbering, so opening it shows that source's own page, read marks and history, and nothing is merged across the two.
 */
public data class LinkedSource(
    val series: SeriesRef,
    /** The source's name when it was linked, so a removed source still reads. */
    val sourceLabel: String,
)

/** A saved title from another source that has the same title as one the reader is about to save. */
public data class LibraryMatch(
    val owner: SeriesRef,
    val sourceLabel: String,
    val title: String,
)

/** What a series page shows in its Sources sheet: the saved title the page belongs to and the copies bound to it. */
public data class SourceBinding(
    /** The saved title that owns the links: the viewed title itself, or the title the viewed copy is linked to. */
    val owner: SeriesRef,
    val ownerLabel: String,
    val linked: List<LinkedSource>,
)

/**
 * The title as two sources must spell it to count as the same work: trimmed, lower case, runs of white space as one space. The
 * Flutter rule exactly, an exact match and not a fuzzy score, because the reader confirms by eye what a score could only guess.
 */
public fun linkTitleKey(title: String): String {
    val builder = StringBuilder(title.length)
    var space = false
    for (char in title.trim().lowercase()) {
        if (char.isWhitespace()) {
            space = true
        } else {
            if (space && builder.isNotEmpty()) builder.append(' ')
            space = false
            builder.append(char)
        }
    }
    return builder.toString()
}
