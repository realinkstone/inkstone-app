package moe.boundless.integration.reader

import kotlinx.coroutines.delay
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.tracing.TraceNames
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.series.SeriesDestination
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.integration.eventually
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/**
 * Opening a chapter over the real graph: the series page hands a chapter to the reader, the reader asks the real runtime on real
 * QuickJS for the title, the chapter list and the pages, and the pictures arrive as references the platform decodes at the size it
 * shows. Nothing of the picture passes through Kotlin.
 */
class ReaderOpenFlowTest {
    private val series = SeriesRef(ReaderSource.ID, "comic")
    private val comic = SiteTitle("comic", "Comic One", chaptersOf(4, pages = 3))

    @Test
    fun `a chapter opened from its series page arrives as image references`() =
        readerTest { graph ->
            graph.install(comic)
            val page = graph.base.series(series)
            page.await("the chapters") { it.phase == SeriesPhase.Ready && !it.chapters.isLoading && it.chapters.total > 0 }
            page.send(SeriesEvent.OpenChapter("c2"))
            val asked = page.await("the navigation request") { it.navRequest != null }
            val destination = assertIs<SeriesDestination.OpenChapter>(asked.navRequest?.destination)
            assertEquals(ChapterRef(series, "c2"), destination.chapter)

            val shown = graph.reader(destination.chapter).awaitComic()

            assertEquals(ReaderKind.Comic, shown.kind)
            val chapter = shown.comic
            assertEquals("c2", chapter.chapterId)
            assertEquals(List(3) { "${ReaderSource.CDN}/comic/c2/${it + 1}.jpg" }, chapter.pages.map { it.url })
            assertTrue(chapter.pages.all { it.sourceId == ReaderSource.ID && !it.scrambled })
            assertEquals(
                "https://reader.example/",
                chapter.pages
                    .first()
                    .headers
                    ?.get("Referer"),
            )
            assertNotNull(shown.chapter)
        }

    @Test
    fun `the dock and the title describe the chapter the source listed`() =
        readerTest { graph ->
            graph.install(comic)

            val shown = graph.reader("comic", "c2").awaitComic()

            val title = assertNotNull(shown.title)
            assertEquals("Comic One", title.title)
            assertEquals("Reader Source", title.sourceName)
            assertEquals("${ReaderSource.CDN}/covers/comic.jpg", title.cover?.url)
            assertFalse(title.incognito)
            val chapter = assertNotNull(shown.chapter)
            assertEquals("c2", chapter.id)
            assertEquals(2.0, chapter.number)
            assertEquals(1, chapter.position)
            assertEquals(4, chapter.count)
            assertTrue(chapter.hasPrevious && chapter.hasNext)
        }

    @Test
    fun `a scrambled source flags its references and Cache Ahead leaves them alone`() =
        readerTest { graph ->
            graph.install(SiteTitle("comic", "Comic One", listOf(SiteChapter("c1", 1, pages = 12, scrambled = true))))
            val reader = graph.reader("comic", "c1")

            val shown = reader.awaitComic()
            reader.started()
            reader.strip(offset = 0.0, extent = 20_000.0, decoded = false)
            delay(300.milliseconds)

            assertEquals(12, shown.pageRefs.size)
            assertTrue(shown.pageRefs.all { it.scrambled })
            assertTrue(graph.warmer.warmed.isEmpty(), "a scrambled page leaves nothing on the disk to hit: ${graph.warmer.warmed}")
        }

    @Test
    fun `a plain chapter is warmed ahead of the page on screen and not the page itself`() =
        readerTest { graph ->
            graph.install(SiteTitle("comic", "Comic One", listOf(SiteChapter("c1", 1, pages = 12))))
            val reader = graph.reader("comic", "c1")
            reader.awaitComic()
            reader.started()

            reader.strip(offset = 0.0, extent = 20_000.0, decoded = false, page = 0)

            eventually("the next eight pages to be asked for") { graph.warmer.warmed.size == 8 }
            val urls = (2..9).map { "${ReaderSource.CDN}/comic/c1/$it.jpg" }
            assertEquals(urls.toSet(), graph.warmer.warmed.toSet())
        }

    @Test
    fun `a chapter the source no longer lists says it is missing`() =
        readerTest { graph ->
            graph.install(comic)

            val shown = graph.reader("comic", "c99").await("the missing chapter") { it.phase == ReaderPhase.ChapterMissing }

            assertEquals(ReaderPhase.ChapterMissing, shown.phase)
        }

