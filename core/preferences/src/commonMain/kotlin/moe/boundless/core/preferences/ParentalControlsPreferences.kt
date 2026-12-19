package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.security.ParentalSettings

/**
 * The Parental Controls settings (the reading-hours window, the keyword blocklist) and the lockout of its PIN. The PIN itself is a
 * secret and lives in the `PinVault`. A backup carries the settings, with the reading hours forced off unless this device has a PIN.
 */
public interface ParentalControlsPreferences : LockoutStore {
    /** The settings now and after every change. A fresh install has nothing set. */
    public val settings: Flow<ParentalSettings>

    /** Applies [change] to the stored settings in one atomic write. The minutes of the window are pulled into a day. */
    public suspend fun update(change: (ParentalSettings) -> ParentalSettings)
}
