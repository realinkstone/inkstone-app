package moe.boundless.kmp.reader.comic

import android.content.Context
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView

/**
 * The list of the comic (ADR 0016): a plain `RecyclerView` with the settings the reader wants fixed. Its rows are measured to exact
 * sizes by [ComicLayoutManager], nothing animates when rows are added or resized, and it never hands focus to a page.
 */
internal class ComicRecyclerView(
    context: Context,
) : RecyclerView(context) {
    init {
        itemAnimator = null
        setHasFixedSize(true)
        isNestedScrollingEnabled = false
        clipToPadding = false
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
    }

    private val glide = WheelGlide(this) { dy -> scrollBy(0, dy) }

    /** Whether a mouse wheel glides the strip along (Smooth Wheel Scroll), set for a long strip only. */
    var smoothWheel: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!value) glide.stop()
        }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val wheel = event.actionMasked == MotionEvent.ACTION_SCROLL && event.isFromSource(InputDevice.SOURCE_MOUSE)
        if (smoothWheel && wheel && glide.onWheel(event)) return true
        return super.onGenericMotionEvent(event)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) glide.stop()
        return super.onTouchEvent(e)
    }

    override fun onDetachedFromWindow() {
        glide.stop()
        super.onDetachedFromWindow()
    }
}
