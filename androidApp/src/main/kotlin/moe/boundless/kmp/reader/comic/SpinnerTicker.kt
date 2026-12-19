package moe.boundless.kmp.reader.comic

import android.view.Choreographer
import android.view.View
import androidx.recyclerview.widget.RecyclerView

/**
 * Keeps the progress rings of the pages that are loading turning. One frame callback serves them all, and it runs only while a page
 * on screen is loading, so a reader at rest costs nothing per frame.
 */
internal class SpinnerTicker(
    private val list: RecyclerView,
) {
    private val choreographer = Choreographer.getInstance()
    private var running = false
    private val callback = Choreographer.FrameCallback { tick() }

    /** Starts turning, if a ring is showing. */
    fun start() {
        if (running || !list.isAttachedToWindow) return
        running = true
        choreographer.postFrameCallback(callback)
    }

    /** Stops, when the reader leaves. */
    fun stop() {
        running = false
        choreographer.removeFrameCallback(callback)
    }

    /** Whether any attached page is loading. */
    fun wanted(): Boolean = (0 until list.childCount).any { pageViewOf(list.getChildAt(it))?.isLoading == true }

    private fun tick() {
        if (!running) return
        var any = false
        for (i in 0 until list.childCount) {
            val child = list.getChildAt(i)
            val page = pageViewOf(child) ?: continue
            if (!page.isLoading) continue
            any = true
            // Only a ring that can be seen needs its frame; the ones laid out ahead wait.
            if (child.bottom > 0 && child.top < list.height) page.invalidate()
        }
        if (any) choreographer.postFrameCallback(callback) else running = false
    }

    private fun pageViewOf(child: View): PageView? = (child as? PageRowView)?.page ?: (child as? PagedCellView)?.page
}
