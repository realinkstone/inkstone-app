package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.ReaderLabels
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.ReaderKind

/**
 * The short texts a novel shows about where the reader is: the labels either side of the dock's scrubber and the status footer
 * at the foot of the page. They are functions of the progress and the settings, worded in one place so the two platforms read
 * alike (ported from `_statusLabel`, `_screenLabel` and the dock of the Flutter prose reader). A paged novel counts pages from
 * its own pagination, a scrolling one reads as a percent.
 */
public object NovelLabels {
    /** The dock's start label: the page while paged ("3"), the percent while scrolling ("42%"), empty when the numbers are off. */
    public fun dockStart(
        progress: ReaderProgress,
        paged: Boolean,
        showNumbers: Boolean = true,
    ): String =
        when {
            !showNumbers -> ""
            paged -> ReaderLabels.cell(listOf(pageIndex(progress)))
            else -> ReaderLabels.strip(progress.fraction)
        }

    /** The dock's end label: the number of pages while paged, empty while scrolling and when the numbers are off. */
    public fun dockEnd(
        progress: ReaderProgress,
        paged: Boolean,
        showNumbers: Boolean = true,
    ): String = if (showNumbers && paged) pageTotal(progress).toString() else ""

    /** The footer's position: the page and the page count while paged ("3 of 14"), the percent while scrolling ("42%"). */
    public fun position(
        progress: ReaderProgress,
        paged: Boolean,
    ): String = if (paged) "${pageIndex(progress) + 1} of ${pageTotal(progress)}" else ReaderLabels.strip(progress.fraction)

    /**
     * Whether the status footer shows: a novel with text on screen, Show Reading Status on, and the controls hidden. The footer
     * takes no touches and has no state of its own.
     */
    public fun footerVisible(state: ReaderUiState): Boolean {
        val body = state.body as? ReaderBody.Novel ?: return false
        return state.kind == ReaderKind.Novel &&
            state.novelSettings.showReadingStatus &&
            !state.chrome.visible &&
            state.chapter != null &&
            body.text.paragraphs.any { it.isNotBlank() }
    }

    /** The chapter name the footer shows, as the dock names the chapter, or empty before one is open. */
    public fun footerChapter(state: ReaderUiState): String = state.chapter?.label.orEmpty()

    /** The position the footer shows for the progress in [state]. */
    public fun footerPosition(state: ReaderUiState): String = position(state.progress, state.novelSettings.readingMode.isPaged)

    // Before the first report a paged novel is on page 1 of 1, as the Flutter footer reads while it lays out.
    private fun pageIndex(progress: ReaderProgress): Int = progress.page.coerceAtLeast(0)

    private fun pageTotal(progress: ReaderProgress): Int = progress.pageCount.coerceAtLeast(1)
}
