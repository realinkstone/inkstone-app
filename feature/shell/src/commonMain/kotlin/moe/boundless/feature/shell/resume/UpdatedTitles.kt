package moe.boundless.feature.shell.resume

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.navigation.ContinueReading
import moe.boundless.data.library.LibraryPages

/**
 * Reads the Updates section of the Mac sidebar: the library titles with the most new chapters, hidden ones left out. One page of the
 * NewChapters order, descending, with the rule of the Library surface, so the database drops hidden titles and a rule that hides
 * few costs one query. A short page is not the end (design section 6), so it asks again from the cursor while it holds fewer
 * than a section's worth, at most [MAX_REASKS] more times: this runs at every half second the library changes, and a sidebar
 * nicety must not walk a library whose top is hidden.
 */
internal class UpdatedTitles(
    private val pages: LibraryPages,
) {
    /** The titles to list, most new chapters first, or null when the database refused (the caller keeps what it had). */
    suspend fun read(gate: ShellGate): List<LibraryRow>? {
        val rows = ArrayList<LibraryRow>()
        var after: LibraryCursor? = null
        var reAsks = 0
        while (true) {
            val outcome = pages.page(QUERY, after, ContinueReading.SIDEBAR_SECTION_LIMIT, gate.visibility)
            val page = (outcome as? Outcome.Success)?.value ?: return null
            rows += page.rows
            // A cursor that did not move can never reach another row, so it is the end.
            val next = page.next?.takeIf { it != after }
            // The order puts titles with new chapters first: a plain title after the pinned ones ends the search.
            val enough =
                rows.count { it.newChapterCount > 0 } >= ContinueReading.SIDEBAR_SECTION_LIMIT ||
                    page.rows.any { !it.pinned && it.newChapterCount == 0 }
            if (next == null || enough || reAsks >= MAX_REASKS) break
            reAsks += 1
            after = next
        }
        return ContinueReading.updatedTitles(rows)
    }

    /** What the section asks. */
    companion object {
        /** How many more times a short page is asked again. */
        const val MAX_REASKS: Int = 4

        private val QUERY = LibraryQuery(order = LibraryOrder.By(LibrarySortKey.NewChapters, descending = true))
    }
}
