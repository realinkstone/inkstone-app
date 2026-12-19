package moe.boundless.integration.reader

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.preferences.reader.updateComics
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.integration.eventually
import moe.boundless.integration.ok
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Moving through a title in the comic reader over the real stores: Auto Advance on chapters of one page, where nothing ever
 * scrolls, a paged position that comes back on the same cell, Skip Read Chapters over real read marks, and the chapter sheet's
 * Hide Read, which the series page reads from the same store.
 */
class ReaderComicFlowTest {
    private val series = SeriesRef(ReaderSource.ID, "comic")
    private val onePage = SiteTitle("comic", "Comic One", chaptersOf(3, pages = 1))

    private suspend fun ReaderGraph.readIds(): Set<String> =
        base.readMarks
            .observe(series)
            .first()
            .readChapterIds

    private suspend fun ReaderGraph.autoAdvance() =
        preferences.updateComics {
            it.copy(chapterNavigation = it.chapterNavigation.copy(mode = ChapterNavigationMode.AutoAdvance))
        }

    @Test
    fun `a one page chapter in Auto Advance opens the next chapter once its page has decoded`() =
        readerTest { graph ->
            graph.install(onePage)
            graph.autoAdvance()
            val reader = graph.reader("comic", "c1")
            reader.awaitComic()
            reader.started()

            reader.strip(offset = 0.0, extent = 0.0, decoded = false)
            delay(300.milliseconds)
            assertEquals("c1", reader.state.chapter?.id, "nothing scrolls and nothing has decoded yet")

            reader.decoded(page = 0)

            reader.awaitComicChapter("c2")
            assertEquals(setOf("c1"), graph.readIds())
        }

    @Test
    fun `a one page chapter in Auto Advance as the last chapter marks it read and stays`() =
        readerTest { graph ->
            graph.install(onePage)
            graph.autoAdvance()
            val reader = graph.reader("comic", "c3")
            reader.awaitComic()
            reader.started()
            reader.strip(offset = 0.0, extent = 0.0, decoded = false)

            reader.decoded(page = 0)

            eventually("the last chapter to be marked read") { graph.readIds() == setOf("c3") }
            assertEquals("c3", reader.state.chapter?.id)
            // The seams are told on their own coroutines, after the mark is written.
            eventually("the account to be told") { graph.sinks.finished == listOf("comic c3") }
            eventually("the finished row") {
                graph.base.history
                    .recordsFor(series)
                    .single()
                    .progressFraction == 1.0
            }
        }

    @Test
    fun `a paged position written from a cell reopens on the same cell`() =
        readerTest { graph ->
            graph.install(SiteTitle("comic", "Comic One", chaptersOf(2, pages = 12)))
            graph.preferences.updateComics { it.copy(readingMode = ComicReadingMode.PagedLtr) }
            val reader = graph.reader("comic", "c1")
            reader.awaitComic()
            reader.started()
            reader.paged(cell = 7, cellCount = 12)

            reader.send(ReaderEvent.Close)
            eventually("the cell to be written") {
                graph.base.history
                    .recordsFor(series)
                    .singleOrNull()
                    ?.progressFraction == 7.0 / 11.0
            }
            reader.leave()

            val again = graph.reader("comic", "c1")
            val landing = assertNotNull(assertIs<ReaderBody.Comic>(again.awaitComic().body).book.landing)
            assertEquals(7, landing.page)
            assertEquals("c1", landing.chapterId)
        }

    @Test
    fun `a long strip comes back at the share it was left at`() =
        readerTest { graph ->
            graph.install(SiteTitle("comic", "Comic One", chaptersOf(2, pages = 12)))
            val reader = graph.reader("comic", "c1")
            reader.awaitComic()
            reader.started()
            reader.strip(offset = 3000.0, extent = 4000.0, decoded = false)

            reader.send(ReaderEvent.Close)
            eventually("the share to be written") {
                graph.base.history
                    .recordsFor(series)
                    .singleOrNull()
                    ?.progressFraction == 0.75
            }
            reader.leave()

            val landing = assertNotNull(assertIs<ReaderBody.Comic>(graph.reader("comic", "c1").awaitComic().body).book.landing)
            assertEquals(0.75, landing.fraction)
            assertEquals(null, landing.page)
        }

