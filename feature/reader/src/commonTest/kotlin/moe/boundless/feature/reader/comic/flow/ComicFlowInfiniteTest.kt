package moe.boundless.feature.reader.comic.flow

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.feature.reader.FAILURE
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.readState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Infinite Scroll: the next chapter stitched on once, the chapter in view, completion by scrolling past, untrusted progress. */
class ComicFlowInfiniteTest {
    private val infinite =
        ComicReaderSettings(
            chapterNavigation = navigation(ChapterNavigationMode.InfiniteScroll, preload = false),
            chapterTitleCard = true,
        )

    @Test
    fun `the next chapter is stitched on within a fifth of the extent or eight hundred of the end`() {
        runFlowTest(comic = infinite) {
            start()

            strip(offset = 3999.0, extent = 5000.0)
            assertEquals(listOf("c2"), bookIds, "a lead of a thousand: 3999 is still before it")

            strip(offset = 4000.0, extent = 5000.0)
            assertEquals(listOf("c2", "c3"), bookIds)
        }
        runFlowTest(comic = infinite) {
            start()

            strip(offset = 199.0, extent = 1000.0)
            assertEquals(listOf("c2"), bookIds, "a short chapter keeps a lead of eight hundred")

            strip(offset = 200.0, extent = 1000.0)
            assertEquals(listOf("c2", "c3"), bookIds)
        }
    }

    @Test
    fun `the stitched chapter carries its own pages labels and the end of the series flag`() =
        runFlowTest(comic = infinite) {
            start()

            strip(offset = 4500.0, extent = 5000.0)

            val first = chapter("c2")
            val next = chapter("c3")
            assertEquals("Chapter 3", next?.label)
            assertEquals(5, next?.pages?.size)
            assertEquals("Chapter 4", next?.nextLabel)
            assertFalse(next?.endsSeries ?: true)
            assertEquals("Chapter 3", first?.nextLabel)
            assertEquals(
                "End of Chapter 2. Now: Chapter 3.",
                StitchedStrip.dividerText(requireNotNull(first).label, requireNotNull(next).label),
            )
        }

    @Test
    fun `the last chapter of the series is stitched on as the end`() =
        runFlowTest(comic = infinite, opened = ChapterRef(SERIES, "c4")) {
            start()

            strip(offset = 4500.0, extent = 5000.0)

            assertEquals(listOf("c4", "c5"), bookIds)
            assertTrue(chapter("c5")?.endsSeries ?: false)
            assertEquals(null, chapter("c5")?.nextLabel)
        }

    @Test
    fun `it stitches once however many reports follow`() =
        runFlowTest(comic = infinite) {
            start()

            strip(offset = 4500.0, extent = 5000.0)
            // The strip is longer now: these are the reports of the renderer after it laid the stitched chapter out.
            strip(offset = 4600.0, extent = 7000.0)
            decoded(page = 4)
            strip(offset = 4700.0, extent = 7000.0)

            assertEquals(listOf("c2", "c3"), bookIds)
            assertEquals(1, client.pagesCalls.count { it == "m1/c3" })
            assertEquals(0, client.pagesCalls.count { it == "m1/c4" })
        }

    @Test
    fun `the chapter after it waits for a report of the longer strip`() =
        runFlowTest(comic = infinite) {
            start()

            strip(offset = 4500.0, extent = 5000.0)
            decoded(page = 4)
            assertEquals(listOf("c2", "c3"), bookIds, "the report before the stitch must not stitch the next one too")

            strip(offset = 4500.0, extent = 10000.0)
            assertEquals(listOf("c2", "c3"), bookIds, "the strip is long again and the end is far")

            strip(offset = 9000.0, extent = 10000.0)
            assertEquals(listOf("c2", "c3", "c4"), bookIds)
        }

    @Test
    fun `a one page strip stitches the next chapter at its first report`() =
        runFlowTest(comic = infinite, pageCounts = mapOf("c2" to 1)) {
            start()

            strip(offset = 0.0, extent = 0.0, decoded = false)

            assertEquals(listOf("c2", "c3"), bookIds)
            assertEquals(1.0, state.progress.fraction)
        }

