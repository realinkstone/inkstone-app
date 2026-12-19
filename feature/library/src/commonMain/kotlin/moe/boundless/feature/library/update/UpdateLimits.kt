package moe.boundless.feature.library.update

import moe.boundless.data.sources.runtime.MAX_LOADED_SOURCE_ENGINES
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The knobs of one check (the Flutter `LibrarySweepLimits`). Every source's JavaScript shares the cores of the device, so more
 * than a few titles in flight only buys waiting time back. A cap below one would never start anything, so it reads as one.
 */
internal data class UpdateLimits(
    /** Titles in flight at once across all sources. */
    val global: Int = DEFAULT_GLOBAL,
    /** Titles in flight at once for one source. A source that declared a rate limit gets one. */
    val perSource: Int = DEFAULT_PER_SOURCE,
    /** One title's fetch, the engine load included. */
    val titleTimeout: Duration = 20.seconds,
    /** A source that asks to be left alone for longer than this is left out of this check: the check does not sit waiting for it. */
    val maxPauseWait: Duration = 20.seconds,
    /** Failures in a row after which the rest of that source's titles are left out of this check. */
    val breakerThreshold: Int = 3,
    /** Results are applied in batches of this many titles... */
    val flushEvery: Int = 8,
    /** ...or after this long, whichever comes first. */
    val flushAfter: Duration = 500.milliseconds,
    /** Sources worked on at once. Each costs an engine load when it is first served, and the runtime keeps few engines loaded. */
    val openLanes: Int = DEFAULT_OPEN_LANES,
) {
    val openCap: Int get() = openLanes.coerceAtLeast(1)
    val globalCap: Int get() = global.coerceAtLeast(1)
    val perSourceCap: Int get() = perSource.coerceAtLeast(1)
    val breakerAfter: Int get() = breakerThreshold.coerceAtLeast(1)
    val batchSize: Int get() = flushEvery.coerceAtLeast(1)

    companion object {
        /** Phones and tablets. A Mac has the cores and the connection for a couple more and sets six (ADR 0014). */
        const val DEFAULT_GLOBAL: Int = 4
        const val DEFAULT_PER_SOURCE: Int = 2

        /** Two engines below the runtime's cap stay free for the reader's own screens. */
        const val DEFAULT_OPEN_LANES: Int = MAX_LOADED_SOURCE_ENGINES - 2
    }
}
