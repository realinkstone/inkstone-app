package moe.boundless.feature.sources.home

import moe.boundless.data.sources.install.LaunchReport
import moe.boundless.data.sources.install.WidenedHosts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SourcesHomeLaunchReportTest {
    @Test
    fun `no report means no card`() =
        runHomeTest {
            assertNull(state.launchReport)
        }

    @Test
    fun `the report maps the updated count`() =
        runHomeTest(report = LaunchReport(updated = 3, widenedHostsBySource = emptyMap())) {
            assertEquals(LaunchReportItem(updated = 3, widened = emptyList()), state.launchReport)
        }

    @Test
    fun `the report names the sources whose hosts widened with the hosts`() =
        runHomeTest(
            report =
                LaunchReport(
                    updated = 1,
                    widenedHostsBySource = mapOf("ext" to WidenedHosts("Some Source", listOf("cdn.example", "*.img.example"))),
                ),
        ) {
            assertEquals(
                listOf(WidenedHostsItem("ext", "Some Source", listOf("cdn.example", "*.img.example"))),
                state.launchReport?.widened,
            )
        }

    @Test
    fun `the report lists sources in name order and then id order`() =
        runHomeTest(
            report =
                LaunchReport(
                    updated = 3,
                    widenedHostsBySource =
                        mapOf(
                            "z" to WidenedHosts("Beta", listOf("b.example")),
                            "y" to WidenedHosts("alpha", listOf("a.example")),
                            "x" to WidenedHosts("Gamma", listOf("g.example")),
                        ),
                ),
        ) {
            assertEquals(listOf("y", "z", "x"), state.launchReport?.widened?.map { it.sourceId })
        }

    @Test
    fun `two sources that share a name are two lines of the report`() =
        runHomeTest(
            report =
                LaunchReport(
                    updated = 2,
                    widenedHostsBySource =
                        mapOf(
                            "id-2" to WidenedHosts("Same", listOf("two.example")),
                            "id-1" to WidenedHosts("Same", listOf("one.example")),
                        ),
                ),
        ) {
            val widened = state.launchReport?.widened.orEmpty()

            assertEquals(listOf("id-1", "id-2"), widened.map { it.sourceId })
            assertEquals(listOf("Same", "Same"), widened.map { it.sourceName })
            assertEquals(listOf(listOf("one.example"), listOf("two.example")), widened.map { it.hosts })
        }

    @Test
    fun `dismissing the report clears the card and tells the store`() =
        runHomeTest(report = LaunchReport(updated = 1, widenedHostsBySource = emptyMap())) {
            send(SourcesHomeEvent.DismissLaunchReport)

            assertNull(state.launchReport)
            assertEquals(1, reports.dismissals)
        }

    @Test
    fun `a report that arrives later shows live`() =
        runHomeTest {
            reports.current = LaunchReport(updated = 2, widenedHostsBySource = emptyMap())
            settle()

            assertEquals(2, state.launchReport?.updated)
        }
}
