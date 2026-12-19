package moe.boundless.feature.library.screen

import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Library starts on its Downloaded chip once per launch when there is no connection and something is downloaded. */
class LibraryOfflineTest {
    private fun LibraryFixture.ids(): List<String> = state.cards.map { it.series.mangaId }

    private fun LibraryFixture.threeOneDownloaded() {
        library.seed(entry("1", title = "Alpha"))
        library.seed(entry("2", title = "Bravo"))
        library.seed(entry("3", title = "Charlie"))
        marks.download(seriesOf("2"))
    }

    @Test
    fun `offline with a downloaded title the Library starts on Downloaded`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.network.current = NetworkClass.None
            f.threeOneDownloaded()

            f.settle()

            assertEquals(LibraryProgressFilter.Downloaded, f.state.narrowing.progress)
            assertEquals(listOf("2"), f.ids())
        }

    @Test
    fun `online the Library starts on everything`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.threeOneDownloaded()

            f.settle()

            assertEquals(LibraryProgressFilter.All, f.state.narrowing.progress)
            assertEquals(listOf("1", "2", "3"), f.ids())
        }

    @Test
    fun `with the switch off or the chips hidden or nothing downloaded the Library stays as it is`() {
        for (settings in listOf(LibrarySettings(openDownloadedWhenOffline = false), LibrarySettings(showFilterChips = false))) {
            runScreenTest { dispatcher ->
                val f = LibraryFixture(dispatcher, settings = settings)
                f.network.current = NetworkClass.None
                f.threeOneDownloaded()
                f.settle()
                assertEquals(LibraryProgressFilter.All, f.state.narrowing.progress)
            }
        }
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.network.current = NetworkClass.None
            f.library.seed(entry("1", title = "Alpha"))
            f.settle()
            assertEquals(LibraryProgressFilter.All, f.state.narrowing.progress)
        }
    }

    @Test
    fun `a chip the reader picks is not taken back`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.network.current = NetworkClass.None
            f.threeOneDownloaded()
            f.settle()
            assertTrue(f.state.narrowing.progress == LibraryProgressFilter.Downloaded)

            f.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.All))

            assertEquals(LibraryProgressFilter.All, f.state.narrowing.progress)
            assertEquals(listOf("1", "2", "3"), f.ids())
        }
}
