package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.ReaderKind
import kotlin.math.abs
import kotlin.math.round

/** What the quick menu of the auto play button sets: how fast a long strip scrolls, or how long a paged comic waits before it turns. */
public enum class AutoPlayKind {
    /** Points per second. */
    Strip,

    /** Seconds between two page turns. */
    Pages,
}

/** The three named speeds of the quick menu. */
public enum class AutoPlayPreset { Slow, Medium, Fast }

/**
 * The quick menu of the auto play button, decided from the state: which speed it sets, where it stands, its range and the named speeds.
 * [value] is 0 when a paged comic's interval is Off, so the menu says so and Play waits for a speed.
 */
public data class AutoPlayMenu(
    val kind: AutoPlayKind,
    val value: Double,
    val min: Double,
    val max: Double,
    val step: Double,
    val playing: Boolean,
) {
    /** Whether a paged comic has no interval, so auto play has nothing to run. */
    val off: Boolean get() = kind == AutoPlayKind.Pages && value < min

    /** The speed of a named preset. */
    public fun speedOf(preset: AutoPlayPreset): Double =
        when (kind) {
            AutoPlayKind.Strip -> {
                when (preset) {
                    AutoPlayPreset.Slow -> SLOW_STRIP
                    AutoPlayPreset.Medium -> MEDIUM_STRIP
                    AutoPlayPreset.Fast -> FAST_STRIP
                }
            }

            AutoPlayKind.Pages -> {
                when (preset) {
                    AutoPlayPreset.Slow -> SLOW_PAGES
                    AutoPlayPreset.Medium -> MEDIUM_PAGES
                    AutoPlayPreset.Fast -> FAST_PAGES
                }
            }
        }

    /** The preset the current speed is, or null between them. */
    public val preset: AutoPlayPreset? get() = AutoPlayPreset.entries.firstOrNull { abs(speedOf(it) - value) < step / 2 }

    /** [value] held to the range and the step, as a slider hands it. */
    public fun snapped(raw: Double): Double {
        val clamped = raw.coerceIn(min, max)
        return (min + round((clamped - min) / step) * step).coerceIn(min, max)
    }

    private companion object {
        const val SLOW_STRIP = 40.0
        const val MEDIUM_STRIP = 80.0
        const val FAST_STRIP = 140.0
        const val SLOW_PAGES = 12.0
        const val MEDIUM_PAGES = 6.0
        const val FAST_PAGES = 3.0
    }
}

/** Builds the quick menu of the auto play button. */
public object AutoPlayMenus {
    /** The longest wait between two page turns the setting allows. */
    public const val MAX_SECONDS: Double = 60.0

    private const val STRIP_STEP = 5.0

    /** The menu for the open reader, or null where auto play does not exist: a novel, or before the reader is open. */
    public fun of(state: ReaderUiState): AutoPlayMenu? {
        if (state.kind != ReaderKind.Comic) return null
        val settings = state.comicSettings
        return if (settings.readingMode.isLongStrip) {
            AutoPlayMenu(
                AutoPlayKind.Strip,
                settings.autoScrollSpeed,
                ComicReaderSettings.MIN_SCROLL_SPEED,
                ComicReaderSettings.MAX_SCROLL_SPEED,
                STRIP_STEP,
                state.autoScroll.playing,
            )
        } else {
            AutoPlayMenu(AutoPlayKind.Pages, settings.autoPageTurnSeconds.toDouble(), 1.0, MAX_SECONDS, 1.0, state.autoScroll.playing)
        }
    }
}
