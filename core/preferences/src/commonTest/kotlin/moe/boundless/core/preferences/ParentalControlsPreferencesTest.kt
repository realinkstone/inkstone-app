package moe.boundless.core.preferences

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.security.LockoutState
import moe.boundless.core.model.security.ParentalSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class ParentalControlsPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: ParentalControlsPreferences = DataStoreParentalControlsPreferences(store)

    @Test
    fun `a fresh install has nothing set`() =
        runTest {
            assertEquals(ParentalSettings(), preferences.settings.first())
            assertEquals(LockoutState(), preferences.lockout())
        }

    @Test
    fun `every field is remembered keywords in their order`() =
        runTest {
            val chosen =
                ParentalSettings(
                    readingHoursEnabled = true,
                    startMinute = 420,
                    endMinute = 1260,
                    blockedKeywords = listOf("gore", "ecchi", "a \"quoted\" one"),
                    needsNewPin = true,
                )
            preferences.update { chosen }
            assertEquals(chosen, DataStoreParentalControlsPreferences(store).settings.first())
        }

    @Test
    fun `minutes outside a day are pulled in on write and on read`() =
        runTest {
            preferences.update { it.copy(startMinute = -3, endMinute = 5000) }
            val read = preferences.settings.first()
            assertEquals(0, read.startMinute)
            assertEquals(1439, read.endMinute)
        }

    @Test
    fun `an update sees the stored value so two writers do not lose each other`() =
        runTest {
            preferences.update { it.withKeyword("gore") }
            preferences.update { it.withKeyword("ecchi") }
            assertEquals(listOf("gore", "ecchi"), preferences.settings.first().blockedKeywords)
        }

    @Test
    fun `the lockout survives a new store over the same file and clears`() =
        runTest {
            preferences.setLockout(LockoutState(7, 123_000))
            assertEquals(LockoutState(7, 123_000), DataStoreParentalControlsPreferences(store).lockout())
            preferences.setLockout(LockoutState())
            assertEquals(LockoutState(), preferences.lockout())
        }
}
