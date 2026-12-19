package moe.boundless.core.model.reader

/**
 * Pure rules for the e-ink refresh flash, shared by the comic reader and the novel reader so there is one flash
 * implementation. The flash is a full screen wash of [FlashColor] that fades in for [FADE_MILLIS] and is held for the
 * configured time on top of it.
 */
public object EinkRefresh {
    /** Fewest page turns between flashes. */
    public const val MIN_EVERY_PAGES: Int = 1

    /** Most page turns between flashes. */
    public const val MAX_EVERY_PAGES: Int = 10

    /** Shortest hold in milliseconds. */
    public const val MIN_HOLD_MILLIS: Int = 50

    /** Longest hold in milliseconds. */
    public const val MAX_HOLD_MILLIS: Int = 1000

    /** The comic reader's default hold in milliseconds. */
    public const val DEFAULT_HOLD_MILLIS: Int = 80

    /** The fade of the flash overlay in milliseconds. The hold is added on top of it and never replaces it. */
    public const val FADE_MILLIS: Int = 60

    /** E-ink mode only does anything where e-ink hardware exists (Android), so a stored true stays inert elsewhere. */
    public fun active(
        einkMode: Boolean,
        supported: Boolean,
    ): Boolean = einkMode && supported

    /** The master flash switch: the saved toggle, or e-ink mode. */
    public fun flashEnabled(
        flashOnPageChange: Boolean,
        einkActive: Boolean,
    ): Boolean = flashOnPageChange || einkActive

    /** E-ink mode swaps the page curl for a plain page change. */
    public fun curlEnabled(
        pageCurl: Boolean,
        einkActive: Boolean,
    ): Boolean = pageCurl && !einkActive

    /** E-ink mode turns every animated transition off. */
    public fun animateEnabled(
        animate: Boolean,
        einkActive: Boolean,
    ): Boolean = animate && !einkActive

    /** Taps flash from their own handler; a swipe has none, so it flashes only once e-ink mode asks every page change to. */
    public fun flashesOnSwipe(einkActive: Boolean): Boolean = einkActive

    /** [value] held to 1 to 10. */
    public fun clampEvery(value: Int): Int = value.coerceIn(MIN_EVERY_PAGES, MAX_EVERY_PAGES)

    /** [value] held to 50 to 1000 milliseconds. */
    public fun clampHoldMillis(value: Int): Int = value.coerceIn(MIN_HOLD_MILLIS, MAX_HOLD_MILLIS)
}

/** Counts page turns and answers whether the current one should flash. */
public class FlashCounter {
    private var turns = 0

    /** Registers one page turn and returns true on every [every]th one. A turn while [enabled] is false is not counted. */
    public fun turn(
        enabled: Boolean,
        every: Int,
    ): Boolean {
        if (!enabled) return false
        turns++
        if (turns >= EinkRefresh.clampEvery(every)) {
            turns = 0
            return true
        }
        return false
    }

    /** Called on a chapter change so the cadence starts over. */
    public fun reset() {
        turns = 0
    }
}
