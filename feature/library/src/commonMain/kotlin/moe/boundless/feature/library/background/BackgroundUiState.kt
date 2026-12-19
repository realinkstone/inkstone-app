package moe.boundless.feature.library.background

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.design.ARTWORK_BLUR_DEFAULT
import moe.boundless.core.model.design.ARTWORK_OPACITY_DEFAULT
import moe.boundless.core.model.design.ARTWORK_OVERLAY_DEFAULT
import moe.boundless.core.model.design.ArtworkSource
import moe.boundless.core.model.design.BackgroundStyle

/**
 * What the Background page shows, and what the app draws behind every page: the stored choices beside the artwork the source
 * picks now. [artwork] is null while the library has no title the content rules allow, and then the background is the plain page.
 */
public data class BackgroundUiState(
    val isLoaded: Boolean = false,
    val style: BackgroundStyle = BackgroundStyle.Default,
    val source: ArtworkSource = ArtworkSource.Default,
    /** How opaque the artwork is, 0 to 100. */
    val opacity: Int = ARTWORK_OPACITY_DEFAULT,
    /** How strong the dark wash over the artwork is, 0 to 100. */
    val overlay: Int = ARTWORK_OVERLAY_DEFAULT,
    /** How much the artwork is blurred, 0 to 100. */
    val blur: Int = ARTWORK_BLUR_DEFAULT,
    val artwork: ImageRef? = null,
) {
    /** Whether artwork is drawn: a style other than the plain page, and a cover to draw. */
    val showsArtwork: Boolean get() = style != BackgroundStyle.Standard && artwork != null
}

/** What the reader can do on the Background page. Each one stores its setting and the whole app redraws at once. */
public sealed interface BackgroundEvent {
    /** Picks the plain page, blurred artwork or the artwork gallery. */
    public data class SetStyle(
        val style: BackgroundStyle,
    ) : BackgroundEvent

    /** Picks which title the artwork is the cover of. */
    public data class SetSource(
        val source: ArtworkSource,
    ) : BackgroundEvent

    /** Sets how opaque the artwork is, 0 to 100 (snapped to steps of 5). */
    public data class SetOpacity(
        val value: Int,
    ) : BackgroundEvent

    /** Sets how strong the dark wash over the artwork is, 0 to 100 (snapped to steps of 5). */
    public data class SetOverlay(
        val value: Int,
    ) : BackgroundEvent

    /** Sets how much the artwork is blurred, 0 to 100 (snapped to steps of 5). */
    public data class SetBlur(
        val value: Int,
    ) : BackgroundEvent

    /** Back to the plain page and the stock levels. */
    public data object RestoreDefaults : BackgroundEvent
}
