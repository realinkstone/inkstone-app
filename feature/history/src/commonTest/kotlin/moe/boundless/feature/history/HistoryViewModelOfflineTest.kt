package moe.boundless.feature.history

import moe.boundless.core.model.library.HistorySettings
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.feature.history.grouping.HistoryFixture
import moe.boundless.feature.history.grouping.hoursAgo
import moe.boundless.feature.history.grouping.rec
import moe.boundless.feature.history.grouping.runHistoryTest
import moe.boundless.feature.history.grouping.seriesOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** History starts on Downloaded once per launch when there is no connection and something is downloaded (Open Downloaded History When Offline). */
class HistoryViewModelOfflineTest {
    private fun HistoryFixture.twoTitlesOneDownloaded() {
        read(rec("Alpha", hoursAgo(1)), rec("Bravo", hoursAgo(2)))
        downloads.download(seriesOf("Alpha"))
    }

    @Test
    fun `offline with a downloaded title History starts on Downloaded`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.network.current = NetworkClass.None
            f.twoTitlesOneDownloaded()

            f.settle()

            assertTrue(f.state.filters.downloadedOnly)
            assertEquals(listOf("Alpha"), f.titles)
        }

    @Test
    fun `online History starts on everything`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.twoTitlesOneDownloaded()

            f.settle()

            assertFalse(f.state.filters.downloadedOnly)
            assertEquals(listOf("Alpha", "Bravo"), f.titles)
        }

    @Test
    fun `with the switch off or nothing downloaded History stays as it is`() {
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher, settings = HistorySettings(openDownloadedWhenOffline = false))
            f.network.current = NetworkClass.None
            f.twoTitlesOneDownloaded()
            f.settle()
            assertFalse(f.state.filters.downloadedOnly)
        }
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.network.current = NetworkClass.None
            f.read(rec("Alpha", hoursAgo(1)))
            f.settle()
            assertFalse(f.state.filters.downloadedOnly)
        }
    }

    @Test
    fun `it happens once and clearing the filters is not undone`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.network.current = NetworkClass.None
            f.twoTitlesOneDownloaded()
            f.settle()
            assertTrue(f.state.filters.downloadedOnly)

            f.send(HistoryEvent.ClearFilters)

            assertFalse(f.state.filters.downloadedOnly)
            assertEquals(listOf("Alpha", "Bravo"), f.titles)
        }

    @Test
    fun `the switch is part of the state and is saved`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.twoTitlesOneDownloaded()
            f.settle()
            assertTrue(f.state.openDownloadedWhenOffline)

            f.send(HistoryEvent.SetOpenDownloadedWhenOffline(false))

            assertFalse(f.state.openDownloadedWhenOffline)
        }
}
