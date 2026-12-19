package moe.boundless.ui.app.library

import moe.boundless.feature.library.LibraryEvent

/** The Library search: the field keeps its own text and tells the holder when the text settles or is submitted. */
internal object SearchRules {
    /** How long the text rests before it is sent. Clearing is sent at once. */
    const val SETTLE_MILLIS: Long = 350

    /** The event for [typed], or null when the holder already searches for it. Surrounding spaces do not count. */
    fun eventFor(
        typed: String,
        current: String,
    ): LibraryEvent.Search? {
        val text = typed.trim()
        return if (text == current.trim()) null else LibraryEvent.Search(text)
    }

    /** How long to wait before sending [typed]: no wait for an empty field, so clearing the field clears the search at once. */
    fun delayMillis(typed: String): Long = if (typed.isBlank()) 0 else SETTLE_MILLIS
}
