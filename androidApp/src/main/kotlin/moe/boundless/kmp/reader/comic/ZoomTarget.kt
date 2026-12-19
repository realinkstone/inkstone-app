package moe.boundless.kmp.reader.comic

import android.view.View
import moe.boundless.core.model.reader.ZoomTransform

/**
 * What the zoom layer moves in a paged layout: one page, or a spread of two pages that zoom as a single sheet. The zoom is measured
 * in the box [view], which never moves or scales itself, so a point of the screen maps to the box the same way for both.
 */
internal interface ZoomTarget {
    /** The box the zoom is measured in. */
    val view: View

    /** The zoom now. */
    var zoom: ZoomTransform

    /** True while a wide page's automatic zoom holds it still. A pinch lets go of the lock. */
    var panLocked: Boolean
}

/**
 * The zoom of a spread: the transform is put on the [stage] that holds both pages, scaling about its top left corner and then
 * translating, which is the order a single page applies it in.
 */
internal class SpreadZoom(
    override val view: View,
    private val stage: View,
) : ZoomTarget {
    override var zoom: ZoomTransform = ZoomTransform.Identity
        set(value) {
            field = value
            stage.pivotX = 0f
            stage.pivotY = 0f
            stage.scaleX = value.scale.toFloat()
            stage.scaleY = value.scale.toFloat()
            stage.translationX = value.translateX.toFloat()
            stage.translationY = value.translateY.toFloat()
        }

    override var panLocked: Boolean = false
}
