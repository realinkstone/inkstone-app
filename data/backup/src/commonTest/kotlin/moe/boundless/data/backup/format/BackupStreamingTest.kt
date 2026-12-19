package moe.boundless.data.backup.format

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.data.backup.container.PlainContainer
import moe.boundless.data.backup.container.TempFiles
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.IOException
import okio.Path
import okio.Source
import okio.blackholeSink
import okio.buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** A pass costs the size of one record: an 8 MB file read in a loop keeps the nodes alive at one record's worth. */
class BackupStreamingTest {
    private fun record(index: Int): BackupLibraryRecord =
        BackupLibraryRecord(
            entry =
                LibraryEntry(
                    series = SeriesRef("source-${index % 7}", "series/$index/with/a/longer/path"),
                    sourceLabel = "A source label",
                    title = "Title number $index " + "word ".repeat(20),
                    subtitle = "Ongoing, volume ${index % 30}",
                    coverUrl = "https://cdn.example.org/covers/$index/large.jpg?width=600&quality=80",
                    imageHeaders = mapOf("Referer" to "https://example.org/", "User-Agent" to "Mozilla/5.0 (compatible)"),
                    genres = listOf("Action", "Adventure", "Comedy", "Drama", "Fantasy", "Romance", "Slice of Life", "Supernatural"),
                    contentRating = null,
                    status = "ongoing",
                    medium = null,
                    knownChapterCount = index % 400,
                    newChapterCount = index % 5,
                    pinned = index % 11 == 0,
                    trackerScore = (index % 100) / 10.0,
                    latestChapterAtEpochMillis = 1_800_000_000_000L + index,
                    addedAtEpochMillis = 1_700_000_000_000L + index,
                    updatedAtEpochMillis = 1_750_000_000_000L + index,
                    categoryIds = linkedSetOf("11111111-1111-4111-8111-111111111111", "22222222-2222-4222-8222-222222222222"),
                    lastCheckedAtEpochMillis = null,
                ),
            linkedSourcesJson = """[{"extensionId":"other","mangaId":"x$index","sourceLabel":"Other"}]""",
        )

    private fun history(index: Int): HistoryRecord =
        HistoryRecord(
            series = SeriesRef("source-${index % 7}", "series/$index"),
            chapterId = "chapter-$index",
            sourceLabel = "A source label",
            title = "Title number $index",
            chapterLabel = "Chapter $index",
            chapterIndex = index,
            chapterNumber = index.toDouble(),
            progressFraction = 0.5,
            timeReadMs = 60_000L,
            isNovel = false,
            timestampEpochMillis = 1_800_000_000_000L + index,
            updatedAtEpochMillis = 1_800_000_000_000L + index,
            coverUrl = null,
        )

    private fun writeFile(
        target: Path,
        titles: Int,
        rows: Int,
    ) {
        val writer = BackupWriter.create(target, null, null).value()
        writer.header(1_800_000_000_000L).value()
        writer.library((0 until titles).asSequence().map(::record)).value()
        writer.history((0 until rows).asSequence().map(::history)).value()
        writer.finish().value()
    }

    private fun inflatedSize(file: Path): Long = PlainContainer().open(file).value().use { it.readAll(blackholeSink()) }

    private fun readerOver(
        file: Path,
        gauge: NodeGauge,
    ): BackupReader = BackupReader({ PlainContainer().open(file).value() }, TEST_ZONE, clockAt(TEST_NOW), gauge)

    @Test
    fun anEightMegabyteFileReadInALoopKeepsOneRecordAlive() {
        TempFiles.use { files ->
            val oneRecord =
                Buffer()
                    .also {
                        RecordWriters.library(
                            moe.boundless.data.backup.json
                                .JsonWriter(it),
                            record(0),
                        )
                    }.size
            val titles = (8_000_000L / oneRecord + 2).toInt()
            val target = files.file("big.boundlessbk")
            writeFile(target, titles, rows = 3_000)
            assertTrue(inflatedSize(target) >= 8_000_000L, "the file must hold 8 MB of JSON")
            var nodesPerRecord = 0L
            repeat(5) { round ->
                val gauge = NodeGauge()
                val reader = readerOver(target, gauge)
                assertEquals(
                    titles,
                    reader
                        .inventory()
                        .value()
                        .contents.payloadSizes["library"],
                )
                assertEquals(0L, gauge.built, "the skipping pass builds no tree")
                var count = 0
                for (item in reader.library().value()) {
                    count++
                    assertEquals("series/${count - 1}/with/a/longer/path", item.entry.series.mangaId)
                }
                assertEquals(titles, count)
                assertEquals(0L, gauge.live, "everything built is released when the pass ends, round $round")
                if (round == 0) nodesPerRecord = gauge.built / titles
                assertEquals(nodesPerRecord * titles, gauge.built, "every record builds the same tree")
                assertTrue(gauge.peakLive <= nodesPerRecord, "peak ${gauge.peakLive} must stay at one record of $nodesPerRecord nodes")
                assertEquals(3_000, reader.history().value().count())
                assertEquals(0, reader.report.totalSkipped)
                reader.close()
            }
            assertTrue(nodesPerRecord in 1..80, "a record is a few dozen nodes, not the file: $nodesPerRecord")
        }
    }

