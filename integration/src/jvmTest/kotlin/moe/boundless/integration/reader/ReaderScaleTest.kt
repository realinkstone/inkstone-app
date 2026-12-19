package moe.boundless.integration.reader

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.ReaderBudgets
import moe.boundless.core.model.reader.novel.MarkAnchors
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.preferences.reader.updateNovels
import moe.boundless.data.reader.NovelMarkDraft
import moe.boundless.data.testing.scaledBudget
import moe.boundless.integration.eventually
import moe.boundless.integration.ok
import moe.boundless.integration.timed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * The reader at the size the design budgets for (sections 6, 7 and 15): a title of 2,000 chapters opened with half of them
 * read, a chapter of 200 pages read to its end, and a novel chapter of 200,000 characters with the 5,000 marks a title may keep.
 * Opening runs on the real runtime and real QuickJS and the real database; the platform's decoding and text measuring are the two
 * things left out. The measured figures are printed, scaled by `scaledBudget` for a slower binary, and the numbers worth keeping
 * are in docs/performance/reader.md.
 */
class ReaderScaleTest {
    private val series = SeriesRef(ReaderSource.ID, "long")

    private fun report(
        what: String,
        took: Duration,
    ) = println("SCALE $what: $took")

    @Test
    fun `a title of 2000 chapters with a thousand of them read opens at its middle chapter inside the budget`() =
        readerTest { graph ->
            graph.install(
                SiteTitle("long", "Long One", chaptersOf(2000, pages = 2)),
                SiteTitle("short", "Short One", chaptersOf(2, pages = 2)),
            )
            // The first call into a source loads its engine, which is not what a reader pays on every open.
            graph.reader("short", "c1").awaitComic()
            graph.base.readMarks
                .markRead(series, List(1000) { "c${it + 1}" })
                .ok()

            val (shown, took) = timed { graph.reader("long", "c1500").awaitComic() }

            report("opening chapter 1500 of a title of 2000 chapters with 1000 read", took)
            assertEquals(2000, shown.chapter?.count)
            assertEquals(1499, shown.chapter?.position)
            assertEquals("c1500", shown.comic.chapterId)
            assertTrue(took < scaledBudget(BUDGET_OPEN_LONG), "the open took $took, budget ${scaledBudget(BUDGET_OPEN_LONG)}")
        }

    @Test
    fun `a chapter of 200 pages holds a bounded page window from its first page to its last`() =
        readerTest { graph ->
            graph.install(SiteTitle("long", "Long One", listOf(SiteChapter("c1", 1, pages = 200))))
            graph.warmer.warmTime = 3.milliseconds
            val reader = graph.reader("long", "c1")
            val shown = reader.awaitComic()
            reader.started()
            assertEquals(200, shown.pageRefs.size)
            val extent = 200 * PAGE_POINTS

            // The reader goes page by page, as a finger does, and the window is judged every ten pages once it has caught up.
            for (page in 0 until 200) {
                reader.strip(offset = page * PAGE_POINTS, extent = extent, decoded = page == 199, page = page)
                if (page % 10 != 9 && page != 199) continue
                val reach = minOf(199, page + CACHE_AHEAD)
                if (page < 199) eventually("the pages up to $reach to be asked for") { urlOf(reach) in graph.warmer.warmed }
                val furthest = graph.warmer.warmed.maxOf { pageOf(it) }
                assertTrue(furthest <= page + CACHE_AHEAD, "at page $page the window reached page $furthest")
            }
            eventually("the last pages to be asked for") { urlOf(199) in graph.warmer.warmed }
            val warmed = graph.warmer.warmed

            assertEquals(warmed.size, warmed.toSet().size, "a page is asked for once however the reader goes back and forth")
            assertEquals((1..199).map(::urlOf).toSet(), warmed.toSet(), "every page after the first is asked for once, and the first never")
            assertTrue(
                graph.warmer.peak in 1..ReaderBudgets.Standard.preloadInFlight,
                "at most four warms ran at once, ${graph.warmer.peak} did",
            )
            assertEquals(200, reader.state.pageRefs.size)
            assertTrue(
                reader.state.pageRefs.all {
                    it.headers ===
                        reader.state.pageRefs
                            .first()
                            .headers
                },
                "the pages share one headers map",
            )
        }

    @Test
    fun `a novel chapter of 200000 characters paginates inside the budget with 5000 marks placed`() =
        readerTest { graph ->
            val paragraphs = List(1000) { i -> "Paragraph $i begins here. " + List(30) { j -> "word_${i}_$j" }.joinToString(" ") + ". " }
            val text = paragraphs.joinToString("\n\n")
            graph.install(SiteTitle("big", "Big Novel", listOf(SiteChapter("c1", 1, pages = 0, text = text)), medium = "novel"))
            val big = SeriesRef(ReaderSource.ID, "big")
            val chapter = ChapterRef(big, "c1")
            graph.preferences.updateNovels { it.copy(readingMode = NovelReadingMode.PagedLtr) }
            val (_, adding) =
                timed {
                    repeat(NovelMark.MAX_PER_TITLE) { n ->
                        val paragraph = n % 1000
                        val draft =
                            NovelMarkDraft(
                                "c1",
                                "word_${paragraph}_${n / 1000}",
                                paragraph = paragraph,
                                progress =
                                    paragraph / 1000.0,
                            )
                        graph.marks.add(big, draft).ok()
                    }
                }
            report("adding 5000 marks to the real table", adding)
            assertEquals(
                NovelMark.MAX_PER_TITLE,
                graph.marks
                    .observeChapter(chapter)
                    .first()
                    .size,
            )

            val reader = graph.reader("big", "c1")
            val shown = reader.awaitNovel()
            reader.started()
            val measured = shown.novel.paragraphs
            assertTrue(measured.sumOf { it.length } >= 200_000, "the chapter is ${measured.sumOf { it.length }} characters")
            val pages = paginate(measured)
            reader.send(pagedReport(measured, pages, 0))
            val marked = reader.await("the 5000 marks in the text") { it.novel.marks.size == NovelMark.MAX_PER_TITLE }.novel.marks

            paginate(measured)
            val (laidOut, paginating) = timed { paginate(measured) }
            val (placed, placing) = timed { MarkAnchors.place(measured, marked) }

            report("paginating 200000 characters in ${laidOut.size} pages", paginating)
            report("placing 5000 marks in 1000 paragraphs", placing)
            assertTrue(placed.all { it.isLocated }, "every mark is found in the text")
            assertTrue(paginating < scaledBudget(BUDGET_PAGINATE), "pagination took $paginating, budget ${scaledBudget(BUDGET_PAGINATE)}")
            assertTrue(placing < scaledBudget(BUDGET_PLACE), "placing took $placing, budget ${scaledBudget(BUDGET_PLACE)}")
        }

    private fun urlOf(page: Int) = "${ReaderSource.CDN}/long/c1/${page + 1}.jpg"

    private fun pageOf(url: String) = url.substringAfterLast('/').removeSuffix(".jpg").toInt() - 1

    private companion object {
        val BUDGET_OPEN_LONG = 400.milliseconds
        val BUDGET_PAGINATE = 50.milliseconds
        val BUDGET_PLACE = 1500.milliseconds
        const val PAGE_POINTS = 1000.0
        const val CACHE_AHEAD = 8
    }
}
