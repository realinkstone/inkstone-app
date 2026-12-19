package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.downloads.DownloadSettings

/** The Downloads settings (the Flutter `DownloadPreferencesStore`). Same shape and rules as [LibraryPreferences]. */
public interface DownloadPreferences {
    /** The settings now and after every change. A fresh install is `DownloadSettings()`. */
    public val settings: Flow<DownloadSettings>

    /** Applies [change] to the stored settings in one atomic write. A number outside its bounds is pulled in. */
    public suspend fun update(change: (DownloadSettings) -> DownloadSettings)
}
