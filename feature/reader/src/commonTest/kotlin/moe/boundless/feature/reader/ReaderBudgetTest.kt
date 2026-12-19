package moe.boundless.feature.reader

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.reader.ReaderChapterList
import moe.boundless.core.model.reader.ReaderChapterOptions
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.model.reader.StripGeometry
import moe.boundless.core.model.reader.novel.LineMetric
import moe.boundless.core.model.reader.novel.MarkAnchors
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.novel.ParagraphMeasurer
import moe.boundless.core.model.reader.novel.ProsePagination
import moe.boundless.core.model.reader.novel.ProseText
import moe.boundless.core.preferences.reader.ReaderSettingsJson
import moe.boundless.data.testing.scaledBudget
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * The shared half of the budgets of design section 12: what Kotlin does between a gesture and the platform's draw, held to
 * numbers so it cannot regress silently. The native half (frames, decode time, memory after 200 pages) is measured by the
 * benchmark module and the Instruments checks of the integration task. [scaledBudget] stretches each figure for a Kotlin/Native
 * test binary, which is an unoptimized build.
 */
class ReaderBudgetTest {
    private inline fun within(
        budget: Duration,
        what: String,
        block: () -> Unit,
    ) {
        block() // warm up the JIT: the budget is for steady state
        val start = TimeSource.Monotonic.markNow()
        block()
        val took = start.elapsedNow()
        assertTrue(took <= scaledBudget(budget), "$what took $took, budget ${scaledBudget(budget)}")
    }

    @Test
    fun `a 500 page strip lays out and answers 10000 lookups in 10 ms`() {
        val aspects = List(500) { if (it % 7 == 0) null else 0.2 + (it % 5) * 0.1 }

        within(10.milliseconds, "strip geometry") {
            val strip = StripGeometry(aspects, columnWidth = 1080.0, gap = 12.0, devicePixelRatio = 2.625)
            var sink = 0
            for (i in 0 until 10_000) sink += strip.pageForOffset(i * 37.0)
            assertTrue(sink >= 0)
        }
    }

    @Test
    fun `a chapter list of 2000 chapters sorts and filters in 40 ms`() {
        val chapters =
            List(2000) {
                SourceChapter(
                    "c$it",
                    "Chapter $it",
                    (2000 - it) / 2.0,
                    null,
                    if (it % 3 ==
                        0
                    ) {
                        "Group"
                    } else {
                        null
                    },
                    null,
                )
            }
        val options = ReaderChapterOptions(skipChaptersMarkedRead = true, skipDuplicatedChapters = true)

        within(40.milliseconds, "chapter list") {
            ReaderChapterList.of(chapters, "c10", options, isRead = { it.hashCode() % 5 == 0 })
        }
    }

    @Test
    fun `a 200000 character chapter breaks into pages in 50 ms and maps a reflow in 5 ms`() {
        val text = (1 until 1_000).joinToString("\n\n") { "Paragraph $it. " + "word ".repeat(40) }
        val paragraphs = ProseText.paragraphs(text)
        val measurer = ParagraphMeasurer { t, _ -> (t.indices step 60).map { LineMetric(it, minOf(t.length, it + 60), 20.0) } }
        val narrow = ParagraphMeasurer { t, _ -> (t.indices step 40).map { LineMetric(it, minOf(t.length, it + 40), 20.0) } }
        val wide = ProsePagination.paginate(paragraphs, measurer, 360.0, 640.0, 14.0)

        within(50.milliseconds, "pagination") { ProsePagination.paginate(paragraphs, measurer, 360.0, 640.0, 14.0) }
        val fresh = ProsePagination.paginate(paragraphs, narrow, 360.0, 640.0, 14.0)
        within(5.milliseconds, "reflow") {
            for (page in wide.indices step 8) ProsePagination.reflowedPageIndex(wide, page, fresh)
        }
    }

    @Test
    fun `500 marks are placed in 300 paragraphs in 200 ms`() {
        val paragraphs = List(300) { "The fox $it ran over the hill and the fox ran back, quietly. ".repeat(4) }
        val marks = List(500) { NovelMark(id = "m$it", chapterId = "c", quote = "fox ${it % 300} ran", paragraph = it % 300) }

        within(200.milliseconds, "mark placement") {
            val placed = MarkAnchors.place(paragraphs, marks)
            assertTrue(placed.all { it.isLocated })
        }
    }

    @Test
    fun `the whole settings document encodes and decodes in 10 ms`() {
        val settings = ReaderSettings()

        within(10.milliseconds, "settings json") {
            ReaderSettingsJson.decode(ReaderSettingsJson.encode(settings))
        }
    }

    @Test
    fun `opening a chapter of a 500 chapter title into 200 pages builds its state in 100 ms`() =
        runReaderTest(
            chapters = chaptersOf(500),
            opened =
                moe.boundless.core.model
                    .ChapterRef(SERIES, "c250"),
            configure = {
                pagesHandler = { _, _, _ ->
                    moe.boundless.core.common.Outcome
                        .Success(comicPages(200))
                }
            },
        ) {
            val start = TimeSource.Monotonic.markNow()
            settle()
            val took = start.elapsedNow()

            assertTrue(state.body is ReaderBody.Comic)
            assertTrue(took <= scaledBudget(100.milliseconds), "open took $took")
        }
}
