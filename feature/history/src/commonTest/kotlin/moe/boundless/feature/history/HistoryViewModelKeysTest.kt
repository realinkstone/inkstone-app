package moe.boundless.feature.history

import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.feature.history.grouping.HistoryFixture
import moe.boundless.feature.history.grouping.SRC
import moe.boundless.feature.history.grouping.daysAgo
import moe.boundless.feature.history.grouping.hoursAgo
import moe.boundless.feature.history.grouping.rec
import moe.boundless.feature.history.grouping.runHistoryTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class HistoryViewModelKeysTest {
    @Test
    fun `two rows of one title are one entry`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Solo", hoursAgo(1), chapter = "a"), rec("Solo", hoursAgo(2), chapter = "b"))
            f.settle()

            assertEquals(1, f.rows.size)
            assertEquals(1, f.state.titleCount)
            assertEquals(1, f.rows.single().otherChapterCount)
        }

    @Test
    fun `two titles of the same name from two sources are two entries`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Solo", hoursAgo(1), source = "toonily"), rec("Solo", hoursAgo(2), source = "asura"))
            f.settle()

            assertEquals(listOf("toonily:Solo", "asura:Solo"), f.rows.map { it.key })
            assertEquals(2, f.state.titleCount)
        }

    @Test
    fun `a fixture that repeats titles and moments keeps every key unique`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            val sameMoment = hoursAgo(3)
            f.read(
                rec("Solo", sameMoment, chapter = "a"),
                rec("Solo", sameMoment, chapter = "b"),
                rec("Solo", sameMoment, source = "asura", chapter = "a"),
                rec("Other", sameMoment, chapter = "a"),
                rec("Other", daysAgo(20), chapter = "b"),
            )
            f.settle()

            for (order in HistorySortOrder.entries) {
                f.send(HistoryEvent.SetSortOrder(order))
                val keys = f.rows.map { it.key }
                assertEquals(keys.distinct(), keys, order.name)
                assertEquals(3, keys.size, order.name)
            }
        }

    @Test
    fun `the same moment keeps one order across runs`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            val sameMoment = hoursAgo(3)
            f.read(rec("B", sameMoment), rec("A", sameMoment), rec("C", sameMoment))
            f.settle()
            val first = f.titles

            f.send(HistoryEvent.Search(""))

            assertEquals(first, f.titles)
            assertEquals(first.sorted(), first)
        }

    // The port of the long list test: a headerless order is one section of every title.

    private fun HistoryFixture.longHistory(count: Int = 584) {
        for (i in 0 until count) {
            read(
                rec(
                    title = "Title ${i.toString().padStart(3, '0')}",
                    read = hoursAgo(0) - (i + 1).minutes,
                    number = (i + 1).toDouble(),
                    manga = "m$i",
                    chapter = "c$i",
                    progress = (i % 10) / 10.0,
                ),
            )
        }
        settle()
    }

    @Test
    fun `five hundred and eighty four titles are one headerless section for each of the three orders`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.longHistory()
            f.send(HistoryEvent.SetGroupByDate(false))
            assertEquals(1, f.state.sections.size)
            assertNull(
                f.state.sections
                    .single()
                    .bucket,
            )
            assertEquals(584, f.rows.size)

            f.send(HistoryEvent.SetGroupByDate(true))
            f.send(HistoryEvent.SetSortOrder(HistorySortOrder.TitleAscending))
            assertEquals(1, f.state.sections.size)
            assertEquals("Title 000", f.rows.first().title)
            assertEquals("Title 583", f.rows.last().title)

            f.send(HistoryEvent.SetSortOrder(HistorySortOrder.Progress))
            assertEquals(1, f.state.sections.size)
            assertEquals(
                584,
                f.rows
                    .map { it.key }
                    .distinct()
                    .size,
            )
            assertTrue(f.rows.first().progressPermille >= f.rows.last().progressPermille)
        }

    @Test
    fun `the grouped long list keeps its date headers`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.longHistory()

            assertEquals(
                RecencyBucket.Today,
                f.state.sections
                    .first()
                    .bucket,
            )
            assertEquals(584, f.state.sections.sumOf { it.rows.size })
        }

    @Test
    fun `the section headers are distinct`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("a", hoursAgo(1)), rec("b", daysAgo(1)), rec("c", daysAgo(9)), rec("d", daysAgo(10)), rec("e", daysAgo(40)))
            f.settle()

            val buckets = f.state.sections.map { it.bucket }
            assertEquals(buckets.distinct(), buckets)
            assertEquals(
                SRC,
                f.rows
                    .first()
                    .series.sourceId,
            )
        }
}
