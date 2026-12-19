package moe.boundless.core.preferences

import moe.boundless.core.model.security.LockoutState

/** Where a PIN's wrong guess count and lockout deadline live. It is stored, so quitting the app does not reset the ladder. */
public interface LockoutStore {
    /** The lockout state now. */
    public suspend fun lockout(): LockoutState

    /** Replaces the lockout state. */
    public suspend fun setLockout(state: LockoutState)
}
