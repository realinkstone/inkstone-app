package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.tracking.TrackAutomationSettings

/** The tracker automation the reader switched on: Auto Link and Auto Update Status per tracker, and the days before Dropped. */
public interface TrackAutomationPreferences {
    /** The settings now and after every change. A fresh install is `TrackAutomationSettings()`, everything off. */
    public val settings: Flow<TrackAutomationSettings>

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (TrackAutomationSettings) -> TrackAutomationSettings)
}
