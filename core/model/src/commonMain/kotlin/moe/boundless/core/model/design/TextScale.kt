package moe.boundless.core.model.design

import kotlin.math.round
import kotlin.math.roundToInt

/** The smallest in app text size factor. */
public const val TEXT_SCALE_MIN: Double = 0.85

/** The largest in app text size factor. */
public const val TEXT_SCALE_MAX: Double = 1.30

/** The step between in app text size factors. */
public const val TEXT_SCALE_STEP: Double = 0.05

/** The text size factor that changes nothing. */
public const val TEXT_SCALE_DEFAULT: Double = 1.0

private const val HUNDRED = 100.0

/**
 * [value] clamped to [TEXT_SCALE_MIN] to [TEXT_SCALE_MAX] and snapped to the nearest [TEXT_SCALE_STEP], rounded to 2 decimals so
 * 1.1 is 1.1 and not 1.0999999999999999. [TEXT_SCALE_DEFAULT] for NaN or an infinity.
 */
public fun normalizeUiTextScale(value: Double): Double {
    if (!value.isFinite()) return TEXT_SCALE_DEFAULT
    val steps = ((value.coerceIn(TEXT_SCALE_MIN, TEXT_SCALE_MAX) - TEXT_SCALE_MIN) / TEXT_SCALE_STEP).roundToInt()
    return round((TEXT_SCALE_MIN + steps * TEXT_SCALE_STEP) * HUNDRED) / HUNDRED
}

/**
 * The size factor to apply to text: the OS scale times the in app factor, so the in app size multiplies the OS setting and
 * never replaces it (the Flutter `ScaledTextScaler`). A factor of 1.0 returns [osScale] untouched.
 */
public fun combinedTextScale(
    osScale: Double,
    uiScale: Double,
): Double = if (uiScale == TEXT_SCALE_DEFAULT) osScale else osScale * uiScale
