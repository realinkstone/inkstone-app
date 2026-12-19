package moe.boundless.kmp.reader.comic

import android.content.Context
import android.view.View
import android.view.View.MeasureSpec
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/** The exact size of every row, which the geometry decides and the views obey. */
internal interface RowMetrics {
    /** The width of the row at [position] in pixels. */
    fun width(position: Int): Int

    /** The height of the row at [position] in pixels, or a negative number to measure the row to its content. */
    fun height(position: Int): Int

    /** A row measured to its content took [heightPx], so the geometry can use it in place of its estimate. */
    fun measured(
        position: Int,
        heightPx: Int,
    )
}

/**
 * The layout manager of the strip and of the pager. It is a `LinearLayoutManager`, so scrolling, recycling, prefetch and the
 * anchoring all stay the framework's, and it only takes over the measuring: every row is measured to the exact size the geometry
 * gives it, so a page that learns its aspect changes its height at the next layout and the row the reader is on stays where it is
 * (the manager anchors on the first visible row).
 */
internal class ComicLayoutManager(
    context: Context,
    orientation: Int,
    reverse: Boolean,
    private val metrics: RowMetrics,
    private val extraSpace: () -> Int,
    private val onLaidOut: () -> Unit,
) : LinearLayoutManager(context, orientation, reverse) {
    override fun measureChildWithMargins(
        child: View,
        widthUsed: Int,
        heightUsed: Int,
    ) {
        val position = getPosition(child)
        val width = metrics.width(position)
        val height = metrics.height(position)
        val widthSpec = MeasureSpec.makeMeasureSpec(width.coerceAtLeast(0), MeasureSpec.EXACTLY)
        val heightSpec =
            if (height >= 0) {
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
            } else {
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            }
        child.measure(widthSpec, heightSpec)
        if (height < 0) metrics.measured(position, child.measuredHeight)
    }

    override fun onLayoutCompleted(state: RecyclerView.State) {
        super.onLayoutCompleted(state)
        onLaidOut()
    }

    // Rows beyond the edges are laid out ahead so their pictures start loading before the reader reaches them.
    override fun calculateExtraLayoutSpace(
        state: RecyclerView.State,
        extraLayoutSpace: IntArray,
    ) {
        val ahead = extraSpace()
        // The same room behind as ahead: scrolling back up meets pages that are already bound, not black ones.
        extraLayoutSpace[0] = ahead
        extraLayoutSpace[1] = ahead
    }

    override fun supportsPredictiveItemAnimations(): Boolean = false

    /** The page curl does the paging, so the list does not scroll sideways on its own. */
    var pagingLocked = false

    override fun canScrollHorizontally(): Boolean = !pagingLocked && super.canScrollHorizontally()
}
