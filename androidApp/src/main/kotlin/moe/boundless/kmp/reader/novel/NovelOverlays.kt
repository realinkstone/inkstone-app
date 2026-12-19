package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.EinkRefresh
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.TintBlendMode
import moe.boundless.kmp.reader.comic.DimmerPlan
import moe.boundless.kmp.reader.comic.FlashPlan
import kotlin.math.roundToInt

/** The two overlays the novel settings describe, in the plans the comic's views draw. */
internal object NovelOverlays {
    private const val BYTE = 255
    private const val ALPHA_SHIFT = 24
    private const val COLOR_MASK = 0x00FFFFFF
    private const val PERCENT = 100.0

    /** The dimmer for [settings], or null when it is off: a plain wash of the chosen colour at the chosen opacity. */
    fun dimmer(settings: NovelReaderSettings): DimmerPlan? {
        if (!settings.dimmerEnabled) return null
        val alpha = (settings.dimmerOpacity.coerceIn(0.0, PERCENT) / PERCENT * BYTE).roundToInt()
        return DimmerPlan((alpha shl ALPHA_SHIFT) or (settings.dimmerColor.argb and COLOR_MASK), TintBlendMode.Normal)
    }

    /** The flash for [settings]: white unless the reader chose black, never a theme colour, because it must be stark. */
    fun flash(settings: NovelReaderSettings): FlashPlan =
        FlashPlan(
            argb = settings.flashColor.argb,
            fadeMillis = EinkRefresh.FADE_MILLIS,
            holdMillis = EinkRefresh.clampHoldMillis(settings.flashDurationMs),
        )

    /** Whether e-ink mode is on and the device can do it: animations and the page curl are off then. */
    fun einkActive(
        settings: NovelReaderSettings,
        supportsEink: Boolean,
    ): Boolean = EinkRefresh.active(settings.einkMode, supportsEink)

    /** Whether the drag past an end of a text shorter than its viewport still pulls (Pull, Auto Advance and Infinite Scroll). */
    fun overscrollsShortContent(navigation: ChapterNavigationSettings): Boolean = navigation.overscrollsShortContent(strip = false)
}
