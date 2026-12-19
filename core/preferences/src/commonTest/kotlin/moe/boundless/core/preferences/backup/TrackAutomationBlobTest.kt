package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.tracking.TrackAutomationSettings
import moe.boundless.core.model.tracking.TrackerId
import kotlin.test.Test
import kotlin.test.assertEquals

/** The tracker automation store. */
class TrackAutomationBlobTest {
    private val harness = BlobHarness()

    @Test
    fun `the automation settings round trip`() =
        runTest {
            val file = parse("""{"autoLink":["anilist","kitsu"],"autoStatus":["mal"],"dropAfterDays":60}""")

            harness.blob("tracking_automation_store_v1").write(file)

            assertEquals(
                TrackAutomationSettings(setOf(TrackerId.AniList, TrackerId.Kitsu), setOf(TrackerId.MyAnimeList), 60),
                harness.trackAutomation.settings.first(),
            )
            val read = checkNotNull(harness.blob("tracking_automation_store_v1").read())
            assertEquals(60, read["dropAfterDays"]?.toString()?.toInt())
        }

    @Test
    fun `the time each status switch went on travels and a backup without it starts the days over`() =
        runTest {
            harness
                .blob("tracking_automation_store_v1")
                .write(parse("""{"autoStatus":["mal","anilist"],"autoStatusSince":{"mal":1730000000000,"nope":5,"anilist":"x"}}"""))

            val settings = harness.trackAutomation.settings.first()
            assertEquals(mapOf(TrackerId.MyAnimeList to 1_730_000_000_000L), settings.autoStatusSince)
            val read = checkNotNull(harness.blob("tracking_automation_store_v1").read())
            assertEquals("1730000000000", read["autoStatusSince"]?.let { (it as kotlinx.serialization.json.JsonObject)["mal"].toString() })

            harness.blob("tracking_automation_store_v1").write(parse("""{"autoStatus":["mal"]}"""))
            assertEquals(
                emptyMap(),
                harness.trackAutomation.settings
                    .first()
                    .autoStatusSince,
            )
        }

    @Test
    fun `an unknown tracker or a odd number of days falls back`() =
        runTest {
            harness.blob("tracking_automation_store_v1").write(parse("""{"autoLink":["nope","kitsu"],"dropAfterDays":25}"""))

            val settings = harness.trackAutomation.settings.first()
            assertEquals(setOf(TrackerId.Kitsu), settings.autoLink)
            assertEquals(30, settings.dropAfterDays)
        }

    @Test
    fun `a fresh store has everything off`() =
        runTest {
            assertEquals(TrackAutomationSettings(), harness.trackAutomation.settings.first())
        }
}
