package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.EinkRefresh
import moe.boundless.core.model.reader.TintBlendMode

/** The dimmer drawn over the pages: the tint [argb] with its opacity in the alpha byte, composited with [blend]. */
internal data class DimmerPlan(
    val argb: Int,
    val blend: TintBlendMode,
)

/** The e-ink flash: a wash of [argb] that fades in for [fadeMillis] and is held for [holdMillis] before it fades out. */
internal data class FlashPlan(
    val argb: Int,
    val fadeMillis: Int,
    val holdMillis: Int,
)

/** The two overlays the settings describe. */
internal object OverlayPlan {
    private const val BYTE = 255
    private const val ALPHA_SHIFT = 24
    private const val COLOR_MASK = 0x00FFFFFF

    /** The dimmer for [settings], or null when it is off. Opacity is held to its 0 to 80 percent range. */
    fun dimmer(settings: ComicReaderSettings): DimmerPlan? {
        if (!settings.dimmerEnabled) return null
        val opacity = settings.dimmerOpacity.coerceIn(0.0, ComicReaderSettings.MAX_DIMMER) / 100
        val alpha = Math.round(opacity * BYTE).toInt()
        return DimmerPlan((alpha shl ALPHA_SHIFT) or (settings.dimmerColor.argb and COLOR_MASK), settings.tintBlendMode)
    }

    /** The flash for [settings]: white unless the reader chose black, never a theme colour, because it must be stark. */
    fun flash(settings: ComicReaderSettings): FlashPlan =
        FlashPlan(
            argb = settings.flashColor.argb,
            fadeMillis = EinkRefresh.FADE_MILLIS,
            holdMillis = EinkRefresh.clampHoldMillis(settings.flashDurationMs),
        )
}
