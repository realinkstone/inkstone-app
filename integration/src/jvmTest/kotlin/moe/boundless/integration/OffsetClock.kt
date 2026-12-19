package moe.boundless.integration

import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/**
 * The wall clock plus an offset a test moves forward, so "twelve hours later" costs no waiting. Time still runs on its own,
 * which real threads and real timeouts need, and [advance] only adds to it. It is safe to read from any thread.
 */
internal class OffsetClock : Clock {
    private val offsetMillis = AtomicLong(0L)

    override fun now(): Instant = Clock.System.now() + offsetMillis.get().milliseconds

    /** Moves the clock forward by [by]. */
    fun advance(by: Duration) {
        offsetMillis.addAndGet(by.inWholeMilliseconds)
    }
}
