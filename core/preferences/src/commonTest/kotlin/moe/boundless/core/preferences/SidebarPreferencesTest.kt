package moe.boundless.core.preferences

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.navigation.SidebarPreference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The sidebar preference and the hint store of the Flutter app, over the real DataStore keys. */
class SidebarPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: SidebarPreferences = DataStoreSidebarPreferences(store)

    @Test
    fun `a fresh install docks the sidebar automatically and has never summoned it`() =
        runTest {
            assertEquals(SidebarPreference.Auto, preferences.preference.first())
            assertFalse(preferences.summonLearned.first())
        }

    @Test
    fun `each preference is remembered`() =
        runTest {
            for (choice in SidebarPreference.entries) {
                preferences.setPreference(choice)

                assertEquals(choice, preferences.preference.first())
            }
        }

    @Test
    fun `a name this build does not know reads as automatic`() =
        runTest {
            store.edit { it[stringPreferencesKey("nav_sidebar_preference")] = "sideways" }

            assertEquals(SidebarPreference.Auto, preferences.preference.first())
        }

    @Test
    fun `the preference is stored under the Flutter names`() =
        runTest {
            preferences.setPreference(SidebarPreference.Hidden)

            assertEquals("hidden", store.data.first()[stringPreferencesKey("nav_sidebar_preference")])
        }

    @Test
    fun `the cinematic rail is off on a fresh install and remembered once chosen`() =
        runTest {
            assertFalse(preferences.cinematic.first())

            preferences.setCinematic(true)
            assertTrue(preferences.cinematic.first())

            preferences.setCinematic(false)
            assertFalse(preferences.cinematic.first())
        }

    @Test
    fun `summoning the sidebar once is remembered for good`() =
        runTest {
            preferences.markSummonLearned()
            preferences.markSummonLearned()

            assertTrue(preferences.summonLearned.first())
        }

    @Test
    fun `learning the hint leaves the preference alone`() =
        runTest {
            preferences.setPreference(SidebarPreference.Shown)
            preferences.markSummonLearned()

            assertEquals(SidebarPreference.Shown, preferences.preference.first())
        }
}
