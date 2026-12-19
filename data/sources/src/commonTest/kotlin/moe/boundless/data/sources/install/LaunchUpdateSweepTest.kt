package moe.boundless.data.sources.install

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceListing
import moe.boundless.core.preferences.AppPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LaunchUpdateSweepTest {
    private class Preferences(
        enabled: Boolean,
    ) : AppPreferences {
        val flag = MutableStateFlow(enabled)
        override val lastRepoUrl: Flow<String?> = flowOf(null)
        override val autoUpdateSourcesOnLaunch: Flow<Boolean> = flag
        val pending = MutableStateFlow<String?>(null)
        override val pendingLaunchReport: Flow<String?> = pending

        override suspend fun setLastRepoUrl(url: String) = Unit

        override suspend fun setPendingLaunchReport(report: String?) {
            pending.value = report
        }
    }

    private class CountingInstaller(
        private val result: UpdateSweepResult,
    ) : SourceInstaller {
        var sweeps = 0
            private set

        override suspend fun checkForUpdates(): UpdateSweepResult {
            sweeps += 1
            return result
        }

        override suspend fun install(
            repoUrl: String,
            listing: SourceListing,
        ): Outcome<InstalledSource> = error("not used")

        override suspend fun remove(sourceId: String): Outcome<Unit> = error("not used")

        override suspend fun checkForUpdate(source: InstalledSource): Outcome<UpdateCheckOutcome> = error("not used")

        override suspend fun setSetting(
            sourceId: String,
            key: String,
            value: String,
        ): Outcome<Unit> = error("not used")
    }

    private val result = UpdateSweepResult(checked = 3, updated = 1, failed = 0, widenedHostsBySource = emptyMap())

    @Test
    fun `the sweep runs and hands back its result while the check is on`() =
        runTest {
            val installer = CountingInstaller(result)

            assertEquals(result, LaunchUpdateSweep(Preferences(enabled = true), installer).runIfEnabled())
            assertEquals(1, installer.sweeps)
        }

    @Test
    fun `nothing runs while the reader has the check off`() =
        runTest {
            val installer = CountingInstaller(result)

            assertNull(LaunchUpdateSweep(Preferences(enabled = false), installer).runIfEnabled())
            assertEquals(0, installer.sweeps)
        }

    @Test
    fun `turning the check back on is read at the next launch`() =
        runTest {
            val preferences = Preferences(enabled = false)
            val installer = CountingInstaller(result)
            val sweep = LaunchUpdateSweep(preferences, installer)
            sweep.runIfEnabled()

            preferences.flag.value = true
            sweep.runIfEnabled()

            assertEquals(1, installer.sweeps)
        }

    private fun swept(
        updated: Int = 0,
        failed: Int = 0,
        widened: Map<String, WidenedHosts> = emptyMap(),
    ) = UpdateSweepResult(checked = 3, updated = updated, failed = failed, widenedHostsBySource = widened)

    @Test
    fun `an update at launch is kept as a report`() =
        runTest {
            val sweep =
                LaunchUpdateSweep(
                    Preferences(enabled = true),
                    CountingInstaller(
                        swept(
                            updated = 2,
                            widened =
                                mapOf("ext" to WidenedHosts("Ext", listOf("cdn.example"))),
                        ),
                    ),
                )

            sweep.runIfEnabled()

            assertEquals(LaunchReport(2, mapOf("ext" to WidenedHosts("Ext", listOf("cdn.example")))), sweep.report.first())
        }

    @Test
    fun `a sweep that changed nothing keeps no report`() =
        runTest {
            val sweep = LaunchUpdateSweep(Preferences(enabled = true), CountingInstaller(swept()))

            sweep.runIfEnabled()

            assertNull(sweep.report.first())
        }

    @Test
    fun `a sweep that only failed keeps no report`() =
        runTest {
            val sweep = LaunchUpdateSweep(Preferences(enabled = true), CountingInstaller(swept(failed = 3)))

            sweep.runIfEnabled()

            assertNull(sweep.report.first())
        }

    @Test
    fun `reports of two launches add up and list each host once`() =
        runTest {
            val preferences = Preferences(enabled = true)
            LaunchUpdateSweep(
                preferences,
                CountingInstaller(swept(updated = 1, widened = mapOf("ext" to WidenedHosts("Ext", listOf("a.example"))))),
            ).runIfEnabled()
            val second =
                LaunchUpdateSweep(
                    preferences,
                    CountingInstaller(
                        swept(
                            updated = 2,
                            widened =
                                mapOf(
                                    "ext" to WidenedHosts("Ext", listOf("a.example", "b.example")),
                                    "other" to WidenedHosts("Other", listOf("c.example")),
                                ),
                        ),
                    ),
                )

            second.runIfEnabled()

            assertEquals(
                LaunchReport(
                    3,
                    mapOf(
                        "ext" to WidenedHosts("Ext", listOf("a.example", "b.example")),
                        "other" to WidenedHosts("Other", listOf("c.example")),
                    ),
                ),
                second.report.first(),
            )
        }

    @Test
    fun `two sources with one name stay two entries across launches`() =
        runTest {
            val preferences = Preferences(enabled = true)
            LaunchUpdateSweep(
                preferences,
                CountingInstaller(swept(updated = 1, widened = mapOf("a" to WidenedHosts("Same", listOf("one.example"))))),
            ).runIfEnabled()
            val second =
                LaunchUpdateSweep(
                    preferences,
                    CountingInstaller(swept(updated = 1, widened = mapOf("b" to WidenedHosts("Same", listOf("two.example"))))),
                )

            second.runIfEnabled()

            assertEquals(
                mapOf("a" to WidenedHosts("Same", listOf("one.example")), "b" to WidenedHosts("Same", listOf("two.example"))),
                second.report.first()?.widenedHostsBySource,
            )
        }

    @Test
    fun `a later sweep that changed nothing leaves the report alone`() =
        runTest {
            val preferences = Preferences(enabled = true)
            LaunchUpdateSweep(preferences, CountingInstaller(swept(updated = 1))).runIfEnabled()
            val quiet = LaunchUpdateSweep(preferences, CountingInstaller(swept()))

            quiet.runIfEnabled()

            assertEquals(LaunchReport(1, emptyMap()), quiet.report.first())
        }

    @Test
    fun `dismissing forgets the report`() =
        runTest {
            val sweep = LaunchUpdateSweep(Preferences(enabled = true), CountingInstaller(swept(updated = 1)))
            sweep.runIfEnabled()

            sweep.dismiss()

            assertNull(sweep.report.first())
        }

    @Test
    fun `a report waits while the check is off`() =
        runTest {
            val preferences = Preferences(enabled = true)
            LaunchUpdateSweep(preferences, CountingInstaller(swept(updated = 1))).runIfEnabled()
            preferences.flag.value = false
            val off = LaunchUpdateSweep(preferences, CountingInstaller(swept(updated = 5)))

            off.runIfEnabled()

            assertEquals(LaunchReport(1, emptyMap()), off.report.first())
        }

    @Test
    fun `damaged report text reads as none and the next update replaces it`() =
        runTest {
            val preferences = Preferences(enabled = true)
            preferences.pending.value = "not a report"
            val sweep = LaunchUpdateSweep(preferences, CountingInstaller(swept(updated = 1)))
            assertNull(sweep.report.first())

            sweep.runIfEnabled()

            assertEquals(LaunchReport(1, emptyMap()), sweep.report.first())
        }
}
