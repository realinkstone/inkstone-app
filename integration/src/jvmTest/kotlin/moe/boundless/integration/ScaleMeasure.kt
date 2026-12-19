package moe.boundless.integration

import kotlin.time.Duration
import kotlin.time.TimeSource

/** The time [block] took, with its result. */
internal inline fun <T> timed(block: () -> T): Pair<T, Duration> {
    val mark = TimeSource.Monotonic.markNow()
    val result = block()
    return result to mark.elapsedNow()
}

/** The value at the [percent]th percentile of [samples], by the nearest rank. */
internal fun percentile(
    samples: List<Duration>,
    percent: Int,
): Duration {
    require(samples.isNotEmpty())
    val sorted = samples.sorted()
    val rank = ((percent / 100.0) * sorted.size).toInt().coerceIn(1, sorted.size)
    return sorted[rank - 1]
}
