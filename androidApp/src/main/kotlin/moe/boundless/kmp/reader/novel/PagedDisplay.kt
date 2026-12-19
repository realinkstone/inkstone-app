package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.core.model.reader.novel.ProseSlice
import kotlin.math.ceil

/**
 * Everything that decides where the pages of a chapter break (ADR 0017): the text, the face and size, the spacing, the width of a
 * column and the height it may fill, in pixels. Two equal keys paginate to the same pages, so a request for a key already shown or
 * already running does nothing.
 */
internal data class PageLayoutKey(
    val chapterId: String,
    val paragraphs: List<String>,
    val font: NovelFont,
    val textSizePx: Float,
    val lineSpacing: Float,
    val justify: Boolean,
    val columnWidthPx: Int,
    val textHeightPx: Int,
    val gapPx: Int,
    val perScreen: Int,
)

/** The pixels of a paged screen: where the columns sit and how far the text is from the top. */
internal data class ScreenPx(
    val perScreen: Int,
    val columnWidthPx: Int,
    val gutterPx: Int,
    val sidePx: Int,
    val insetTopPx: Int,
    val rtl: Boolean,
    val spine: SpineLook?,
)

/** The pages of a chapter as they are on screen, with the style they were laid out in. Replaced whole when a pagination finishes. */
internal class PagedDisplay(
    val key: PageLayoutKey,
    val style: ProseStyle,
    val screen: ScreenPx,
    val pages: List<List<ProseSlice>>,
    val document: ProseDocument,
) {
    private val texts = arrayOfNulls<PageText>(pages.size)
    private val bleeds = arrayOfNulls<PageBleed>(pages.size)

    /** The number of columns the chapter has. */
    val pageCount: Int get() = pages.size

    /** The number of screens: one per column, or one per pair in a spread. */
    val screens: Int get() = ceil(pages.size / screen.perScreen.toDouble()).toInt().coerceAtLeast(1)

    /** The text of column [index], built once. */
    fun text(index: Int): PageText = texts[index] ?: SliceText.of(pages[index], key.paragraphs).also { texts[index] = it }

    /** The bleed of column [index], built once. */
    fun bleed(index: Int): PageBleed = bleeds[index] ?: Bleed.of(pages[index]).also { bleeds[index] = it }

    /** The same pages in another style or on another screen layout, for a change that moves no line (colours, spine, direction). */
    fun with(
        style: ProseStyle = this.style,
        screen: ScreenPx = this.screen,
    ): PagedDisplay = PagedDisplay(key, style, screen, pages, document)

    /** The first column of screen [screen]. */
    fun firstColumn(screen: Int): Int = (screen * this.screen.perScreen).coerceIn(0, (pages.size - 1).coerceAtLeast(0))
}
