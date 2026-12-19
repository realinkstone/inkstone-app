package moe.boundless.feature.security

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.security.LockoutState
import moe.boundless.core.model.security.ParentalSettings
import moe.boundless.core.preferences.ParentalControlsPreferences

internal class FakeParentalPreferences(
    initial: ParentalSettings = ParentalSettings(),
) : ParentalControlsPreferences {
    private val current = MutableStateFlow(initial)
    private var lockout = LockoutState()

    override val settings: Flow<ParentalSettings> = current

    override suspend fun update(change: (ParentalSettings) -> ParentalSettings) {
        current.value = change(current.value).bounded()
    }

    override suspend fun lockout(): LockoutState = lockout

    override suspend fun setLockout(state: LockoutState) {
        lockout = state
    }

    val now: ParentalSettings get() = current.value
}
