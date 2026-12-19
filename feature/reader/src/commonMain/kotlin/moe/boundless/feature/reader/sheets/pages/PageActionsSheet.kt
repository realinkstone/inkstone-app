package moe.boundless.feature.reader.sheets.pages

import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.session.ReaderHost

/**
 * The page actions of a long press or a right click (ported from `_showPageActions`). The comic input opens the sheet, because it
 * holds only ids; this part answers its rows. Reload Chapter loads the chapter on screen again from the source, past the cache,
 * and the sheet closes with the tap. Jump To Page is `OpenJumpToPage`, which the page actions give way to. Share Page is a later
 * slice and the row is shown disabled. Used on the lane only.
 */
internal class PageActionsSheet(
    private val host: ReaderHost,
) {
    suspend fun reload() {
        if (host.current.sheet is ReaderSheet.PageActions) host.update { it.copy(sheet = null) }
        host.steps.reload()
    }
}
