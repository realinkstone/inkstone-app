package moe.boundless.kmp.reader.settings

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** How a slider's value reads next to its title. */
internal enum class ValueKind {
    Percent,
    Points,
    Milliseconds,
    Multiplier,
    Seconds,
    PixelsPerSecond,
    EveryPage,
    EveryPages,
    Off,
    Plain,
}

/** A value ready to be put into its string: the [kind] picks the format and [number] fills it, already rounded for reading. */
internal data class SliderLabel(
    val kind: ValueKind,
    val number: String,
)

/** The pure rules of the slider rows: what the value says, and the grid it moves on. */
internal object SliderRules {
    /** The most ticks a slider draws; a finer one moves continuously and snaps the value as it goes. */
    const val MAX_TICKS: Int = 24

    private const val EPSILON: Double = 1e-9
    private const val MICRO: Double = 1_000_000.0

    private val percent =
        setOf(
            "brightness",
            "contrast",
            "saturation",
            "dimmerOpacity",
            "cropAmount",
            "volumeKeyScrollPercent",
            "fontSize",
            "margins",
            "marginsVertical",
        )
    private val points = setOf("pageSpacing", "longStripSidePadding", "paragraphSpacing")

    /** What the value of the slider [id] says, the way the Flutter slider chip does. */
    fun label(
        id: String,
        value: Double,
    ): SliderLabel {
        val whole = value.roundToInt().toString()
        return when {
            id in percent -> {
                SliderLabel(ValueKind.Percent, whole)
            }

            id in points -> {
                SliderLabel(ValueKind.Points, whole)
            }

            id == "flashDurationMs" -> {
                SliderLabel(ValueKind.Milliseconds, whole)
            }

            id == "lineSpacing" -> {
                SliderLabel(ValueKind.Multiplier, oneDecimal(value))
            }

            id == "postScrollTapCooldown" -> {
                SliderLabel(ValueKind.Seconds, oneDecimal(value))
            }

            id == "autoScrollSpeed" -> {
                SliderLabel(ValueKind.PixelsPerSecond, whole)
            }

            id == "flashEveryPages" -> {
                if (value.roundToInt() ==
                    1
                ) {
                    SliderLabel(ValueKind.EveryPage, whole)
                } else {
                    SliderLabel(ValueKind.EveryPages, whole)
                }
            }

            id == "autoPageTurnSeconds" -> {
                if (value.roundToInt() ==
                    0
                ) {
                    SliderLabel(ValueKind.Off, whole)
                } else {
                    SliderLabel(ValueKind.Seconds, whole)
                }
            }

            else -> {
                SliderLabel(ValueKind.Plain, whole)
            }
        }
    }

    /** [value] with one digit after the point, the same in every locale (the Dart `toStringAsFixed(1)`). */
    fun oneDecimal(value: Double): String {
        val tenths = (value * 10.0).roundToInt()
        val sign = if (tenths < 0) "-" else ""
        return sign + abs(tenths) / 10 + "." + abs(tenths) % 10
    }

    /** The last value on the grid that starts at [min] and moves by [step]; [max] itself when [step] does not divide the range. */
    fun gridMax(
        min: Double,
        max: Double,
        step: Double,
    ): Double {
        if (step <= 0.0 || max <= min) return max
        return tidy(min + floor((max - min) / step + EPSILON) * step)
    }

    /** [value] held to the range and moved to the nearest step, without the noise a repeated addition of 0.1 leaves. */
    fun snap(
        value: Double,
        min: Double,
        max: Double,
        step: Double,
    ): Double {
        if (step <= 0.0 || max <= min) return value.coerceIn(min, max.coerceAtLeast(min))
        val top = gridMax(min, max, step)
        val ticks = ((value.coerceIn(min, top) - min) / step).roundToInt()
        return tidy(min + ticks * step).coerceIn(min, top)
    }

    /** The `steps` of a Material slider over this grid: the ticks between the ends, or 0 when there are too many to draw. */
    fun steps(
        min: Double,
        max: Double,
        step: Double,
    ): Int {
        if (step <= 0.0 || max <= min) return 0
        val intervals = floor((max - min) / step + EPSILON).toInt()
        return if (intervals - 1 in 1..MAX_TICKS) intervals - 1 else 0
    }

    private fun tidy(value: Double): Double = (value * MICRO).roundToLong() / MICRO
}