    @Test
    fun `a source that is not installed says so`() =
        readerTest { graph ->
            graph.install(comic)

            val shown =
                graph.reader(ChapterRef(SeriesRef("gone", "comic"), "c1")).await("the unavailable source") {
                    it.phase == ReaderPhase.SourceUnavailable
                }

            assertEquals(ReaderPhase.SourceUnavailable, shown.phase)
        }

    @Test
    fun `a title the content rules hide cannot be opened by a link and opens once it is shown again`() =
        readerTest { graph ->
            graph.install(SiteTitle("hidden", "Hidden One", chaptersOf(2), age = 16))
            graph.base.contentPreferences.setAction(ContentRating.Mature, ContentAction.Hide)

            val closed = graph.reader("hidden", "c1").await("the blocked reader") { it.phase == ReaderPhase.Blocked }
            assertEquals(ReaderPhase.Blocked, closed.phase)

            graph.base.contentPreferences.setAction(ContentRating.Mature, ContentAction.Blur)
            val open = graph.reader("hidden", "c1").awaitComic()
            assertEquals("hidden", open.title?.series?.mangaId)
        }

    @Test
    fun `a chapter that fails to load says so and Retry loads it once the site is back`() =
        readerTest { graph ->
            val site = graph.install(comic)
            site.chaptersDown = true
            val reader = graph.reader("comic", "c1")

            val failed = reader.await("the failed chapter") { it.phase == ReaderPhase.Ready && it.body is ReaderBody.Failed }
            assertEquals("c1", failed.chapter?.id, "the chapter is known, only its pages are not")
            site.chaptersDown = false
            reader.send(ReaderEvent.Retry)

            assertEquals(3, reader.awaitComic().pageRefs.size)
        }

    @Test
    fun `a source that cannot be reached fails the open and Retry opens it`() =
        readerTest { graph ->
            val site = graph.install(comic)
            site.down = true
            val reader = graph.reader("comic", "c1")

            val failed = reader.await("the failed open") { it.phase == ReaderPhase.Failed }
            assertNotNull(failed.error)
            site.down = false
            reader.send(ReaderEvent.Retry)

            reader.awaitComic()
        }

    @Test
    fun `a chapter with no pages is empty and one that counts down to its release is locked`() =
        readerTest { graph ->
            graph.install(
                SiteTitle(
                    "comic",
                    "Comic One",
                    listOf(
                        SiteChapter("c1", 1, pages = 0),
                        SiteChapter("c2", 2, pages = 0, name = "Chapter 2 (Locked, unlocks in 5h 3m)"),
                    ),
                ),
            )
            val before =
                graph.base.clock
                    .now()
                    .toEpochMilliseconds()

            val empty = graph.reader("comic", "c1").await("the empty chapter") { it.body == ReaderBody.Empty }
            val locked = graph.reader("comic", "c2").await("the locked chapter") { it.body is ReaderBody.Locked }

            assertEquals(ReaderBody.Empty, empty.body)
            val unlockAt = assertIs<ReaderBody.Locked>(locked.body).unlockAtEpochMillis
            val countdown = (5 * 60 + 3) * 60_000L
            assertTrue(unlockAt in before + countdown..before + countdown + 60_000L, "unlocks at $unlockAt, 5h 3m after $before")
        }

    @Test
    fun `a novel title opens the novel reader with its paragraphs`() =
        readerTest { graph ->
            val text = List(6) { "Paragraph $it of the tale." }.joinToString("\n\n")
            graph.install(SiteTitle("tale", "A Tale", listOf(SiteChapter("c1", 1, pages = 0, text = text)), medium = "novel"))

            val shown = graph.reader("tale", "c1").awaitNovel()

            assertEquals(ReaderKind.Novel, shown.kind)
            assertEquals(6, shown.novel.paragraphs.size)
            assertEquals("Paragraph 3 of the tale.", shown.novel.paragraphs[3].trim())
        }

    @Test
    fun `the load span runs from the open to the first page picture and ends once`() =
        readerTest { graph ->
            graph.install(comic)
            val reader = graph.reader("comic", "c1")
            reader.awaitComic()
            eventually("the span to begin") { TraceNames.SCREEN_READER in graph.base.spans.begun }

            assertTrue(TraceNames.SCREEN_READER !in graph.base.spans.ended, "the body being published is not a picture on screen")
            reader.decoded(page = 0)
            eventually("the span to end") { TraceNames.SCREEN_READER in graph.base.spans.ended }
            reader.decoded(page = 1)
            delay(100.milliseconds)

            assertEquals(
                1,
                graph.base.spans.ended
                    .count { it == TraceNames.SCREEN_READER },
            )
        }
}
