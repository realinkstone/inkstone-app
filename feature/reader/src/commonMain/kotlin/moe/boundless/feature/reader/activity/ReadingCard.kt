package moe.boundless.feature.reader.activity

import moe.boundless.core.images.ImageRef
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.ReaderKind

/**
 * What a card outside the app says about the open reader: the Live Activity of an iPhone, on the Lock Screen and in the Dynamic
 * Island. A card never names a series that may not be named outside the app ([generic]), and an incognito reading has no card.
 */
public data class ReadingCard(
    val title: String,
    /** The chapter on screen, empty when [generic]. */
    val chapter: String,
    /** 0 to 1 through the chapter. */
    val fraction: Double,
    /** The page on screen from 1, or 0 where the reader has no pages (a long strip, a scrolling novel). */
    val page: Int,
    val pageCount: Int,
    /** The chapter's place in the reader's list, from 1, and the length of the list. */
    val chapterNumber: Int,
    val chapterCount: Int,
    /** Read Aloud is speaking. */
    val listening: Boolean,
    val novel: Boolean,
    /** The cover to show, or null when there is none or it may not be shown. */
    val cover: ImageRef?,
    /** True when [title] is the generic word because the series may not be named outside the app. */
    val generic: Boolean,
) {
    /** The whole percent through the chapter, rounded down so 100 means the end. */
    public val percent: Int get() = (fraction * 100).toInt().coerceIn(0, 100)

    /** The share of the list read up to the chapter on screen, for the thin bar under the chapter's own. */
    public val seriesFraction: Double
        get() = if (chapterCount <= 0) 0.0 else ((chapterNumber - 1 + fraction) / chapterCount).coerceIn(0.0, 1.0)
}

/** Reads the reader's state into a [ReadingCard]. */
public object ReadingCards {
    /** The title shown in place of a hidden one. */
    public const val GENERIC_TITLE: String = "Reading"

    /** The card for [state], or null when there is none: the reader is not open on a chapter, or the reading is incognito. */
    public fun of(
        state: ReaderUiState,
        privacy: ReadingCardPrivacy,
    ): ReadingCard? {
        if (state.phase != ReaderPhase.Ready) return null
        val title = state.title ?: return null
        val chapter = state.chapter ?: return null
        // History is paused for an incognito reading; a card on the Lock Screen would say what it keeps quiet.
        if (title.incognito) return null
        val hidden = privacy.hides(title.series)
        val progress = state.progress
        val paged = progress.page >= 0 && progress.pageCount > 0
        val fraction = progress.fraction.takeUnless { it.isNaN() }?.coerceIn(0.0, 1.0) ?: 0.0
        return ReadingCard(
            title = if (hidden) GENERIC_TITLE else title.title,
            chapter = if (hidden) "" else chapter.label,
            fraction = fraction,
            page = if (paged) (progress.page + 1).coerceAtMost(progress.pageCount) else 0,
            pageCount = if (paged) progress.pageCount else 0,
            chapterNumber = (chapter.position + 1).coerceAtLeast(1),
            chapterCount = chapter.count.coerceAtLeast(chapter.position + 1),
            listening = state.listen.active,
            novel = state.kind == ReaderKind.Novel,
            cover = if (hidden || title.coverBlurred) null else title.cover,
            generic = hidden,
        )
    }
}
