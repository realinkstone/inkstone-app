package moe.boundless.feature.reader.novel.marks

/**
 * The English text the marks controller authors itself (design section 4): the two toasts the Flutter reader shows when a
 * bookmark is toggled, and the one notice for a mark whose text is gone. A refused write speaks with the store's own sentence.
 */
internal object MarkTexts {
    const val BOOKMARK_ADDED = "Bookmark added"
    const val BOOKMARK_REMOVED = "Bookmark removed"
    const val NOT_FOUND = "Couldn't find that text in this chapter."
}
