package moe.boundless.feature.reader.rules

/** A battery level 0 to 100 and whether it is charging. */
public data class BatteryReading(
    val level: Int,
    val charging: Boolean = false,
)

/**
 * The reader information bar's battery source rules (ported from `ReaderStatusService`). The platform reads the battery and
 * reports each answer here; a device that reports none (a desktop Mac) reads as null so the bar leaves the battery out. One
 * failure is transient (iOS answers -1 right after monitoring starts): the probe gives up only after [GIVE_UP_AFTER] in a row,
 * then asks again every [PROBE_EVERY_MILLIS].
 */
public class BatteryProbe {
    private var failures = 0
    private var probeAt: Long? = null

    /** True once repeated failures say there is no battery to read. */
    public val unavailable: Boolean get() = probeAt != null

    /** Whether to read the battery now: not while a give up is waiting for its next probe time. */
    public fun shouldRead(now: Long): Boolean {
        val at = probeAt ?: return true
        return now >= at
    }

    /** Records the platform's answer. A good reading resets the count; the [GIVE_UP_AFTER]th miss in a row gives up. */
    public fun record(
        reading: BatteryReading?,
        now: Long,
    ): BatteryReading? {
        if (reading != null) {
            failures = 0
            probeAt = null
            return reading
        }
        failures++
        if (failures >= GIVE_UP_AFTER) probeAt = now + PROBE_EVERY_MILLIS
        return null
    }

    /** How the information bar shows the level. */
    public companion object {
        /** Misses in a row before the probe gives up. */
        public const val GIVE_UP_AFTER: Int = 3

        /** How long a give up waits before one more probe. */
        public const val PROBE_EVERY_MILLIS: Long = 10 * 60 * 1000L
    }
}
