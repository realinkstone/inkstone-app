package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ComicReaderSettings

/**
 * Whether a chapter shorter than its viewport still lets the finger drag past its ends. A one page chapter never scrolls, so
 * without the drag Pull, Auto Advance and Infinite Scroll could never be triggered on it. The recycler keeps `overScrollMode`
 * always when this is true and the pull gesture reads its `EdgeEffect` pulls; otherwise the edge effect only appears where the
 * content scrolls.
 */
internal object ShortContent {
    /** True in Pull, Auto Advance and Infinite Scroll, and for a strip in every mode (`overscrollsShortContent`). */
    fun overscrolls(settings: ComicReaderSettings): Boolean =
        settings.chapterNavigation.overscrollsShortContent(strip = settings.readingMode.isLongStrip)
}
