package moe.boundless.feature.reader.comic.flow

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.readState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Auto Advance: the next chapter opens by itself at the true bottom, once, after the last page decoded (design 8.2 and 8.3). */
class ComicFlowAutoAdvanceTest {
    private val auto = ComicReaderSettings(chapterNavigation = navigation(ChapterNavigationMode.AutoAdvance, preload = false))

    @Test
    fun `a strip at its true bottom opens the next chapter once the last page has decoded`() =
        runFlowTest(comic = auto) {
            start()

            strip(offset = 0.0, extent = 3000.0, decoded = false)
            assertEquals("c2", chapterId)
            strip(offset = 2960.0, extent = 3000.0, decoded = false)
            assertEquals("c2", chapterId, "a bottom made of placeholders is not the bottom")

            lastDecoded()

            assertEquals("c3", chapterId)
            assertEquals(listOf("read src:m1 c2"), fixture.readMarks.calls)
        }

    @Test
    fun `a step that was refused is asked again by the next report and then not again`() =
        runFlowTest(comic = auto) {
            start()
            val taken = ArrayList<Boolean>()
            host.steps =
                object : moe.boundless.feature.reader.session.ChapterSteps {
                    override suspend fun step(
                        forward: Boolean,
                        cause: moe.boundless.feature.reader.session.StepCause,
                    ): Boolean = (taken.size >= 1).also { taken += it }

                    override suspend fun open(
                        chapterId: String,
                        page: Int?,
                    ) = Unit

                    override suspend fun reload() = Unit
                }

            strip(offset = 2960.0, extent = 3000.0)
            strip(offset = 2970.0, extent = 3000.0)
            strip(offset = 2980.0, extent = 3000.0)

            assertEquals(listOf(false, true), taken)
        }

    @Test
    fun `a report that says the last page decoded is enough`() =
        runFlowTest(comic = auto) {
            start()

            strip(offset = 2960.0, extent = 3000.0, decoded = true)

            assertEquals("c3", chapterId)
        }

    @Test
    fun `forty points from the extent is the bottom and forty one is not`() =
        runFlowTest(comic = auto) {
            start()

            strip(offset = 2959.0, extent = 3000.0)
            assertEquals("c2", chapterId)

            strip(offset = 2960.0, extent = 3000.0)
            assertEquals("c3", chapterId)
        }

    @Test
    fun `a one page strip opens the next chapter after its page decoded and not before`() =
        runFlowTest(comic = auto, pageCounts = mapOf("c2" to 1)) {
            start()

            strip(offset = 0.0, extent = 0.0, decoded = false)
            assertEquals(1.0, state.progress.fraction, "a chapter that fits reads as read at its first report")
            assertEquals("c2", chapterId, "nothing scrolls and nothing has decoded yet")

            decoded(page = 0)

            assertEquals("c3", chapterId)
        }

    @Test
    fun `a decode of a page the chapter lacks or of a chapter the book lacks counts for nothing`() =
        runFlowTest(comic = auto, pageCounts = mapOf("c2" to 1)) {
            start()
            strip(offset = 0.0, extent = 0.0, decoded = false)

            decoded(page = 3)
            decoded(page = -1)
            decoded(page = 0, chapterId = "c9")

            assertEquals("c2", chapterId)
        }

    @Test
    fun `a page that decoded before the report is remembered by the report that follows`() =
        runFlowTest(comic = auto, pageCounts = mapOf("c2" to 1)) {
            start()

            decoded(page = 0)
            assertEquals("c2", chapterId, "no report has been heard yet")

            strip(offset = 0.0, extent = 0.0, decoded = false)

            assertEquals("c3", chapterId)
        }

    @Test
    fun `it fires once however many reports follow while the next chapter loads`() {
        val release = gate()
        runFlowTest(
            comic = auto,
            configure = {
                val answer = pagesHandler
                pagesHandler = { manga, chapter, bypass ->
                    if (chapter == "c3") release.await()
                    answer(manga, chapter, bypass)
                }
            },
        ) {
            start()
            strip(offset = 2960.0, extent = 3000.0)
            strip(offset = 2980.0, extent = 3000.0)
            decoded(page = 4)
            release.complete(Unit)
            settle()

            assertEquals("c3", chapterId)
            assertEquals(1, client.pagesCalls.count { it == "m1/c3" })
            assertEquals(0, client.pagesCalls.count { it == "m1/c4" })
        }
    }

    @Test
    fun `a late report of the chapter just left does not skip the one after`() =
        runFlowTest(comic = auto) {
            start()
            strip(offset = 2960.0, extent = 3000.0)
            assertEquals("c3", chapterId)

            strip(offset = 2990.0, extent = 3000.0, chapterId = "c2")

            assertEquals("c3", chapterId)
            assertEquals(0, client.pagesCalls.count { it == "m1/c4" })
        }

    @Test
    fun `every chapter that loads gets its own advance`() =
        runFlowTest(comic = auto) {
            start()
            strip(offset = 2960.0, extent = 3000.0)
            assertEquals("c3", chapterId)

            strip(offset = 2960.0, extent = 3000.0)

            assertEquals("c4", chapterId)
        }

    @Test
    fun `the last chapter has nowhere to go and says nothing about it`() =
        runFlowTest(comic = auto, opened = ChapterRef(SERIES, "c5")) {
            start()

            strip(offset = 2960.0, extent = 3000.0)

            assertEquals("c5", chapterId)
            assertNull(state.toast)
        }

    @Test
    fun `the other modes never advance by themselves`() {
        for (mode in listOf(ChapterNavigationMode.Buttons, ChapterNavigationMode.Pull, ChapterNavigationMode.InfiniteScroll)) {
            runFlowTest(comic = ComicReaderSettings(chapterNavigation = navigation(mode, preload = false))) {
                start()

                strip(offset = 2960.0, extent = 3000.0)
                lastDecoded()

                assertEquals("c2", chapterId, "$mode")
            }
        }
    }

    @Test
    fun `a paged comic is not a strip and never advances at a cell`() =
        runFlowTest(comic = auto.copy(readingMode = ComicReadingMode.PagedLtr)) {
            start()

            paged(cell = 0, cellCount = 5, decoded = true)
            paged(cell = 4, cellCount = 5, decoded = true)
            lastDecoded()

            assertEquals("c2", chapterId)
        }

    @Test
    fun `with skip read chapters it opens the chapter the step rule names`() =
        runFlowTest(
            comic = auto.copy(chapterNavigation = navigation(ChapterNavigationMode.AutoAdvance, preload = false, skipRead = true)),
        ) {
            start()
            fixture.readMarks.set(SERIES, readState("c3"))

            strip(offset = 2960.0, extent = 3000.0)

            assertEquals("c4", chapterId)
            assertEquals("Skipped 1 read chapter", state.toast?.text)
        }
}
