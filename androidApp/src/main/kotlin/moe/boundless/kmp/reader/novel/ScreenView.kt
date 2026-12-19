package moe.boundless.kmp.reader.novel

import android.content.Context
import android.view.ViewGroup

/**
 * One screen of the paged novel: the spine of a spread behind, and one or two page views side by side. It is laid out by hand, so each
 * page view sits where the geometry of [ScreenPx] says whatever its own padding is: the bleed widens a view's bounds and the view is
 * moved back by the same amount, which leaves the text exactly where it was measured.
 */
internal class ScreenView(
    context: Context,
    val perScreen: Int,
    host: ProsePageHost,
) : ViewGroup(context) {
    private val spine = BookSpineView(context)
    private val pages = List(perScreen) { ProsePageView(context, host) }
    private var screen: ScreenPx? = null

    init {
        clipChildren = false
        clipToPadding = false
        addView(spine)
        pages.forEach { addView(it) }
    }

    /** The page views, left to right, for hit tests and for a decoration refresh. */
    val pageViews: List<ProsePageView> get() = pages

    /** Shows screen [index] of [display]. */
    fun bind(
        display: PagedDisplay,
        index: Int,
        decorations: DecorationSet,
        selectable: Boolean,
    ) {
        screen = display.screen
        spine.look = if (display.screen.perScreen == 2) display.screen.spine else null
        val first = display.firstColumn(index)
        for (slot in 0 until perScreen) {
            // Right to left reads the right hand column first, so the slots count from the right.
            val column = first + if (display.screen.rtl) perScreen - 1 - slot else slot
            val view = pages[slot]
            if (column >= display.pageCount) {
                view.visibility = GONE
                view.unbind()
                continue
            }
            view.visibility = VISIBLE
            view.bind(display.text(column), display.style, display.bleed(column), decorations, selectable)
        }
        requestLayout()
    }

    /** Redraws the marks and hits of every page view that shows text. */
    fun redecorate(decorations: DecorationSet) {
        for (view in pages) if (view.visibility == VISIBLE) view.redecorate(decorations)
    }

    /** Frees the page views' text, for a screen going back to the pool. */
    fun unbind() {
        pages.forEach { it.unbind() }
    }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        spine.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        val px = screen ?: return
        for (view in pages) {
            if (view.visibility == GONE) continue
            val w = px.columnWidthPx + 2 * view.bleedXPx
            view.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        }
    }

    override fun onLayout(
        changed: Boolean,
        l: Int,
        t: Int,
        r: Int,
        b: Int,
    ) {
        spine.layout(0, 0, r - l, b - t)
        val px = screen ?: return
        for ((slot, view) in pages.withIndex()) {
            if (view.visibility == GONE) continue
            val left = px.sidePx + slot * (px.columnWidthPx + px.gutterPx) - view.bleedXPx
            val top = px.insetTopPx - view.bleedYPx
            view.layout(left, top, left + view.measuredWidth, top + view.measuredHeight)
        }
    }

    /** The page view under ([x], [y]) of this screen, or null. */
    fun pageViewAt(
        x: Float,
        y: Float,
    ): ProsePageView? = pages.firstOrNull { it.visibility == VISIBLE && x >= it.left && x < it.right && y >= it.top && y < it.bottom }
}
