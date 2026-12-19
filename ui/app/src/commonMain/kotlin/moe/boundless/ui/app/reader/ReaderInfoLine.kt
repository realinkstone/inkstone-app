package moe.boundless.ui.app.reader

import moe.boundless.core.model.reader.InfoBarLayout
import moe.boundless.core.model.reader.PagedProgress
import moe.boundless.core.model.reader.ReaderLabels
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.ReaderKind

/** What is on screen in the open chapter, read from the body. */
public object ReaderChapterPages {
    /** The pages of the comic chapter on screen, 0 while there is none. */
    public fun comicPageCount(state: ReaderUiState): Int {
        val book = (state.body as? ReaderBody.Comic)?.book ?: return 0
        val id = state.chapter?.id
        val chapter = book.chapters.firstOrNull { it.chapterId == id } ?: book.chapters.firstOrNull()
        return chapter?.pages?.size ?: 0
    }

    /** Whether the novel on screen has any text to read. */
    public fun novelHasText(state: ReaderUiState): Boolean {
        val text = (state.body as? ReaderBody.Novel)?.text ?: return false
        return text.paragraphs.any { it.isNotBlank() }
    }
}

/**
 * The thin line along the top edge while the controls are hidden (ported from `_buildInfoBar` and `ReaderInfoBar`). A null label
 * leaves that segment out. [showClock] and [showBattery] are already false where the system status bar draws them.
 */
public data class ReaderInfoLine(
    public val chapterLabel: String?,
    public val progressLabel: String?,
    public val showClock: Boolean,
    public val showBattery: Boolean,
    public val split: Boolean,
    /** Outlined text with no scrim, instead of a soft gradient under white text. */
    public val transparent: Boolean,
) {
    /** The segments on the left in a split layout: where the reader is. */
    public val hasPlace: Boolean get() = chapterLabel != null || progressLabel != null

    /** Whether any segment could show: a battery that cannot be read adds nothing, which the view knows. */
    public val hasAnything: Boolean get() = hasPlace || showClock || showBattery
}

/** Decides the information bar of a state. */
public object ReaderInfoLines {
    /**
     * The bar for [state], or null when it does not show: the setting is off, the controls are up, or there is no comic on screen.
     * The status bar is on screen when full screen is off, and it already draws the clock and the battery.
     */
    public fun of(state: ReaderUiState): ReaderInfoLine? {
        if (state.phase != ReaderPhase.Ready || state.kind != ReaderKind.Comic || state.chrome.visible) return null
        if (state.body !is ReaderBody.Comic) return null
        val settings = state.comicSettings
        if (!settings.infoBarEnabled) return null
        val statusBarShown = !settings.fullScreen
        val chapter = state.chapter
        val pageCount = ReaderChapterPages.comicPageCount(state)
        val progress = state.progress
        val place =
            when {
                pageCount <= 0 -> {
                    null
                }

                settings.readingMode.isLongStrip -> {
                    ReaderLabels.strip(progress.fraction)
                }

                else -> {
                    val cells = if (progress.cellCount > 0) progress.cellCount else pageCount
                    val page = if (progress.page >= 0) progress.page else PagedProgress.cellOf(progress.fraction, cells)
                    ReaderLabels.paged((page until page + progress.pageSpan).toList(), pageCount)
                }
            }
        return ReaderInfoLine(
            chapterLabel =
                if (settings.infoBarShowProgress && chapter != null && chapter.count > 0) {
                    ReaderLabels.chapter(chapter.position, chapter.count)
                } else {
                    null
                },
            progressLabel = if (settings.infoBarShowProgress) place else null,
            showClock = settings.infoBarShowClock && !statusBarShown,
            showBattery = settings.infoBarShowBattery && !statusBarShown,
            split = settings.infoBarLayout == InfoBarLayout.Split,
            transparent = settings.infoBarTransparent,
        )
    }
}
