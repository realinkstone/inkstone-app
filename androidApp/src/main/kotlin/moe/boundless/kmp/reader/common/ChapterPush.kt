package moe.boundless.kmp.reader.common

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** The page of a novel as it was when the reader left it for another chapter, and the way the reader went. */
internal class Departure(
    val image: ImageBitmap,
    val forward: Boolean,
)

/** How a novel chapter changes: the old page leaves the way the reader goes, and the new one rises in from the other side. */
internal object ChapterPush {
    /** The share of the height the new chapter rises from. */
    const val ARRIVE_TRAVEL: Float = 0.12f

    /** The share of the height the old page travels while it fades. */
    const val LEAVE_TRAVEL: Float = 0.22f

    const val LEAVE_MILLIS: Int = 200

    /** The pause before the new page rises, so the old one is mostly gone and the two never read as one doubled page. */
    const val ARRIVE_DELAY_MILLIS: Long = 110L

    /** How long a chapter change waits before it shows the loading screen, so a chapter that is ready at once never flashes it. */
    const val LOADING_DEFER_MILLIS: Long = 350L

    /** A picture of [view] as it is drawn now, or null when it has no size yet. */
    fun snapshot(view: View): ImageBitmap? {
        if (view.width <= 0 || view.height <= 0) return null
        return try {
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            bitmap.asImageBitmap()
        } catch (e: OutOfMemoryError) {
            null
        }
    }
}
