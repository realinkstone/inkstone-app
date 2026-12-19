package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.library.UpcomingSettings

/**
 * The Upcoming tab's settings (see [UpcomingSettings]). One typed value, so a screen reads it once and a write changes the fields
 * it names atomically. Damaged text reads as the defaults, field by field.
 */
public interface UpcomingPreferences {
    /** The settings now and after every change. */
    public val settings: Flow<UpcomingSettings>

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (UpcomingSettings) -> UpcomingSettings)
}
