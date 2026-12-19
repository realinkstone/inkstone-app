package moe.boundless.kmp.series.accent

import moe.boundless.core.model.design.AccentPalette
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.Argb

/**
 * The quiet switch from the app's accent to a cover's (design 7.3): about 200 ms, in a few steps. A theme is one object built
 * from its accent, so the switch builds a handful of palettes along the way and not one per frame. Pure.
 */
internal object CoverAccentSteps {
    /** How long the switch takes. */
    const val SWITCH_MILLIS = 200

    /** How many distinct palettes the switch passes through after the app's own. */
    const val STEPS = 6

    /** [progress] (0 to 1) snapped up to the next of [STEPS] levels, so equal frames share one palette. */
    fun quantize(progress: Float): Float {
        if (progress.isNaN() || progress <= 0f) return 0f
        if (progress >= 1f) return 1f
        return kotlin.math.ceil(progress * STEPS) / STEPS
    }

    /**
     * The palette at [progress] on the way from the app's accent (tint [globalTint]) to the cover's [seed], or null while the
     * switch has not begun, which means the app's own palette. Its end is exactly the cover's palette.
     */
    fun paletteAt(
        globalTint: Int,
        seed: Int,
        progress: Float,
        id: String,
    ): AccentPalette? {
        val level = quantize(progress)
        return when {
            level <= 0f -> null
            level >= 1f -> AccentPalettes.fromSeed(seed, id)
            else -> AccentPalettes.fromSeed(Argb.lerp(globalTint, seed, level.toDouble()), id)
        }
    }

    /** What every cover palette's id starts with, so the page can tell the cover's accent from a chosen one. */
    const val ID_PREFIX = "cover:"

    /** The id of the palette made from the cover filed under [coverKey]. */
    fun idOf(coverKey: String): String = ID_PREFIX + coverKey
}
