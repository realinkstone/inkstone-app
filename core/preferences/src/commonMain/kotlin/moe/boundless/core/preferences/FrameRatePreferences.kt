package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.FrameRateSettings

/**
 * How fast each part of the app may draw (a Maximum that is unlocked, or a locked rate, for the whole app and for each area). It is
 * device local: a phone and a tablet have different displays.
 */
public interface FrameRatePreferences {
    /** The settings now and after every change. A fresh install is Maximum everywhere. */
    public val settings: Flow<FrameRateSettings>

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (FrameRateSettings) -> FrameRateSettings)
}
