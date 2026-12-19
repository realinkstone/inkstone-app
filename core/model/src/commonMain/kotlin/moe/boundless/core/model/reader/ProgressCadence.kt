package moe.boundless.core.model.reader

/**
 * When an open reader writes its position. The position is saved on this device every [WRITE_INTERVAL_MILLIS] while it
 * moves, pushed to the account at most every [PUSH_INTERVAL_MILLIS], and written at once when the reader is left or the app
 * is hidden. Ported from `reader_progress_cadence.dart`.
 */
public object ProgressCadence {
    /** How often an open reader saves its position on this device. */
    public const val WRITE_INTERVAL_MILLIS: Long = 4_000L

    /** The soonest a reader that keeps moving pushes its position to the account again. Leaving pushes at once. */
    public const val PUSH_INTERVAL_MILLIS: Long = 45_000L

    /** A move smaller than half a percent is not worth a write. */
    public const val MIN_STEP: Double = 0.005

    /** Whether the position now differs enough from the last one written: another chapter, or a move of at least half a percent. */
    public fun shouldWrite(
        lastChapterId: String?,
        lastFraction: Double,
        chapterId: String,
        fraction: Double,
    ): Boolean = chapterId != lastChapterId || kotlin.math.abs(fraction - lastFraction) >= MIN_STEP

    /**
     * A resume that has not landed reads 0 for a position it was asked to restore; writing that 0 would erase the saved
     * position. True while the seed must be held in place of [fraction].
     */
    public fun holdsUnlandedSeed(
        seedFraction: Double?,
        fraction: Double,
    ): Boolean = seedFraction != null && fraction < MIN_STEP
}
