package moe.boundless.core.common

/**
 * When a paged grid asks for its next page, one rule for both platforms. A view evaluates it again whenever **either** input
 * changes, not only the last visible index. The index can stay put while the count moves: a request that was ignored
 * because a page was in flight, or a page that added only a few titles because the source repeated some. A check keyed on
 * the index alone then never asks again and the grid stalls short of the window (the bug of the Flutter feed's
 * `_maybeLoadMoreToFillViewport`). Android keys its snapshot flow on `(lastVisibleIndex, itemCount)`; SwiftUI evaluates it
 * as each cell appears, with the current count.
 */
public object NearEnd {
    /** How many items before the last one the next page is asked for. */
    public const val THRESHOLD: Int = 12

    /**
     * Whether the last item on screen is within [THRESHOLD] items of the end of the [itemCount] loaded items. A view that
     * shows no item yet has [lastVisibleIndex] below zero, and a list with no items is not near its end: the first page is
     * the pager's own request, not a scroll.
     */
    public fun isNearEnd(
        lastVisibleIndex: Int,
        itemCount: Int,
    ): Boolean = itemCount > 0 && lastVisibleIndex >= 0 && lastVisibleIndex >= itemCount - THRESHOLD
}
