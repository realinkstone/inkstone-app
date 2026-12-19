package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.reminders.ReminderSettings

/** The two local reminders the reader turned on, and the weekly target. Device local. */
public interface ReminderPreferences {
    public val settings: Flow<ReminderSettings>

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (ReminderSettings) -> ReminderSettings)

    /** The settings as they are now, for a worker that fires while no screen is open. */
    public suspend fun current(): ReminderSettings
}