    @Test
    fun `a stitch that failed is tried again when the page decodes and not before`() {
        var failures = 1
        runFlowTest(
            comic = infinite,
            pageCounts = mapOf("c2" to 1),
            configure = {
                val answer = pagesHandler
                pagesHandler = { manga, chapter, bypass ->
                    if (chapter == "c3" && failures > 0) {
                        failures -= 1
                        Outcome.Failure(FAILURE)
                    } else {
                        answer(manga, chapter, bypass)
                    }
                }
            },
        ) {
            start()

            strip(offset = 0.0, extent = 0.0, decoded = false)
            assertEquals(listOf("c2"), bookIds)
            assertEquals(1, client.pagesCalls.count { it == "m1/c3" })

            // A report straight after the failure does not ask again; one after the wait does.
            strip(offset = 0.0, extent = 0.0, decoded = false)
            assertEquals(1, client.pagesCalls.count { it == "m1/c3" })
            advance(16_000)
            decoded(page = 0)

            assertEquals(listOf("c2", "c3"), bookIds)
            assertEquals(2, client.pagesCalls.count { it == "m1/c3" })
        }
    }

    @Test
    fun `an empty next chapter is stitched on empty so the strip goes on past it`() =
        runFlowTest(comic = infinite, pageCounts = mapOf("c3" to 0)) {
            start()

            strip(offset = 4500.0, extent = 5000.0)
            assertEquals(listOf("c2", "c3"), bookIds)
            assertEquals(0, chapter("c3")?.pages?.size)
            assertEquals("Chapter 3", chapter("c3")?.label)

            strip(offset = 4500.0, extent = 5200.0)
            assertEquals(listOf("c2", "c3", "c4"), bookIds)
        }

    @Test
    fun `no chapter is stitched where the step rule would skip the neighbour`() =
        runFlowTest(
            comic =
                ComicReaderSettings(
                    chapterNavigation = navigation(ChapterNavigationMode.InfiniteScroll, preload = false, skipRead = true),
                ),
        ) {
            start()
            fixture.readMarks.set(SERIES, readState("c3"))

            strip(offset = 4500.0, extent = 5000.0)

            assertEquals(listOf("c2"), bookIds, "the Next card jumps to c4, so c3 is not stitched on")
            assertEquals(0, client.pagesCalls.count { it == "m1/c3" })
        }

    @Test
    fun `nothing is stitched after the last chapter`() =
        runFlowTest(comic = infinite, opened = ChapterRef(SERIES, "c5")) {
            start()

            strip(offset = 4500.0, extent = 5000.0)

            assertEquals(listOf("c5"), bookIds)
        }

    @Test
    fun `a stitch that outlives its book stitches nothing`() {
        val release = gate()
        var held = true
        runFlowTest(
            comic = infinite,
            configure = {
                val answer = pagesHandler
                pagesHandler = { manga, chapter, bypass ->
                    if (chapter == "c3" && held) {
                        held = false
                        release.await()
                    }
                    answer(manga, chapter, bypass)
                }
            },
        ) {
            start()
            strip(offset = 4500.0, extent = 5000.0)
            assertEquals(listOf("c2"), bookIds, "the fetch is held")

            send(ReaderEvent.NextChapter)
            assertEquals(listOf("c3"), bookIds)

            release.complete(Unit)
            settle()

            assertEquals(listOf("c3"), bookIds, "the chapter the held fetch brought belongs to the book that is gone")
        }
    }

    @Test
    fun `a stitch does not hold up the book that replaced the one it was for`() {
        val release = gate()
        var held = true
        runFlowTest(
            comic = infinite,
            configure = {
                val answer = pagesHandler
                pagesHandler = { manga, chapter, bypass ->
                    if (chapter == "c3" && held) {
                        held = false
                        release.await()
                    }
                    answer(manga, chapter, bypass)
                }
            },
        ) {
            start()
            strip(offset = 4500.0, extent = 5000.0)
            send(ReaderEvent.NextChapter)
            assertEquals(listOf("c3"), bookIds)

            strip(offset = 4500.0, extent = 5000.0)

            assertEquals(listOf("c3", "c4"), bookIds)
            release.complete(Unit)
            settle()
            assertEquals(listOf("c3", "c4"), bookIds)
        }
    }

    @Test
    fun `scrolling into the next chapter moves the dock and finishes the one passed`() =
        runFlowTest(comic = infinite) {
            start()
            lastDecoded()
            strip(offset = 4500.0, extent = 5000.0)
            assertEquals("c2", chapterId)

            strip(offset = 5200.0, extent = 10000.0, chapterId = "c3")

            assertEquals("c3", chapterId)
            assertEquals(listOf("read src:m1 c2"), fixture.readMarks.calls)
            assertEquals(1.0, row("c2")?.progressFraction)
        }

