package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ZoomTransform

/** Which of the two zoom buttons answer a press. */
internal data class ZoomButtonState(
    val canZoomIn: Boolean,
    val canZoomOut: Boolean,
)

/**
 * The limits the zoom buttons and the gestures share, so a button dims exactly where a pinch stops: 4x at the top, and 0.8x at the
 * bottom (1x with Disable Zoom Out). A little slack keeps a scale that landed a hair short of a limit from looking pressable.
 */
internal object ZoomLimits {
    /** The diameter of a zoom button in dp. */
    const val BUTTON_SIZE_DP: Int = 46

    /** The opacity of the buttons while the controls are hidden, applied to the glass fill itself (glass never sits under an alpha layer). */
    const val HIDDEN_CHROME_ALPHA: Float = 0.5f

    private const val SLACK = 0.01

    /** The smallest scale the reader allows. */
    fun minScale(disableZoomOut: Boolean): Double = if (disableZoomOut) 1.0 else ZoomTransform.MIN_SCALE

    /** Whether plus still has somewhere to go. */
    fun canZoomIn(scale: Double): Boolean = scale < ZoomTransform.MAX_SCALE - SLACK

    /** Whether minus still has somewhere to go. */
    fun canZoomOut(
        scale: Double,
        minScale: Double,
    ): Boolean = scale > minScale + SLACK

    /** Both buttons for the page at [scale]. */
    fun buttons(
        scale: Double,
        disableZoomOut: Boolean,
    ): ZoomButtonState = ZoomButtonState(canZoomIn(scale), canZoomOut(scale, minScale(disableZoomOut)))

    /** The opacity of the buttons for the controls' state. */
    fun buttonAlpha(chromeVisible: Boolean): Float = if (chromeVisible) 1f else HIDDEN_CHROME_ALPHA

    /** Whether a page counts as zoomed in, which locks the page swipe so a one finger drag pans. */
    fun isZoomedIn(scale: Double): Boolean = scale > ZoomTransform.ZOOMED_IN_ABOVE
}
