package moe.boundless.core.testing

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** A [Clock] that only moves when a test says so. */
public class FakeClock(
    start: Instant = Instant.fromEpochMilliseconds(1_000_000),
) : Clock {
    private var current: Instant = start

    override fun now(): Instant = current

    private var ticks: Duration = Duration.ZERO

    /** A monotonic source that moves with [advance] and ignores [jump] and [set], like a real one when the date is changed. */
    public val monotonic: TimeSource =
        object : TimeSource {
            override fun markNow(): TimeMark {
                val at = ticks
                return object : TimeMark {
                    override fun elapsedNow(): Duration = ticks - at
                }
            }
        }

    /** Real time passing: both the wall clock and the monotonic source move. */
    public fun advance(by: Duration) {
        current += by
        ticks += by
    }

    /** The date being changed: only the wall clock moves. */
    public fun jump(by: Duration) {
        current += by
    }

    public fun set(to: Instant) {
        current = to
    }
}
