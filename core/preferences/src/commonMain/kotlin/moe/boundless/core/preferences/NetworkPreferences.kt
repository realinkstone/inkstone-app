package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.network.NetworkSettings

/** How the app uses the connection. Stored on this device and never carried in a backup. */
public interface NetworkPreferences {
    public val settings: Flow<NetworkSettings>

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (NetworkSettings) -> NetworkSettings)

    /** The settings as they are now. */
    public suspend fun current(): NetworkSettings
}
