package moe.boundless.kmp.reader.novel

import android.view.View
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView

/** One of the two layouts of the novel body, which the renderer swaps when the reading mode changes. */
internal interface NovelMode {
    /** The scrolling or paging view the renderer puts in its root. */
    val view: View

    /** New input arrived. [previous] is null for the first. */
    fun update(
        previous: NovelInput?,
        next: NovelInput,
    )

    /** The root changed size or the window's insets changed. */
    fun layoutChanged()

    /** The id of the mark under ([x], [y]) of the root, or null. */
    fun markAt(
        x: Float,
        y: Float,
    ): String?

    /** The page on screen for a `Tap`, or null in a scrolling layout. */
    fun currentPage(): Int?

    /** A finger touched or left the pages. */
    fun touching(touching: Boolean)

    /** The gesture ended; [dragged] is whether the finger moved. */
    fun gestureEnded(dragged: Boolean)

    /** Starts a gesture. */
    fun gestureStarted()

    /** The pointer of the gesture that begins is a finger or a pen ([touch]) or a mouse; only a touch gives the pull its haptic tick. */
    fun pointer(touch: Boolean)

    /** The marks or the find hits changed: the views that show text draw them again. */
    fun redecorate()

    /** Frees everything: the pagination, the animations, the adapters. */
    fun release()
}

/** The list the two layouts share: a plain `RecyclerView` with the settings the reader wants fixed. */
internal class NovelRecyclerView(
    context: android.content.Context,
) : RecyclerView(context) {
    init {
        itemAnimator = null
        isNestedScrollingEnabled = false
        clipToPadding = false
        clipChildren = false
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        layoutDirection = LAYOUT_DIRECTION_LTR
        layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
    }
}
