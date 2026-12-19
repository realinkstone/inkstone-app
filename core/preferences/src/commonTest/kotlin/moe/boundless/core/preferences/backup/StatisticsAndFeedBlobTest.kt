package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.StatisticsPeriod
import moe.boundless.core.model.library.StatisticsSettings
import moe.boundless.core.model.library.UpdatesFeedSettings
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Statistics and Recent Updates stores under their Flutter names. */
class StatisticsAndFeedBlobTest {
    private val harness = BlobHarness()

    @Test
    fun `statistics round trip under the Flutter names`() =
        runTest {
            val file = parse("""{"collectEnabled":false,"period":"threeMonths","contentKind":"novels","showReadingTimeEstimate":false}""")

            harness.blob("statistics_preferences_store_v1").write(file)

            assertEquals(
                StatisticsSettings(false, StatisticsPeriod.ThreeMonths, LibraryContentType.Novels, false),
                harness.statistics.settings.first(),
            )
            assertEquals(file, harness.blob("statistics_preferences_store_v1").read())
        }

    @Test
    fun `statistics fall back on a wrong type or an unknown name`() =
        runTest {
            harness.blob("statistics_preferences_store_v1").write(
                parse("""{"collectEnabled":"yes","period":"fortnight","contentKind":7,"showReadingTimeEstimate":null}"""),
            )

            assertEquals(StatisticsSettings(), harness.statistics.settings.first())
        }

    @Test
    fun `the feed options round trip and an odd limit reads as the default`() =
        runTest {
            val blob = harness.blob("updates_feed_preferences_store_v1")

            blob.write(parse("""{"limit":500,"groupByDate":false}"""))
            assertEquals(UpdatesFeedSettings(500, false), harness.updatesFeed.settings.first())
            assertEquals(parse("""{"limit":500,"groupByDate":false}"""), blob.read())

            blob.write(parse("""{"limit":75,"groupByDate":true}"""))
            assertEquals(UpdatesFeedSettings(200, true), harness.updatesFeed.settings.first())
        }

    @Test
    fun `the clear time stays on this device and is never in the blob`() =
        runTest {
            harness.updatesFeed.clear(123L)

            assertEquals(123L, harness.updatesFeed.clearedAt.first())
            assertEquals(setOf("limit", "groupByDate"), harness.blob("updates_feed_preferences_store_v1").read()?.keys)
        }
}
