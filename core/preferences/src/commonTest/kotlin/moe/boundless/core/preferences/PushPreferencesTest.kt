package moe.boundless.core.preferences

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PushPreferencesTest {
    private val preferences: PushPreferences = DataStorePushPreferences(MemoryPreferencesStore())

    @Test
    fun `push is off until the reader turns it on`() =
        runTest {
            assertFalse(preferences.isEnabled())
        }

    @Test
    fun `the choice is remembered both ways`() =
        runTest {
            preferences.setEnabled(true)
            assertTrue(preferences.enabled.first())

            preferences.setEnabled(false)
            assertEquals(false, preferences.enabled.first())
        }
}
