package moe.boundless.feature.series

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.panorama.CoverPanorama
import moe.boundless.core.model.panorama.CoverPanoramaSettings
import moe.boundless.core.model.panorama.PanoramaLook
import moe.boundless.core.model.panorama.PanoramaSpeed
import moe.boundless.core.model.series.SeriesPageSettings
import moe.boundless.data.testing.FakeCoverPanoramaPreferences
import moe.boundless.data.testing.FakeSeriesPagePreferences
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What Cover Panorama does to a title's page. */
class SeriesViewModelPanoramaTest {
    private val covered = testManga(mangaId = MANGA_ID, title = "A Series", image = "https://cdn.example.com/cover.jpg")
    private val on = CoverPanoramaSettings(enabled = true, look = PanoramaLook.Hazy, motion = false, speed = PanoramaSpeed.Fast)

    @Test
    fun `no panorama while it is off`() =
        runSeriesTest(details = covered, panorama = FakeCoverPanoramaPreferences()) {
            assertNull(state.panorama)
        }

    @Test
    fun `the panorama carries the cover the choices and the seed of the title`() =
        runSeriesTest(details = covered, panorama = FakeCoverPanoramaPreferences(on)) {
            val shown = checkNotNull(state.panorama)

            assertEquals("https://cdn.example.com/cover.jpg", shown.cover.url)
            assertEquals(PanoramaLook.Hazy, shown.look)
            assertEquals(PanoramaSpeed.Fast, shown.speed)
            assertEquals(false, shown.motion)
            assertEquals(CoverPanorama.seedHash("$SOURCE_ID:$MANGA_ID"), shown.seed)
        }

    @Test
    fun `a title without a cover has no panorama`() =
        runSeriesTest(
            details = testManga(mangaId = MANGA_ID, title = "No Cover", image = null),
            panorama = FakeCoverPanoramaPreferences(on),
        ) {
            assertNull(state.panorama)
        }

    @Test
    fun `a cover the content rules blur is never a panorama even once revealed`() =
        runSeriesTest(
            details =
                testManga(
                    mangaId = MANGA_ID,
                    title = "Mature",
                    image = "https://cdn.example.com/c.jpg",
                    contentRating = ContentRating.Mature,
                ),
            rules = ContentRules(signedIn = true),
            panorama = FakeCoverPanoramaPreferences(on),
        ) {
            assertNull(state.panorama)

            send(SeriesEvent.RevealCover)

            assertNull(state.panorama)
        }

    @Test
    fun `the panorama stands in for the banner while it is drawn`() =
        runSeriesTest(
            details = covered,
            seriesPage = FakeSeriesPagePreferences(SeriesPageSettings(bannerEnabled = true)),
            panorama = FakeCoverPanoramaPreferences(on),
        ) {
            assertNull(state.banner)
            assertEquals(PanoramaLook.Hazy, state.panorama?.look)
        }

    @Test
    fun `turning it off brings the banner back`() =
        runSeriesTest(
            details = covered,
            seriesPage = FakeSeriesPagePreferences(SeriesPageSettings(bannerEnabled = true)),
            panorama = FakeCoverPanoramaPreferences(on),
        ) {
            panorama?.update { it.copy(enabled = false) }
            settle()

            assertNull(state.panorama)
            assertEquals(true, state.banner != null)
        }
}
