package moe.boundless.feature.security.parental

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the Parental Controls page has been unlocked in this run of the app. It is never stored: a cold launch always asks for the
 * PIN again, the way a real parental gate should.
 */
public class ParentalSession internal constructor() {
    private val mutableUnlocked = MutableStateFlow(false)

    /** True from a correct PIN until the app is closed or Parental Controls are disabled. */
    public val unlocked: StateFlow<Boolean> = mutableUnlocked.asStateFlow()

    internal fun unlock() {
        mutableUnlocked.value = true
    }

    internal fun lock() {
        mutableUnlocked.value = false
    }
}
