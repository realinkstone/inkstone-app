package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ImageBackground

/** The colours behind the pages. */
internal object PageBackdrop {
    /**
     * The colour behind the reader and the ink drawn on it. Automatic takes [sampled], the edge colour of the page on screen, in a
     * paged layout and falls back to the dim colour until there is one. In a long strip each page paints its own colour, so the root
     * keeps the fallback.
     */
    fun root(
        settings: ComicReaderSettings,
        strip: Boolean,
        sampled: Int?,
        themeBackground: Int,
        themeForeground: Int,
    ): ImageBackground.PageColors =
        settings.imageBackground.resolve(themeBackground, themeForeground, sampled = if (strip) null else sampled)

    /** The colour under one strip page: its own edge colour under Automatic (the dim fallback until sampled), null otherwise. */
    fun stripPage(
        settings: ComicReaderSettings,
        sampled: Int?,
    ): Int? = if (settings.imageBackground == ImageBackground.Auto) sampled ?: ImageBackground.Auto.background else null
}
