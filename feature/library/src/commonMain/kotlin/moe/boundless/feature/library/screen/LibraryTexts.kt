package moe.boundless.feature.library.screen

import moe.boundless.core.model.library.LibraryUpdateReport
import moe.boundless.core.model.library.NotRunReason

/**
 * The English sentences this screen authors for a message. They name counts from several results at once, so they are not
 * localized (the stated exception of design section 4). Every other string a view shows lives in the platform's resources.
 */
internal object LibraryTexts {
    const val FEED_CLEARED: String = "Updates feed cleared."
    const val SOURCE_MISSING: String = "This source is not installed."
    const val SOURCE_OFF: String = "This source is switched off."
    const val SOURCE_LOCKED: String = "This source is locked until restricted content is unlocked."
    const val HIDDEN: String = "This title is hidden by your content settings."
    const val NOTHING_READ: String = "Nothing to mark as read."
    const val NOTHING_UNREAD: String = "Nothing to mark as unread."
    const val UP_TO_DATE: String = "Your library is up to date."

    /** The title has no chapter to open. */
    fun noChapters(title: String): String = "\"$title\" has no chapters to reopen."

    /** What Mark as Read did, in the words of the Flutter snackbar. */
    fun markedRead(
        chapters: Int,
        titles: Int,
    ): String = "Marked ${count(chapters, "chapter")} as read across ${count(titles, "title")}."

    /** What Mark as Unread did. It needs no fetch, so it counts the marks it took away and not the titles. */
    fun markedUnread(chapters: Int): String = "Marked ${count(chapters, "chapter")} as unread."

    /** What pinning did. */
    fun pinned(
        titles: Int,
        pinned: Boolean,
    ): String = if (pinned) "Pinned ${count(titles, "title")} to the top." else "Unpinned ${count(titles, "title")}."

    /** What a Check for Updates that ran found: the counts of updated, failed and skipped titles. */
    fun updateResult(report: LibraryUpdateReport): String {
        report.notRun?.let { return notRun(it) }
        val parts = ArrayList<String>(4)
        if (report.updated == 0 && report.failed == 0) parts += UP_TO_DATE
        if (report.updated > 0) parts += "${count(report.updated, "title")} updated."
        if (report.failed > 0) parts += "${count(report.failed, "title")} couldn't be checked."
        if (report.skipped > 0) parts += "${count(report.skipped, "title")} skipped."
        return parts.joinToString(" ")
    }

    /** Why a check did not start. */
    fun notRun(reason: NotRunReason): String =
        when (reason) {
            NotRunReason.PowerSaving -> "Updates are paused while battery saver is on."
            NotRunReason.NoConnection -> "There is no connection, so nothing was checked."
            NotRunReason.WifiOnly -> "Updates are set to run on Wi-Fi only."
            NotRunReason.UnmeteredOnly -> "Updates are set to run on unmetered connections only."
            NotRunReason.AutoCheckOff -> "Automatic update checks are off."
            NotRunReason.NotDue -> "The library was checked a moment ago."
            NotRunReason.EmptyLibrary -> "Your library is empty, so there is nothing to check."
        }

    private fun count(
        n: Int,
        noun: String,
    ): String = if (n == 1) "1 $noun" else "$n ${noun}s"
}
