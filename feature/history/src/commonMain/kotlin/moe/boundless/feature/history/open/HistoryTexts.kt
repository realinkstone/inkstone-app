package moe.boundless.feature.history.open

/**
 * The English sentences the History holder authors for a message. They are not localized (the stated exception of design
 * section 4). Every other string a view shows lives in the platform's resources.
 */
internal object HistoryTexts {
    const val SOURCE_MISSING: String = "This source is not installed."
    const val SOURCE_OFF: String = "This source is switched off."
    const val SOURCE_LOCKED: String = "This source is locked until restricted content is unlocked."
    const val HIDDEN: String = "This title is hidden by your content settings."
    const val NOTHING_TO_CLEAR: String = "Nothing to clear in that range."
    const val LOAD_FAILED: String = "Could not read your history."

    /** The title has no chapter to open. */
    fun noChapters(title: String): String = "\"$title\" has no chapters to reopen."
}