    @Test
    fun theNodesAliveDoNotGrowWithTheSizeOfTheFile() {
        TempFiles.use { files ->
            val peaks =
                listOf(10, 1_000, 8_000).map { titles ->
                    val target = files.file("size-$titles.boundlessbk")
                    writeFile(target, titles, rows = 0)
                    val gauge = NodeGauge()
                    readerOver(target, gauge).library().value().count()
                    gauge.peakLive
                }
            assertEquals(1, peaks.toSet().size, "the peak was $peaks")
        }
    }

    private class FailingSource(
        delegate: Source,
        private val failAfter: Long,
    ) : ForwardingSource(delegate) {
        private var total = 0L

        override fun read(
            sink: Buffer,
            byteCount: Long,
        ): Long {
            if (total >= failAfter) throw IOException("the storage went away")
            val read = super.read(sink, minOf(byteCount, failAfter - total))
            if (read > 0) total += read
            return read
        }
    }

    @Test
    fun aStreamThatBreaksHalfWayEndsTheSequenceAndSaysWhy() {
        val text = payload("\"library\": [${(0 until 400).joinToString { libraryRecord("m$it") }}]")
        var opens = 0
        val reader =
            BackupReader({
                opens++
                val source: Source = Buffer().writeUtf8(text)
                (if (opens == 1) source else FailingSource(source, failAfter = text.length / 2L)).buffer()
            })
        assertEquals(
            400,
            reader
                .inventory()
                .value()
                .contents.payloadSizes["library"],
        )
        val read = reader.library().value().toList()
        assertTrue(read.size in 1..399, "some records come before the break: ${read.size}")
        assertEquals(AppError.InvalidInput("That backup file is damaged and cannot be read."), reader.report.failure("library"))
        assertEquals(null, reader.report.failure("history"))
    }

    @Test
    fun anEagerSectionOnABrokenStreamIsAFailureValue() {
        val text = payload("\"categories\": [${(0 until 400).joinToString { """{"id": "i$it", "name": "n$it"}""" }}]")
        var opens = 0
        val reader =
            BackupReader({
                opens++
                val source: Source = Buffer().writeUtf8(text)
                (if (opens == 1) source else FailingSource(source, failAfter = text.length / 2L)).buffer()
            })
        reader.inventory().value()
        assertIs<Outcome.Failure>(reader.categories())
    }

    @Test
    fun aStreamThatCannotBeOpenedIsAFailureNotAThrow() {
        val reader = BackupReader({ throw IOException("no such file") })
        val failure = reader.inventory()
        assertEquals(AppError.Storage("That backup file could not be read."), (failure as Outcome.Failure).error)
        assertIs<Outcome.Failure>(reader.library())
    }

    @Test
    fun aStreamThatCannotBeOpenedForASectionPassIsAFailureToo() {
        val text = payload("\"library\": [${libraryRecord()}]")
        var opens = 0
        val reader =
            BackupReader({
                if (++opens > 1) throw IOException("gone")
                Buffer().writeUtf8(text)
            })
        reader.inventory().value()
        assertEquals(AppError.Storage("That backup file could not be read."), (reader.library() as Outcome.Failure).error)
    }

    @Test
    fun closingTheReaderClosesPassesThatWereNotReadToTheEnd() {
        val text = payload("\"library\": [${(0 until 50).joinToString { libraryRecord("m$it") }}]")
        var opened = 0
        var closed = 0
        val reader =
            BackupReader({
                opened++
                object : ForwardingSource(Buffer().writeUtf8(text)) {
                    override fun close() {
                        closed++
                        super.close()
                    }
                }.buffer()
            })
        reader.inventory().value()
        assertEquals(opened, closed, "the inventory pass closes its stream")
        val first = reader.library().value().first()
        assertEquals("m0", first.entry.series.mangaId)
        assertEquals(opened - 1, closed, "the abandoned pass is still open")
        reader.close()
        assertEquals(opened, closed)
        reader.close()
        assertEquals(opened, closed, "closing twice is harmless")
    }

    @Test
    fun aPassThatReachesTheEndClosesItsStreamAtOnce() {
        val text = payload("\"library\": [${libraryRecord()}]")
        var opened = 0
        var closed = 0
        val reader =
            BackupReader({
                opened++
                object : ForwardingSource(Buffer().writeUtf8(text)) {
                    override fun close() {
                        closed++
                        super.close()
                    }
                }.buffer()
            })
        assertEquals(1, reader.library().all().size)
        assertEquals(opened, closed)
        assertNotNull(reader.report)
    }

    private fun BufferedSource.use(block: (BufferedSource) -> Long): Long =
        try {
            block(this)
        } finally {
            close()
        }
}