    @Test
    fun `scrolling into the next chapter shows its title card`() =
        runFlowTest(comic = infinite) {
            start()
            lastDecoded()
            strip(offset = 4500.0, extent = 5000.0)
            strip(offset = 5200.0, extent = 10000.0, chapterId = "c3")

            assertEquals("c3", chapterId)
            assertEquals(true, state.arrival?.forward)
            assertEquals("3 of 5", state.arrival?.place)
        }

    @Test
    fun `a chapter scrolled into on a stitched strip starts at 0 percent and not where it sits in the strip`() =
        runFlowTest(comic = infinite) {
            start()
            lastDecoded()
            strip(offset = 4500.0, extent = 5000.0)
            // c3 is stitched under c2: the strip now scrolls 10000 and c3 runs from 5000 over 4400 of its own.
            strip(offset = 5000.0, extent = 10000.0, chapterId = "c3", chapterStart = 5000.0, chapterExtent = 4400.0)

            assertEquals("c3", chapterId)
            assertEquals(0.0, state.progress.fraction)

            strip(offset = 7200.0, extent = 10000.0, chapterId = "c3", chapterStart = 5000.0, chapterExtent = 4400.0)

            assertEquals(0.5, state.progress.fraction)
        }

    @Test
    fun `with the title card off scrolling into the next chapter shows none`() =
        runFlowTest(comic = infinite.copy(chapterTitleCard = false)) {
            start()
            lastDecoded()
            strip(offset = 4500.0, extent = 5000.0)
            strip(offset = 5200.0, extent = 10000.0, chapterId = "c3")

            assertEquals("c3", chapterId)
            assertNull(state.arrival)
        }

    @Test
    fun `a chapter whose last page never decoded is not credited by scrolling past it`() =
        runFlowTest(comic = infinite) {
            start()
            strip(offset = 4500.0, extent = 5000.0, decoded = false)

            strip(offset = 5200.0, extent = 10000.0, chapterId = "c3", decoded = false)

            assertEquals("c3", chapterId)
            assertTrue(fixture.readMarks.calls.isEmpty())
        }

    @Test
    fun `a fling over a short chapter credits only the chapters that were in view`() =
        runFlowTest(comic = infinite) {
            start()
            lastDecoded()
            strip(offset = 4500.0, extent = 5000.0)
            decoded(page = 4, chapterId = "c3")
            strip(offset = 9500.0, extent = 10000.0, chapterId = "c2")

            // The renderer flung from c2 to c4 without any report naming c3.
            assertEquals(listOf("c2", "c3", "c4"), bookIds)
            strip(offset = 12000.0, extent = 15000.0, chapterId = "c4")

            assertEquals("c4", chapterId)
            assertEquals(listOf("read src:m1 c2"), fixture.readMarks.calls, "c3 was never named as in view")
        }

    @Test
    fun `scrolling back moves the dock back and credits nothing`() =
        runFlowTest(comic = infinite) {
            start()
            lastDecoded()
            strip(offset = 4500.0, extent = 5000.0)
            strip(offset = 5200.0, extent = 10000.0, chapterId = "c3")
            assertEquals("c3", chapterId)
            val marks = fixture.readMarks.calls.toList()

            strip(offset = 2000.0, extent = 10000.0, chapterId = "c2")

            assertEquals("c2", chapterId)
            assertEquals(marks, fixture.readMarks.calls)
        }

    @Test
    fun `a stitched strip report without the chapter's range writes the row on a chapter change and not for a scroll`() =
        runFlowTest(comic = infinite) {
            start()
            strip(offset = 4500.0, extent = 5000.0)
            strip(offset = 5200.0, extent = 10000.0, chapterId = "c3")
            assertEquals(0.0, row("c3")?.progressFraction, "the chapter entered gets its row at its top")

            strip(offset = 8000.0, extent = 10000.0, chapterId = "c3")
            advance(5_000)

            assertEquals(0.0, row("c3")?.progressFraction, "a share over two chapters is not a share of this one")
            assertEquals(0.8, state.progress.fraction, "the dock still follows the strip")
        }

