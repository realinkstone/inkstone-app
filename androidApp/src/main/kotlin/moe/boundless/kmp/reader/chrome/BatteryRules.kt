package moe.boundless.kmp.reader.chrome

import moe.boundless.core.model.reader.ReaderLabels
import moe.boundless.feature.reader.rules.BatteryReading

/** What one battery read means for the bar: the value to show and whether to try again soon. */
internal data class BatteryStep(
    val value: BatteryReading?,
    val retrySoon: Boolean,
)

/** The rules of the bar's battery segment (ported from `_readBattery` and the battery label helpers). */
internal object BatteryRules {
    /** How long a lone failed read waits before the next try. */
    const val RETRY_MILLIS: Long = 3000L

    /**
     * The step after a read that answered [reading]. A miss while the probe has not given up keeps the last value and tries again
     * soon; a give up drops the value and stops. An unchanged reading is no change.
     */
    fun after(
        current: BatteryReading?,
        reading: BatteryReading?,
        gaveUp: Boolean,
    ): BatteryStep =
        when {
            reading == null && !gaveUp -> BatteryStep(current, retrySoon = true)
            else -> BatteryStep(reading, retrySoon = false)
        }

    /** The text of the level. Android reports exact values, so it never reads as an estimate. */
    fun label(level: Int): String = ReaderLabels.battery(level, estimates = false)

    /** The spoken form for a screen reader. */
    fun spoken(reading: BatteryReading): String = ReaderLabels.batterySpoken(reading.level, reading.charging, estimates = false)
}

/** When the clock of the bar next changes. */
internal object ClockTick {
    private const val MINUTE_MILLIS = 60_000L

    /** Past the boundary so the minute never lags by a tick that landed just before it. */
    private const val MARGIN_MILLIS = 50L

    /** How long from [nowMillis] (a wall clock time) until just past the next whole minute. */
    fun delayMillis(nowMillis: Long): Long = MINUTE_MILLIS - Math.floorMod(nowMillis, MINUTE_MILLIS) + MARGIN_MILLIS
}
