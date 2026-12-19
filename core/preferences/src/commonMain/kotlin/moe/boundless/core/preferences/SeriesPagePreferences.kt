package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.series.SeriesPageSettings

/** How the series page looks and where it opens. Stored on this device and carried in a backup. */
public interface SeriesPagePreferences {
    public val settings: Flow<SeriesPageSettings>

    /** What a series page does with its synopsis when the reader has not chosen: expanded on the Mac, collapsed elsewhere. */
    public val expandsSynopsisByDefault: Boolean

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (SeriesPageSettings) -> SeriesPageSettings)

    /** The settings as they are now. */
    public suspend fun current(): SeriesPageSettings

    /** Remembers the Info or Read page a series was left on. Any other page is ignored. */
    public suspend fun setLastPane(page: Int)
}
