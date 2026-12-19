package moe.boundless.kmp.reader.novel

import kotlin.math.max

/**
 * The heights of a scrolling chapter, in dp, once every paragraph has been measured. A list that lays out only the paragraphs near the
 * viewport cannot know where the end is, so a pass off the main thread measures them all with the same measurer the paged layout uses
 * and this turns the sums into the numbers the holder wants: how far the text has scrolled and the most it can. Pure.
 */
internal class ScrollHeights(
    private val heights: DoubleArray,
    private val gap: Double,
    private val insetTop: Double,
    private val insetBottom: Double,
) {
    private val tops = DoubleArray(heights.size + 1)

    init {
        var y = insetTop
        for (i in heights.indices) {
            tops[i] = y
            y += heights[i] + gap
        }
        tops[heights.size] = y - gap + insetBottom
    }

    /** The height of the whole content: both insets, every paragraph and the gaps between them. */
    val total: Double get() = if (heights.isEmpty()) insetTop + insetBottom else tops[heights.size]

    /** Where the text of paragraph [index] starts, counted from the top of the content. */
    fun top(index: Int): Double = tops[index.coerceIn(0, max(0, heights.size - 1))]

    /** The most the content scrolls in a viewport [viewport] tall; 0 when it fits. */
    fun extent(viewport: Double): Double = max(0.0, total - viewport)

    /** How far the content has scrolled when the text of paragraph [index] starts [textTop] below the top of the viewport. */
    fun scrollOffset(
        index: Int,
        textTop: Double,
    ): Double = top(index) - textTop

    /** The number of paragraphs measured. */
    val count: Int get() = heights.size
}
