package moe.boundless.core.preferences

import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The text the launch update leaves for the Sources screen, kept until the reader dismisses it. */
class PendingLaunchReportTest {
    private val preferences: AppPreferences = DataStoreAppPreferences(MemoryPreferencesStore())

    @Test
    fun `a fresh install has no report`() =
        runTest {
            assertNull(preferences.pendingLaunchReport.first())
        }

    @Test
    fun `a report is kept as written`() =
        runTest {
            preferences.setPendingLaunchReport("{\"updated\":2}")

            assertEquals("{\"updated\":2}", preferences.pendingLaunchReport.first())
        }

    @Test
    fun `a newer report replaces the older one`() =
        runTest {
            preferences.setPendingLaunchReport("first")

            preferences.setPendingLaunchReport("second")

            assertEquals("second", preferences.pendingLaunchReport.first())
        }

    @Test
    fun `null clears the report`() =
        runTest {
            preferences.setPendingLaunchReport("first")

            preferences.setPendingLaunchReport(null)

            assertNull(preferences.pendingLaunchReport.first())
        }

    @Test
    fun `observers see the report arrive and go`() =
        runTest {
            preferences.pendingLaunchReport.test {
                assertNull(awaitItem())
                preferences.setPendingLaunchReport("first")
                assertEquals("first", awaitItem())
                preferences.setPendingLaunchReport(null)
                assertNull(awaitItem())
            }
        }

    @Test
    fun `the report is separate from the other settings`() =
        runTest {
            preferences.setLastRepoUrl("https://example.com/repo")
            preferences.setAutoUpdateSourcesOnLaunch(false)

            preferences.setPendingLaunchReport("first")

            assertEquals("https://example.com/repo", preferences.lastRepoUrl.first())
            assertEquals(false, preferences.autoUpdateSourcesOnLaunch.first())
        }

    @Test
    fun `a preferences double that keeps nothing reports none`() =
        runTest {
            val bare =
                object : AppPreferences {
                    override val lastRepoUrl = flowOf<String?>(null)

                    override suspend fun setLastRepoUrl(url: String) {}
                }

            bare.setPendingLaunchReport("first")

            assertNull(bare.pendingLaunchReport.first())
        }
}
