package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.security.AppLockSettings

/**
 * The App Lock settings and the lockout of its PIN. The PIN itself is a secret and lives in the `PinVault`, never here. The
 * settings are device local in the sense that no PIN travels, but a backup carries them (with the lock forced off unless this
 * device has a PIN, see the blob sanitizer).
 */
public interface AppLockPreferences : LockoutStore {
    /** The settings now and after every change. A fresh install has the lock off. */
    public val settings: Flow<AppLockSettings>

    /** Whether the settings were ever written on this install. A PIN with no settings is from an earlier install and is not trusted. */
    public suspend fun wasEverSaved(): Boolean

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (AppLockSettings) -> AppLockSettings)
}
