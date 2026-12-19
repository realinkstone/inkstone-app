package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.library.StatisticsSettings

/** The Statistics options: whether reading time is counted, the window and type of the figures, and the time left line of a title. */
public interface StatisticsPreferences {
    /** The options now and after every change. A fresh install is `StatisticsSettings()`. */
    public val settings: Flow<StatisticsSettings>

    /** Applies [change] to the stored options in one atomic write. */
    public suspend fun update(change: (StatisticsSettings) -> StatisticsSettings)
}