    @Test
    fun `the next chapter is asked for ahead near the end and a step to it asks the source once`() =
        readerTest { graph ->
            val site = graph.install(SiteTitle("comic", "Comic One", chaptersOf(3, pages = 4)))
            val reader = graph.reader("comic", "c1")
            reader.awaitComic()
            reader.started()
            reader.strip(offset = 500.0, extent = 4000.0, decoded = false)
            delay(300.milliseconds)
            assertEquals(listOf("comic/c1"), site.chapterRequests, "the start of a chapter asks for nothing ahead")

            reader.strip(offset = 3600.0, extent = 4000.0, decoded = false)
            eventually("the next chapter to be asked for") { "comic/c2" in site.chapterRequests }
            reader.send(ReaderEvent.NextChapter)

            reader.awaitComicChapter("c2")
            assertEquals(1, site.chapterRequests.count { it == "comic/c2" })
        }

    @Test
    fun `Skip Read Chapters steps over the chapters the real read marks hold`() =
        readerTest { graph ->
            graph.install(SiteTitle("comic", "Comic One", chaptersOf(5, pages = 2)))
            graph.base.readMarks
                .markRead(series, listOf("c2", "c3"))
                .ok()
            graph.preferences.updateComics { it.copy(chapterNavigation = it.chapterNavigation.copy(skipReadChapters = true)) }
            val reader = graph.reader("comic", "c1")
            reader.awaitComic()
            reader.started()

            reader.send(ReaderEvent.NextChapter)

            reader.awaitComicChapter("c4")
            assertEquals(setOf("c1", "c2", "c3"), graph.readIds())
        }

    @Test
    fun `Hide Read written by the chapter sheet reaches the chapter list of the series page`() =
        readerTest { graph ->
            graph.install(SiteTitle("comic", "Comic One", chaptersOf(4, pages = 2)))
            graph.base.readMarks
                .markRead(series, listOf("c1", "c2"))
                .ok()
            val page = graph.base.series(series)
            val before = page.await("the chapters") { it.chapters.total == 4 && !it.chapters.isLoading }
            assertEquals(listOf("c4", "c3", "c2", "c1"), before.chapters.rows.map { it.id })
            val reader = graph.reader("comic", "c3")
            reader.awaitComic()
            reader.send(ReaderEvent.OpenChapterSheet)
            val sheet = reader.await("the chapter sheet") { it.sheet is ReaderSheet.Chapters }
            assertEquals(false, assertIs<ReaderSheet.Chapters>(sheet.sheet).state.hideRead)

            reader.send(ReaderEvent.SheetHideRead(true))

            assertEquals(
                true,
                graph.chapterList.settings
                    .first { it.hideRead }
                    .hideRead,
            )
            val after = page.await("the read chapters to go") { it.filters.hideRead && it.chapters.rows.size == 2 }
            assertEquals(listOf("c4", "c3"), after.chapters.rows.map { it.id })
            val followed = reader.await("the sheet to follow the store") { (it.sheet as? ReaderSheet.Chapters)?.state?.hideRead == true }
            assertEquals(
                setOf("c3", "c4"),
                assertIs<ReaderSheet.Chapters>(followed.sheet)
                    .state.rows
                    .map { it.chapterId }
                    .toSet(),
            )

            reader.send(ReaderEvent.SheetHideRead(false))
            assertEquals(
                4,
                page
                    .await("the chapters back") { !it.filters.hideRead && it.chapters.rows.size == 4 }
                    .chapters.rows.size,
            )
        }

    @Test
    fun `marking up to a chapter from the sheet reaches the read marks of the series`() =
        readerTest { graph ->
            graph.install(SiteTitle("comic", "Comic One", chaptersOf(4, pages = 2)))
            val reader = graph.reader("comic", "c1")
            reader.awaitComic()
            reader.send(ReaderEvent.OpenChapterSheet)
            reader.await("the chapter sheet") { it.sheet is ReaderSheet.Chapters }

            reader.send(ReaderEvent.MarkReadUpTo("c3"))

            eventually("the marks", timeout = 10.seconds) { graph.readIds() == setOf("c1", "c2", "c3") }
        }
}
