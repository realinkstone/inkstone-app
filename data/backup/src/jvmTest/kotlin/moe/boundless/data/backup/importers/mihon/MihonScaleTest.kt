package moe.boundless.data.backup.importers.mihon

import moe.boundless.data.backup.format.NodeGauge
import moe.boundless.data.backup.importers.proto.TestProtoWriter
import moe.boundless.data.testing.scaledBudget
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Backup 11: a Mihon backup of 3,000 titles and 240,000 chapters converts in 10 s on the JVM, one manga message at a time.
 * The file is made as it is read, so the test itself never holds it. Memory is judged by the gauge, which counts the manga
 * messages alive at once. It runs on the JVM, whose budget `scaledBudget` loosens on a busy machine.
 */
class MihonScaleTest {
    /** Manga first, then categories and sources, as Mihon writes them. */
    private class SyntheticBackup(
        private val titles: Int,
        private val chaptersPerTitle: Int,
    ) : Source {
        private var next = 0
        private var tailWritten = false
        private val pending = Buffer()

        override fun read(
            sink: Buffer,
            byteCount: Long,
        ): Long {
            if (pending.exhausted() && !produce()) return -1
            return pending.read(sink, minOf(byteCount, pending.size))
        }

        override fun timeout(): Timeout = Timeout.NONE

        override fun close() = Unit

        private fun produce(): Boolean {
            if (next < titles) {
                pending.write(TestProtoWriter().message(1, manga(next++)).build())
                return true
            }
            if (tailWritten) return false
            tailWritten = true
            val tail = TestProtoWriter()
            for (order in 0 until CATEGORIES) tail.message(2, categoryMessage("Shelf $order", order))
            for (source in 0 until SOURCES) tail.message(101, sourceMessage("Source $source", ASURA + source))
            for (i in 0 until PREFERENCES) tail.message(104, TestProtoWriter().string(1, "pref_$i"))
            pending.write(tail.build())
            return true
        }

        private fun manga(index: Int): TestProtoWriter {
            val chapters =
                (1..chaptersPerTitle).map {
                    chapterMessage("/series/$index/chapter/$it", name = "Chapter $it", read = it % READ_EVERY == 0, number = it.toFloat())
                }
            return mangaMessage(
                source = ASURA + index % SOURCES,
                url = "/series/$index",
                title = "Series number $index",
                cover = "https://cdn.example/covers/$index.webp",
                genres = listOf("Action", "Fantasy"),
                dateAdded = 1_700_000_000_000L + index,
                chapters = chapters,
                history =
                    listOf(
                        historyMessage("/series/$index/chapter/$READ_EVERY", 1_750_000_000_000L + index, 60_000),
                        historyMessage("/series/$index/chapter/${READ_EVERY * 2}", 1_750_000_100_000L + index, 30_000),
                    ),
                tracking = listOf(trackMessage(2, mediaId = 1_000L + index)),
                categories = listOf((index % CATEGORIES).toLong()),
            )
        }
    }

    @Test
    fun threeThousandTitlesAndTwoHundredFortyThousandChaptersConvertWithinTheBudgetOneMangaAtATime() {
        val gauge = NodeGauge()
        val started = TimeSource.Monotonic.markNow()
        convertingFrom({ SyntheticBackup(TITLES, CHAPTERS).buffer() }, gauge = gauge) { c ->
            val elapsed = started.elapsedNow()
            assertTrue(elapsed < scaledBudget(10.seconds), "converted in $elapsed")
            assertEquals(TITLES.toLong(), gauge.built)
            assertEquals(1L, gauge.peakLive)
            assertEquals(TITLES, c.library.size)
            assertEquals(CATEGORIES, c.categories.size)
            assertEquals(TITLES * 2, c.history.size)
            assertEquals(TITLES, c.links.size)
            assertEquals(TITLES, c.readMarks.size)
            assertEquals(TITLES * (CHAPTERS / READ_EVERY), c.readMarks.sumOf { it.chapterIds.size })
            assertEquals(TITLES * (CHAPTERS / READ_EVERY), c.readNumbers.sumOf { it.numberKeys.size })
            assertEquals(listOf("$PREFERENCES app preferences"), c.fileNotes)
            assertEquals(0, c.skippedWhileReading())
        }
    }

    private companion object {
        const val TITLES = 3_000
        const val CHAPTERS = 80
        const val CATEGORIES = 5
        const val SOURCES = 40
        const val PREFERENCES = 22
        const val READ_EVERY = 3
    }
}
