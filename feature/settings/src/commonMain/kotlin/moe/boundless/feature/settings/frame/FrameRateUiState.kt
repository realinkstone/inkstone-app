package moe.boundless.feature.settings.frame

import moe.boundless.core.model.FrameRateArea
import moe.boundless.core.model.FrameRateChoice

/** One area and what it draws at. [own] is null while it follows the app's choice. */
public data class FrameRateRow(
    val area: FrameRateArea,
    val own: FrameRateChoice?,
    val effective: FrameRateChoice,
)

/** Everything the Frame Rate settings show. */
public data class FrameRateUiState(
    val isLoaded: Boolean = false,
    /** What every area draws at unless it has its own. */
    val base: FrameRateChoice = FrameRateChoice.Maximum,
    val rows: List<FrameRateRow> = emptyList(),
    /** The choices this display can reach: Maximum, and each lock at or below its top rate. */
    val options: List<FrameRateChoice> = FrameRateChoice.entries,
    /** The display's top rate, or 0 until the screen has told. */
    val deviceHertz: Int = 0,
) {
    /** Whether anything differs from a fresh install. */
    val isCustom: Boolean get() = base != FrameRateChoice.Maximum || rows.any { it.own != null }
}

/** What the reader can do with the frame rates. */
public sealed interface FrameRateEvent {
    /** The screen reports the display's top refresh rate, so the options never offer a rate the display cannot reach. */
    public data class SetDeviceHertz(
        val hertz: Int,
    ) : FrameRateEvent

    /** Sets what the whole app draws at. */
    public data class SetBase(
        val choice: FrameRateChoice,
    ) : FrameRateEvent

    /** Gives [area] its own rate, or lets it follow the app again when [choice] is null. */
    public data class SetArea(
        val area: FrameRateArea,
        val choice: FrameRateChoice?,
    ) : FrameRateEvent

    /** Back to Maximum everywhere. */
    public data object Reset : FrameRateEvent
}
