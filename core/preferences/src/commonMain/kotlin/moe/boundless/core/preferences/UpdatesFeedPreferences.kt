package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.library.UpdatesFeedSettings

/**
 * The Recent Updates options and the time the feed was last cleared. The options travel with backups under the Flutter key
 * `updates_feed_preferences_store_v1`; the clear time stays on this device, like the Flutter feed log it stands for.
 */
public interface UpdatesFeedPreferences {
    /** The options now and after every change. */
    public val settings: Flow<UpdatesFeedSettings>

    /** Applies [change] to the stored options in one atomic write. */
    public suspend fun update(change: (UpdatesFeedSettings) -> UpdatesFeedSettings)

    /** When the feed was last cleared, in epoch milliseconds, or 0 when it never was. */
    public val clearedAt: Flow<Long>

    /** Marks the feed cleared at [nowEpochMillis]: titles whose latest chapter is not newer are no longer listed. */
    public suspend fun clear(nowEpochMillis: Long)
}
