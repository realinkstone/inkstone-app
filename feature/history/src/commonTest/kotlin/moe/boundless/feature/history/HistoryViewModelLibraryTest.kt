package moe.boundless.feature.history

import moe.boundless.core.model.library.HistoryLibraryScope
import moe.boundless.feature.history.grouping.HistoryFixture
import moe.boundless.feature.history.grouping.hoursAgo
import moe.boundless.feature.history.grouping.rec
import moe.boundless.feature.history.grouping.runHistoryTest
import moe.boundless.feature.history.grouping.seriesOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HistoryViewModelLibraryTest {
    private fun HistoryFixture.fill() {
        read(rec("Saved", hoursAgo(1)), rec("Loose", hoursAgo(2)), rec("Book", hoursAgo(3), source = "gutenberg", novel = true))
        save(seriesOf("Saved"))
        save(seriesOf("Book", "gutenberg"))
        settle()
    }

    @Test
    fun `a row says whether its title is saved`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.fill()

            assertEquals(mapOf("Saved" to true, "Loose" to false, "Book" to true), f.rows.associate { it.title to it.inLibrary })
        }

    @Test
    fun `a title saved after the list loaded updates its row and the counts`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.fill()
            assertFalse(f.rows.first { it.title == "Loose" }.inLibrary)
            assertEquals(2, f.state.facetCounts.inLibrary)
            assertEquals(1, f.state.facetCounts.notInLibrary)

            f.save(seriesOf("Loose"))
            f.settle()

            assertTrue(f.rows.first { it.title == "Loose" }.inLibrary)
            assertEquals(3, f.state.facetCounts.inLibrary)
            assertEquals(0, f.state.facetCounts.notInLibrary)
        }

    @Test
    fun `a title removed from the library updates its row`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.fill()

            f.unsave(seriesOf("Saved"))
            f.settle()

            assertFalse(f.rows.first { it.title == "Saved" }.inLibrary)
            assertEquals(1, f.state.facetCounts.inLibrary)
        }

    @Test
    fun `the library facet narrows to saved titles or the others and the list follows a later save`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.fill()

            f.send(HistoryEvent.SetLibraryScope(HistoryLibraryScope.InLibrary))
            assertEquals(listOf("Saved", "Book"), f.titles)

            f.send(HistoryEvent.SetLibraryScope(HistoryLibraryScope.NotInLibrary))
            assertEquals(listOf("Loose"), f.titles)

            f.save(seriesOf("Loose"))
            f.settle()
            assertEquals(HistoryEmptyReason.NoMatches, f.state.emptyReason)

            f.send(HistoryEvent.SetLibraryScope(HistoryLibraryScope.InLibrary))
            assertEquals(listOf("Saved", "Loose", "Book"), f.titles)
        }

    @Test
    fun `the counts of the library pills count a title once`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(
                rec("Saved", hoursAgo(1), chapter = "c1"),
                rec("Saved", hoursAgo(2), chapter = "c2"),
                rec("Saved", hoursAgo(3), chapter = "c3"),
                rec("Loose", hoursAgo(4)),
            )
            f.save(seriesOf("Saved"))
            f.settle()

            assertEquals(1, f.state.facetCounts.inLibrary)
            assertEquals(1, f.state.facetCounts.notInLibrary)
        }

    @Test
    fun `the saved titles are one read and never a question per title`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.fill()
            f.save(seriesOf("Loose"))
            f.settle()

            assertEquals(1, f.library.keyCollectors)
            assertEquals(0, f.library.perTitleQuestions)
        }

    @Test
    fun `two titles of one name from two sources are saved apart`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Solo", hoursAgo(1), source = "toonily"), rec("Solo", hoursAgo(2), source = "asura"))
            f.save(seriesOf("Solo", "asura"))
            f.settle()

            assertEquals(mapOf("toonily" to false, "asura" to true), f.rows.associate { it.series.sourceId to it.inLibrary })
        }

    @Test
    fun `the downloaded facet reads the title marks`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.fill()
            f.downloads.download(seriesOf("Loose"))

            f.send(HistoryEvent.SetDownloadedOnly(true))

            assertEquals(listOf("Loose"), f.titles)
            assertEquals(1, f.state.facetCounts.downloaded)
        }
}
