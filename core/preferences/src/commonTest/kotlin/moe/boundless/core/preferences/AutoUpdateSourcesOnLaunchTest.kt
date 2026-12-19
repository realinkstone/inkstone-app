package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.cash.turbine.test
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A DataStore that lives in memory, so these tests read and write real preference keys without a file. */
internal class MemoryPreferencesStore : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())

    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        val next = transform(state.value)
        state.value = next
        return next
    }
}

/** The update on launch flag: on until the reader turns it off. */
class AutoUpdateSourcesOnLaunchTest {
    private val preferences: AppPreferences = DataStoreAppPreferences(MemoryPreferencesStore())

    @Test
    fun `a fresh install updates sources on launch`() =
        runTest {
            assertEquals(true, preferences.autoUpdateSourcesOnLaunch.first())
        }

    @Test
    fun `turning it off is remembered`() =
        runTest {
            preferences.setAutoUpdateSourcesOnLaunch(false)

            assertEquals(false, preferences.autoUpdateSourcesOnLaunch.first())
        }

    @Test
    fun `turning it back on is remembered`() =
        runTest {
            preferences.setAutoUpdateSourcesOnLaunch(false)

            preferences.setAutoUpdateSourcesOnLaunch(true)

            assertEquals(true, preferences.autoUpdateSourcesOnLaunch.first())
        }

    @Test
    fun `observers see each change`() =
        runTest {
            preferences.autoUpdateSourcesOnLaunch.test {
                assertEquals(true, awaitItem())
                preferences.setAutoUpdateSourcesOnLaunch(false)
                assertEquals(false, awaitItem())
                preferences.setAutoUpdateSourcesOnLaunch(true)
                assertEquals(true, awaitItem())
            }
        }

    @Test
    fun `it is a separate setting from the last repository`() =
        runTest {
            preferences.setLastRepoUrl("https://example.com/repo")
            preferences.setAutoUpdateSourcesOnLaunch(false)

            assertEquals("https://example.com/repo", preferences.lastRepoUrl.first())
            assertEquals(false, preferences.autoUpdateSourcesOnLaunch.first())
        }

    @Test
    fun `setting the last repository leaves the flag alone`() =
        runTest {
            preferences.setAutoUpdateSourcesOnLaunch(false)

            preferences.setLastRepoUrl("https://example.com/repo")

            assertEquals(false, preferences.autoUpdateSourcesOnLaunch.first())
        }

    @Test
    fun `a preferences double that keeps nothing reports the flag on`() =
        runTest {
            val bare =
                object : AppPreferences {
                    override val lastRepoUrl = flowOf<String?>(null)

                    override suspend fun setLastRepoUrl(url: String) {}
                }

            bare.setAutoUpdateSourcesOnLaunch(false)

            assertEquals(true, bare.autoUpdateSourcesOnLaunch.first())
            assertNull(bare.lastRepoUrl.first())
        }
}
