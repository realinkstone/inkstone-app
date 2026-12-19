package moe.boundless.integration

import kotlinx.coroutines.flow.first
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.data.sources.install.LaunchReports
import moe.boundless.data.sources.install.LaunchUpdateSweep
import moe.boundless.data.sources.install.UpdateSweepResult
import moe.boundless.data.sources.install.WidenedHosts
import moe.boundless.feature.settings.SettingsEvent
import moe.boundless.feature.sources.home.LaunchReportItem
import moe.boundless.feature.sources.home.SourcesHomeEvent
import moe.boundless.feature.sources.home.WidenedHostsItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The silent update at launch over the real graph, as both app roots start it five seconds after launch: it updates a
 * published source, leaves a report of what changed, and the Sources screen shows that report until the reader dismisses it.
 */
class LaunchSweepFlowTest {
    private val widerHosts = listOf(FlowSource.HOST, "cdn.flow.example")
    private val widenedItem = WidenedHostsItem("flow", "Flow Source", listOf("cdn.flow.example"))

    private fun newVersion() = FlowSource.published.copy(version = "1.1.0", code = FlowSource.updatedCode, hosts = widerHosts)

    @Test
    fun `the sweep updates a source and the Sources screen shows what it changed until it is dismissed`() =
        flowTest { graph ->
            graph.install(FlowSource.published)
            val home = graph.sourcesHome()
            assertNull(home.await("the first load") { it.isLoaded && it.installed.isNotEmpty() }.launchReport)
            graph.publish(newVersion())

            val result = graph.koin.get<LaunchUpdateSweep>().runIfEnabled()

            assertEquals(
                UpdateSweepResult(
                    checked = 1,
                    updated = 1,
                    failed = 0,
                    widenedHostsBySource = mapOf("flow" to WidenedHosts("Flow Source", listOf("cdn.flow.example"))),
                ),
                result,
            )
            val shown = home.await("the report") { it.launchReport != null }
            assertEquals(LaunchReportItem(updated = 1, widened = listOf(widenedItem)), shown.launchReport)
            assertEquals(
                "1.1.0",
                home
                    .await("the new version") { it.installed.singleOrNull()?.version == "1.1.0" }
                    .installed
                    .single()
                    .version,
            )
            assertEquals(widerHosts, graph.installed.get("flow")?.hosts)

            home.send(SourcesHomeEvent.CheckForUpdate("flow"))
            val manual = home.await("the manual check") { it.message != null }
            assertEquals("Flow Source is already up to date.", manual.message?.text)
            assertEquals(shown.launchReport, manual.launchReport)

            home.send(SourcesHomeEvent.DismissLaunchReport)
            assertNull(home.await("the report to go") { it.launchReport == null }.launchReport)
            assertNull(
                graph.koin
                    .get<LaunchReports>()
                    .report
                    .first(),
            )
            assertNull(graph.appPreferences.pendingLaunchReport.first())
        }

    @Test
    fun `a report left by the sweep is still there when the Sources screen opens later`() =
        flowTest { graph ->
            graph.install(FlowSource.published)
            graph.publish(newVersion())

            graph.koin.get<LaunchUpdateSweep>().runIfEnabled()

            val home = graph.sourcesHome()
            val shown = home.await("the report") { it.launchReport != null }
            assertEquals(LaunchReportItem(updated = 1, widened = listOf(widenedItem)), shown.launchReport)
        }

    @Test
    fun `the check on the Sources screen reports the update and the hosts it widened`() =
        flowTest { graph ->
            graph.install(FlowSource.published)
            val home = graph.sourcesHome()
            home.await("the source") { it.installed.isNotEmpty() }
            graph.publish(newVersion())

            home.send(SourcesHomeEvent.CheckForUpdates)

            val done = home.await("the sweep message") { it.message != null }
            assertEquals("1 source updated. New host access granted: Flow Source (cdn.flow.example).", done.message?.text)
        }

    @Test
    fun `a sweep that finds everything current leaves no report`() =
        flowTest { graph ->
            graph.install(FlowSource.published)

            val result = graph.koin.get<LaunchUpdateSweep>().runIfEnabled()

            assertEquals(UpdateSweepResult(checked = 1, updated = 0, failed = 0, widenedHostsBySource = emptyMap()), result)
            assertNull(
                graph.koin
                    .get<LaunchReports>()
                    .report
                    .first(),
            )
        }

    @Test
    fun `a repository that cannot be reached counts as a failure and leaves no report`() =
        flowTest { graph ->
            graph.install(FlowSource.published)
            graph.network.route("$REPO_URL/versioning.json") { FakeHttpTransport.unreachable() }

            val result = graph.koin.get<LaunchUpdateSweep>().runIfEnabled()

            assertEquals(1, result?.failed)
            assertEquals(0, result?.updated)
            assertNull(
                graph.koin
                    .get<LaunchReports>()
                    .report
                    .first(),
            )
            assertEquals("1.0.0", graph.installed.get("flow")?.version)
        }

    @Test
    fun `the sweep does not run while Update sources on launch is off`() =
        flowTest { graph ->
            graph.install(FlowSource.published)
            val settings = graph.settingsScreen()
            settings.await("the settings") { it.isLoaded }
            settings.send(SettingsEvent.SetAutoUpdateOnLaunch(false))
            settings.await("the switch") { !it.sources.autoUpdateOnLaunch }
            graph.publish(newVersion())
            val downloads = graph.network.requestsTo("$REPO_URL/flow/index.js").size

            assertNull(graph.koin.get<LaunchUpdateSweep>().runIfEnabled())

            assertEquals("1.0.0", graph.installed.get("flow")?.version)
            assertEquals(downloads, graph.network.requestsTo("$REPO_URL/flow/index.js").size)
            assertNull(
                graph.koin
                    .get<LaunchReports>()
                    .report
                    .first(),
            )

            settings.send(SettingsEvent.SetAutoUpdateOnLaunch(true))
            settings.await("the switch") { it.sources.autoUpdateOnLaunch }
            val result = graph.koin.get<LaunchUpdateSweep>().runIfEnabled()
            assertTrue(result != null && result.updated == 1)
            assertEquals("1.1.0", graph.installed.get("flow")?.version)
        }
}
