package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.panorama.CoverPanoramaSettings

/** Cover Panorama: whether series pages draw a large softly blurred cover that can drift, and how. Stored on this device and in a backup. */
public interface CoverPanoramaPreferences {
    public val settings: Flow<CoverPanoramaSettings>

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (CoverPanoramaSettings) -> CoverPanoramaSettings)

    /** The settings as they are now. */
    public suspend fun current(): CoverPanoramaSettings
}
