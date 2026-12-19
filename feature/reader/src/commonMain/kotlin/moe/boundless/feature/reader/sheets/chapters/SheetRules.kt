package moe.boundless.feature.reader.sheets.chapters

import moe.boundless.feature.reader.ReaderSheet

/** Which sheet may open over which: one sheet at a time (design 5.5). Pure. */
internal object SheetRules {
    /**
     * Whether a sheet may open with [front] in front. Nothing may open over a sheet, except over the Find bar, which is a bar and not
     * a modal: the marks sheet takes its place in the same way.
     */
    fun mayOpen(front: ReaderSheet?): Boolean = front == null || front is ReaderSheet.Find

    /** Whether the jump to page dialog may open: the page actions give way to it, because Jump To Page is one of their rows. */
    fun mayOpenJump(front: ReaderSheet?): Boolean = mayOpen(front) || front is ReaderSheet.PageActions
}
