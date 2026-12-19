package moe.boundless.kmp.ui.adaptive

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass

/**
 * How wide the window is, not the device: a foldable, a split screen and a phone in landscape are windows like any other
 * (ADR 0012). The lines are the Material ones, so this agrees with the navigation suite: compact is a bottom bar, medium
 * and expanded a rail, and expanded is where the series page gets two panes.
 */
internal enum class WindowWidthClass {
    Compact,
    Medium,
    Expanded,
    ;

    companion object {
        /** The first width of [Medium], in dp. */
        const val MEDIUM_MIN_DP: Int = 600

        /** The first width of [Expanded], in dp. */
        const val EXPANDED_MIN_DP: Int = 840

        /** The class of a window [widthDp] wide. */
        fun fromWidthDp(widthDp: Int): WindowWidthClass =
            when {
                widthDp >= EXPANDED_MIN_DP -> Expanded
                widthDp >= MEDIUM_MIN_DP -> Medium
                else -> Compact
            }

        /** The class of [sizeClass], whose width is already a bucket that starts at one of the two lines. */
        fun of(sizeClass: WindowSizeClass): WindowWidthClass = fromWidthDp(sizeClass.minWidthDp)
    }
}

/** The width class of the window this composable is in. It changes when the window is resized or the device is folded. */
@Composable
internal fun rememberWindowWidthClass(): WindowWidthClass = WindowWidthClass.of(currentWindowAdaptiveInfoV2().windowSizeClass)

/**
 * The width of the window in dp, which the grid rule needs to choose a tile size. It follows the window, so a split screen
 * or a fold changes it. A preview has no window, so it gets the width of a typical phone.
 */
@Composable
internal fun rememberWindowWidthDp(): Dp {
    val container = LocalWindowInfo.current.containerDpSize.width
    return if (container > 0.dp) container else PreviewWidth
}

private val PreviewWidth = 360.dp