    @Test
    fun `leaving a stitched strip after a report without the chapter's range writes no position of it`() =
        runFlowTest(comic = infinite) {
            start()
            strip(offset = 4500.0, extent = 5000.0)
            strip(offset = 8000.0, extent = 10000.0, chapterId = "c2")

            send(ReaderEvent.ScreenStopped)
            advance(5_000)

            // c2 was last written at the top when it opened: the flush of a share over two chapters writes nothing.
            assertEquals(0.0, row("c2")?.progressFraction)
        }

    @Test
    fun `a stitched strip writes the share of the chapter in view after the delay`() =
        runFlowTest(comic = infinite) {
            start()
            lastDecoded()
            strip(offset = 4500.0, extent = 5000.0)
            strip(offset = 5000.0, extent = 10000.0, chapterId = "c3", chapterStart = 5000.0, chapterExtent = 4400.0)
            assertEquals(0.0, row("c3")?.progressFraction)

            strip(offset = 7200.0, extent = 10000.0, chapterId = "c3", chapterStart = 5000.0, chapterExtent = 4400.0)
            advance(5_000)

            assertEquals(0.5, row("c3")?.progressFraction)
        }

    @Test
    fun `leaving a stitched strip writes the share of the chapter in view`() =
        runFlowTest(comic = infinite) {
            start()
            lastDecoded()
            strip(offset = 4500.0, extent = 5000.0)
            strip(offset = 5000.0, extent = 10000.0, chapterId = "c3", chapterStart = 5000.0, chapterExtent = 4400.0)
            strip(offset = 8300.0, extent = 10000.0, chapterId = "c3", chapterStart = 5000.0, chapterExtent = 4400.0)

            send(ReaderEvent.ScreenStopped)

            assertEquals(0.75, row("c3")?.progressFraction)
        }

    @Test
    fun `scrolling back into a chapter read to its end writes where the report puts it and not its top`() =
        runFlowTest(comic = infinite) {
            start()
            lastDecoded()
            strip(offset = 4500.0, extent = 5000.0)
            strip(offset = 5200.0, extent = 10000.0, chapterId = "c3", chapterStart = 5000.0, chapterExtent = 4400.0)
            assertEquals(1.0, row("c2")?.progressFraction)

            strip(offset = 4180.0, extent = 10000.0, chapterId = "c2", chapterStart = 0.0, chapterExtent = 4400.0)

            assertEquals("c2", chapterId)
            assertEquals(0.95, row("c2")?.progressFraction)
            assertEquals(listOf("read src:m1 c2"), fixture.readMarks.calls, "scrolling back credits nothing")
        }

    @Test
    fun `the first book that replaces a stitched one is trusted again`() =
        runFlowTest(comic = infinite) {
            start()
            strip(offset = 4500.0, extent = 5000.0)
            strip(offset = 5200.0, extent = 10000.0, chapterId = "c3")
            send(ReaderEvent.NextChapter)
            assertEquals("c4", chapterId)
            assertEquals(listOf("c4"), bookIds)

            strip(offset = 5000.0, extent = 10000.0, chapterId = "c4")
            advance(4_000)

            assertEquals(0.5, row("c4")?.progressFraction)
            assertEquals(ReaderProgress(fraction = 0.5), state.progress)
        }

    @Test
    fun `a stitched chapter that is the last finishes the series at the bottom of the strip`() =
        runFlowTest(comic = infinite, opened = ChapterRef(SERIES, "c4")) {
            start()
            lastDecoded()
            strip(offset = 4500.0, extent = 5000.0)
            decoded(page = 4, chapterId = "c5")
            strip(offset = 5200.0, extent = 10000.0, chapterId = "c5")
            assertTrue("read src:m1 c4" in fixture.readMarks.calls)
            assertFalse("read src:m1 c5" in fixture.readMarks.calls)

            strip(offset = 10000.0, extent = 10000.0, chapterId = "c5")

            assertTrue("read src:m1 c5" in fixture.readMarks.calls)
        }

    @Test
    fun `the stitched chapter keeps the pages the source answered`() =
        runFlowTest(
            comic = infinite,
            configure = {
                val answer = pagesHandler
                pagesHandler = { manga, chapter, bypass ->
                    if (chapter == "c3") {
                        Outcome.Success(ChapterContent(pages = listOf("https://cdn.example.com/only.jpg"), headers = null, text = null))
                    } else {
                        answer(manga, chapter, bypass)
                    }
                }
            },
        ) {
            start()

            strip(offset = 4500.0, extent = 5000.0)

            assertEquals(listOf("https://cdn.example.com/only.jpg"), chapter("c3")?.pages?.map { it.url })
        }
}
