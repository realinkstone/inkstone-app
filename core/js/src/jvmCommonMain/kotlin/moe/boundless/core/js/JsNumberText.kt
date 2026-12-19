package moe.boundless.core.js

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs

private const val MAX_SIGNIFICANT_DIGITS = 17
private const val PLAIN_LIMIT = 21
private const val SMALL_LIMIT = -6

/**
 * [value] as JavaScript prints a number (ECMAScript Number::toString): the fewest digits that read back as the same
 * double, plain notation from 1e-6 up to 21 integer digits, an exponent beyond. QuickJS hands numbers to Kotlin as
 * doubles whose `toString` is another format (`3.0`, `1.0E21`), which the runtime contract does not allow.
 */
internal fun jsNumberText(value: Double): String {
    if (value.isNaN()) return "NaN"
    if (value == 0.0) return "0"
    if (value.isInfinite()) return if (value > 0) "Infinity" else "-Infinity"
    val (digits, pointPosition) = shortestDigits(abs(value))
    return (if (value < 0) "-" else "") + layout(digits, pointPosition)
}

/** The shortest digit string that reads back as [magnitude], and where the decimal point goes in front of it. */
private fun shortestDigits(magnitude: Double): Pair<String, Int> {
    val exact = BigDecimal(magnitude)
    // Rounding the exact value to n digits gives the closest n digit decimal, so if any n digit decimal reads back as the
    // same double, that one does. Seventeen digits always do.
    val rounded =
        (1..MAX_SIGNIFICANT_DIGITS)
            .asSequence()
            .map { digits -> exact.round(MathContext(digits, RoundingMode.HALF_EVEN)) }
            .firstOrNull { candidate -> candidate.toString().toDouble() == magnitude }
            ?: exact.round(MathContext(MAX_SIGNIFICANT_DIGITS, RoundingMode.HALF_EVEN))
    val unscaled = rounded.unscaledValue().toString()
    return Pair(unscaled.trimEnd('0'), unscaled.length - rounded.scale())
}

private fun layout(
    digits: String,
    pointPosition: Int,
): String {
    val count = digits.length
    return when {
        pointPosition in count..PLAIN_LIMIT -> {
            digits + "0".repeat(pointPosition - count)
        }

        pointPosition in 1..PLAIN_LIMIT -> {
            digits.substring(0, pointPosition) + "." + digits.substring(pointPosition)
        }

        pointPosition in (SMALL_LIMIT + 1)..0 -> {
            "0." + "0".repeat(-pointPosition) + digits
        }

        else -> {
            val exponent = pointPosition - 1
            val mantissa = if (count == 1) digits else digits.substring(0, 1) + "." + digits.substring(1)
            mantissa + "e" + (if (exponent < 0) "-" else "+") + abs(exponent)
        }
    }
}
