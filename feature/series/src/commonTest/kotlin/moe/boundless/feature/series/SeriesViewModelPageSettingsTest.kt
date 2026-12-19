package moe.boundless.feature.series

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.series.SeriesBannerLook
import moe.boundless.core.model.series.SeriesBannerRange
import moe.boundless.core.model.series.SeriesDefaultPane
import moe.boundless.core.model.series.SeriesPageSettings
import moe.boundless.data.testing.FakeSeriesPagePreferences
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the Series Page settings do to a title's page: the banner, the synopsis and the page it opens on. */
class SeriesViewModelPageSettingsTest {
    private val covered = testManga(mangaId = MANGA_ID, title = "A Series", image = "https://cdn.example.com/cover.jpg")
    private val banner =
        SeriesPageSettings(
            bannerEnabled = true,
            bannerRange = SeriesBannerRange.Half,
            bannerLook = SeriesBannerLook(12, 50, 95),
            bannerScrollLinked = false,
        )

    @Test
    fun `no banner while the setting is off`() =
        runSeriesTest(details = covered, seriesPage = FakeSeriesPagePreferences()) {
            assertNull(state.banner)
        }

    @Test
    fun `the banner carries the cover and the reader's numbers`() =
        runSeriesTest(details = covered, seriesPage = FakeSeriesPagePreferences(banner)) {
            val shown = checkNotNull(state.banner)

            assertEquals("https://cdn.example.com/cover.jpg", shown.cover.url)
            assertEquals(SeriesBannerLook(12, 50, 95), shown.look)
            assertEquals(SeriesBannerRange.Half, shown.range)
            assertFalse(shown.scrollsWithContent)
        }

    @Test
    fun `a title without a cover has no banner`() =
        runSeriesTest(
            details = testManga(mangaId = MANGA_ID, title = "No Cover", image = null),
            seriesPage = FakeSeriesPagePreferences(banner),
        ) {
            assertNull(state.banner)
        }

    @Test
    fun `a cover the content rules blur is never drawn as a banner even once revealed`() =
        runSeriesTest(
            details =
                testManga(
                    mangaId = MANGA_ID,
                    title = "Mature",
                    image = "https://cdn.example.com/c.jpg",
                    contentRating = ContentRating.Mature,
                ),
            rules = ContentRules(signedIn = true),
            seriesPage = FakeSeriesPagePreferences(banner),
        ) {
            assertNull(state.banner)

            send(SeriesEvent.RevealCover)

            assertEquals(false, state.header?.coverBlurred)
            assertNull(state.banner)
        }

    @Test
    fun `turning the banner on while the page is open shows it`() =
        runSeriesTest(details = covered, seriesPage = FakeSeriesPagePreferences()) {
            seriesPage?.update { banner }
            settle()

            assertEquals(SeriesBannerRange.Half, state.banner?.range)
        }

    @Test
    fun `the synopsis starts collapsed unless the platform or the reader opens it`() {
        runSeriesTest(details = covered, seriesPage = FakeSeriesPagePreferences()) { assertFalse(state.synopsisExpanded) }
        runSeriesTest(details = covered, seriesPage = FakeSeriesPagePreferences(expandsSynopsisByDefault = true)) {
            assertTrue(state.synopsisExpanded)
        }
        runSeriesTest(details = covered, seriesPage = FakeSeriesPagePreferences(SeriesPageSettings(synopsisExpandedByDefault = true))) {
            assertTrue(state.synopsisExpanded)
        }
        runSeriesTest(
            details = covered,
            seriesPage = FakeSeriesPagePreferences(SeriesPageSettings(synopsisExpandedByDefault = false), expandsSynopsisByDefault = true),
        ) { assertFalse(state.synopsisExpanded) }
    }

    @Test
    fun `a tap on the synopsis still toggles it from the default`() =
        runSeriesTest(details = covered, seriesPage = FakeSeriesPagePreferences(SeriesPageSettings(synopsisExpandedByDefault = true))) {
            send(SeriesEvent.ToggleSynopsis)

            assertFalse(state.synopsisExpanded)
        }

    @Test
    fun `the page it opens on follows the setting`() {
        runSeriesTest(details = covered, seriesPage = FakeSeriesPagePreferences()) { assertEquals(0, state.openPane) }
        runSeriesTest(details = covered, seriesPage = FakeSeriesPagePreferences(SeriesPageSettings(defaultPane = SeriesDefaultPane.Read))) {
            assertEquals(1, state.openPane)
        }
        runSeriesTest(
            details = covered,
            seriesPage = FakeSeriesPagePreferences(SeriesPageSettings(defaultPane = SeriesDefaultPane.Last, lastPane = 1)),
        ) { assertEquals(1, state.openPane) }
    }

    @Test
    fun `no settings store means no banner a collapsed synopsis and no page chosen`() =
        runSeriesTest(details = covered) {
            assertNull(state.banner)
            assertFalse(state.synopsisExpanded)
            assertNull(state.openPane)
        }

    @Test
    fun `a tap on an Info card opens it unless the setting says no`() {
        runSeriesTest(details = covered) { assertTrue(state.tapToExpandInfo) }
        runSeriesTest(details = covered, seriesPage = FakeSeriesPagePreferences(SeriesPageSettings(tapToExpandInfo = false))) {
            assertFalse(state.tapToExpandInfo)
        }
    }

    @Test
    fun `the page the reader moves to is remembered for Last used`() =
        runSeriesTest(details = covered, seriesPage = FakeSeriesPagePreferences(SeriesPageSettings(defaultPane = SeriesDefaultPane.Last))) {
            send(SeriesEvent.PaneShown(1))
            assertEquals(1, seriesPage?.current()?.lastPane)
            assertEquals(1, state.openPane)

            send(SeriesEvent.PaneShown(2))
            assertEquals(1, seriesPage?.current()?.lastPane)

            send(SeriesEvent.PaneShown(0))
            assertEquals(0, seriesPage?.current()?.lastPane)
        }
}
