package moe.boundless.core.preferences

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.security.AppLockSettings
import moe.boundless.core.model.security.LockoutState
import moe.boundless.core.model.security.ScreenshotPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppLockPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: AppLockPreferences = DataStoreAppLockPreferences(store)

    @Test
    fun `a fresh install has the lock off and never saved`() =
        runTest {
            assertEquals(AppLockSettings(), preferences.settings.first())
            assertFalse(preferences.wasEverSaved())
            assertEquals(LockoutState(), preferences.lockout())
        }

    @Test
    fun `every field is remembered and marks the settings as saved`() =
        runTest {
            val chosen =
                AppLockSettings(
                    isEnabled = true,
                    useBiometric = false,
                    graceMinutes = AppLockSettings.GRACE_ALWAYS,
                    hideInAppSwitcher = true,
                    screenshotPolicy = ScreenshotPolicy.BlockAlways,
                    needsNewPin = true,
                )
            preferences.update { chosen }
            assertEquals(chosen, DataStoreAppLockPreferences(store).settings.first())
            assertTrue(preferences.wasEverSaved())
        }

    @Test
    fun `turning the lock off still counts as saved`() =
        runTest {
            preferences.update { it.copy(isEnabled = true) }
            preferences.update { it.copy(isEnabled = false) }
            assertTrue(preferences.wasEverSaved())
        }

    @Test
    fun `a grace value outside the choices reads as the default`() =
        runTest {
            preferences.update { it.copy(graceMinutes = 7) }
            assertEquals(AppLockSettings.DEFAULT_GRACE_MINUTES, preferences.settings.first().graceMinutes)
        }

    @Test
    fun `the lockout survives a new store over the same file and clears`() =
        runTest {
            preferences.setLockout(LockoutState(6, 99_000))
            assertEquals(LockoutState(6, 99_000), DataStoreAppLockPreferences(store).lockout())
            preferences.setLockout(LockoutState())
            assertEquals(LockoutState(), preferences.lockout())
        }

    @Test
    fun `a settings write does not touch the lockout`() =
        runTest {
            preferences.setLockout(LockoutState(3, null))
            preferences.update { it.copy(isEnabled = true) }
            assertEquals(3, preferences.lockout().failedAttempts)
        }
}
