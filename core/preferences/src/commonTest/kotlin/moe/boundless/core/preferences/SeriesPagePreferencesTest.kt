package moe.boundless.core.preferences

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.series.SeriesBannerLook
import moe.boundless.core.model.series.SeriesBannerRange
import moe.boundless.core.model.series.SeriesDefaultPane
import moe.boundless.core.model.series.SeriesPageSettings
import kotlin.test.Test
import kotlin.test.assertEquals

/** The stored series page settings over the real DataStore keys. */
class SeriesPagePreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: SeriesPagePreferences = DataStoreSeriesPagePreferences(store)

    @Test
    fun `a fresh install has the Flutter defaults`() =
        runTest {
            assertEquals(SeriesPageSettings(), preferences.current())
        }

    @Test
    fun `every choice is remembered`() =
        runTest {
            val chosen =
                SeriesPageSettings(
                    bannerEnabled = true,
                    bannerRange = SeriesBannerRange.Half,
                    bannerLook = SeriesBannerLook(blur = 12, transition = 50, topOpacity = 95),
                    bannerScrollLinked = false,
                    synopsisExpandedByDefault = false,
                    defaultPane = SeriesDefaultPane.Read,
                    lastPane = 1,
                    tapToExpandInfo = false,
                )

            preferences.update { chosen }

            assertEquals(chosen, preferences.settings.first())
        }

    @Test
    fun `a tap on an Info card opens it until the reader turns that off`() =
        runTest {
            assertEquals(true, preferences.current().tapToExpandInfo)

            preferences.update { it.copy(tapToExpandInfo = false) }
            assertEquals(false, preferences.current().tapToExpandInfo)

            preferences.update { it.copy(tapToExpandInfo = true) }
            assertEquals(true, preferences.current().tapToExpandInfo)
        }

    @Test
    fun `a synopsis choice can go back to the platform default`() =
        runTest {
            preferences.update { it.copy(synopsisExpandedByDefault = true) }
            preferences.update { it.copy(synopsisExpandedByDefault = null) }

            assertEquals(null, preferences.current().synopsisExpandedByDefault)
        }

    @Test
    fun `the numbers are held to 0 to 100`() =
        runTest {
            preferences.update { it.copy(bannerLook = SeriesBannerLook(blur = 400, transition = -2, topOpacity = 101)) }

            assertEquals(SeriesBannerLook(blur = 100, transition = 0, topOpacity = 100), preferences.current().bannerLook)
        }

    @Test
    fun `the last page is remembered for Info and Read only`() =
        runTest {
            preferences.setLastPane(1)
            assertEquals(1, preferences.current().lastPane)

            preferences.setLastPane(2)
            assertEquals(1, preferences.current().lastPane)

            preferences.setLastPane(0)
            assertEquals(0, preferences.current().lastPane)
        }

    @Test
    fun `remembering the last page keeps every other setting`() =
        runTest {
            preferences.update { it.copy(bannerEnabled = true, defaultPane = SeriesDefaultPane.Last) }

            preferences.setLastPane(1)

            assertEquals(
                SeriesPageSettings(bannerEnabled = true, defaultPane = SeriesDefaultPane.Last, lastPane = 1),
                preferences.current(),
            )
        }
}
