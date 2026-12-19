package moe.boundless.feature.reader

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.toScreenError
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.HideSensitivity
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testHistoryRecord
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.platform.DownloadedPages
import moe.boundless.feature.reader.platform.ReaderSeams
import moe.boundless.feature.reader.rules.ReaderKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Opening a chapter into state: the phases, the body, the landing, the chrome and the settings in force. */
class ReaderViewModelTest {
    @Test
    fun `a comic chapter opens into its pages with the neighbours known`() =
        runReaderTest {
            settle()
            val state = state

            assertEquals(ReaderPhase.Ready, state.phase)
            assertEquals(ReaderKind.Comic, state.kind)
            assertEquals("Title m1", state.title?.title)
            assertEquals(SRC, state.title?.sourceName)
            val chapter = assertNotNull(state.chapter)
            assertEquals("c2", chapter.id)
            assertEquals("Chapter 2", chapter.label)
            assertEquals(1, chapter.position)
            assertEquals(5, chapter.count)
            assertTrue(chapter.hasPrevious && chapter.hasNext)
            assertEquals("Chapter 3", chapter.nextLabel)
            assertEquals("Chapter 1", chapter.previousLabel)

            val book = assertIs<ReaderBody.Comic>(state.body).book
            val pages = book.chapters.single().pages
            assertEquals(3, pages.size)
            assertEquals(SRC, pages[0].sourceId)
            assertEquals("https://cdn.example.com/p1.jpg", pages[1].url)
            assertTrue(pages[0].headers === pages[2].headers)
            assertNull(book.landing)
        }

    @Test
    fun `the last chapter ends the series and has no next label`() =
        runReaderTest(
            opened =
                moe.boundless.core.model
                    .ChapterRef(SERIES, "c5"),
        ) {
            settle()
            val chapter = assertNotNull(state.chapter)
            val comic = assertIs<ReaderBody.Comic>(state.body).book.chapters.single()

            assertEquals(false, chapter.hasNext)
            assertEquals(true, comic.endsSeries)
            assertNull(comic.nextLabel)
        }

    @Test
    fun `a novel chapter opens into paragraphs and indents them when asked`() =
        runReaderTest(
            details = testManga(MANGA, medium = SourceMedium.Novel),
            settings = ReaderSettings(novels = NovelReaderSettings(firstLineIndent = true)),
            configure = {
                pagesHandler = { _, _, _ -> Outcome.Success(ChapterContent(emptyList(), null, "He walked home, slowly.\n\nShe waited.")) }
            },
        ) {
            settle()
            val text = assertIs<ReaderBody.Novel>(state.body).text

            assertEquals(ReaderKind.Novel, state.kind)
            assertEquals(listOf("  He walked home, slowly.", "  She waited."), text.paragraphs)
            assertEquals("c2", text.chapterId)
        }

    @Test
    fun `a novel carries the names of its neighbours for the pull hint`() =
        runReaderTest(
            details = testManga(MANGA, medium = SourceMedium.Novel),
            configure = {
                pagesHandler = { _, _, _ -> Outcome.Success(ChapterContent(emptyList(), null, "He walked home, slowly.")) }
            },
        ) {
            settle()
            val text = assertIs<ReaderBody.Novel>(state.body).text

            assertEquals("Chapter 3", text.nextLabel)
            assertEquals("Chapter 1", text.previousLabel)
        }

    @Test
    fun `a chapter in progress lands where the reader stopped until the view says it has`() =
        runReaderTest {
            history.seed(testHistoryRecord(MANGA, SRC, "c2", progress = 0.4))
            settle()
            val landing = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)

            assertEquals(0.4, landing.fraction)
            assertEquals("c2", landing.chapterId)

            send(ReaderEvent.LandingHandled(landing.id))
            settle()
            assertNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
        }

    @Test
    fun `a paged comic lands on the cell its saved share stands for and a strip on the share`() {
        val paged = ReaderSettings(comics = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr))
        runReaderTest(
            settings = paged,
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(4)) } },
        ) {
            history.seed(testHistoryRecord(MANGA, SRC, "c2", progress = 0.5))
            settle()
            val landing = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)

            assertEquals(2, landing.page)
            assertNull(landing.fraction)
        }
        runReaderTest(configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(4)) } }) {
            history.seed(testHistoryRecord(MANGA, SRC, "c2", progress = 0.5))
            settle()
            val landing = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)

            assertNull(landing.page)
            assertEquals(0.5, landing.fraction)
        }
    }

    @Test
    fun `a chapter with no pages is empty and a locked one counts down`() {
        runReaderTest(configure = { pagesHandler = { _, _, _ -> Outcome.Success(ChapterContent(emptyList(), null, null)) } }) {
            settle()

            assertEquals(ReaderBody.Empty, state.body)
        }
        runReaderTest(
            chapters = listOf(testChapter("c1", "Chapter 1", 1.0), testChapter("c2", "Chapter 2 (Locked, unlocks in 5h 3m)", 2.0)),
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(ChapterContent(emptyList(), null, null)) } },
        ) {
            settle()
            val locked = assertIs<ReaderBody.Locked>(state.body)

            assertEquals(clock.now().toEpochMilliseconds() + (5 * 60 + 3) * 60 * 1000L, locked.unlockAtEpochMillis)
        }
    }

    @Test
    fun `a chapter that fails to load keeps the reader open with a retry`() =
        runReaderTest(configure = { pagesHandler = { _, _, _ -> Outcome.Failure(FAILURE) } }) {
            settle()

            assertEquals(ReaderPhase.Ready, state.phase)
            assertEquals("No connection.", assertIs<ReaderBody.Failed>(state.body).error.message)
        }

    @Test
    fun `a title that cannot be fetched fails and retry opens it`() =
        runReaderTest(configure = { detailsHandler = { Outcome.Failure(FAILURE) } }) {
            settle()
            assertEquals(ReaderPhase.Failed, state.phase)
            assertEquals("No connection.", state.error?.message)

            client.detailsHandler = { Outcome.Success(testManga(MANGA)) }
            client.pagesHandler = { _, _, _ -> Outcome.Success(comicPages()) }
            send(ReaderEvent.Retry)
            settle()

            assertEquals(ReaderPhase.Ready, state.phase)
            assertNull(state.error)
        }

    @Test
    fun `a hidden title a missing source and a missing chapter each get their phase`() {
        runReaderTest(details = testManga(MANGA, contentRating = ContentRating.Restricted)) {
            settle()
            assertEquals(ReaderPhase.Blocked, state.phase)
        }
        runReaderTest(source = testInstalled(SRC, enabled = false)) {
            settle()
            assertEquals(ReaderPhase.SourceUnavailable, state.phase)
        }
        runReaderTest(
            opened =
                moe.boundless.core.model
                    .ChapterRef(SERIES, "gone"),
        ) {
            settle()
            assertEquals(ReaderPhase.ChapterMissing, state.phase)
        }
    }

    @Test
    fun `closing asks the shell to close and the request clears when handled`() =
        runReaderTest {
            settle()
            send(ReaderEvent.Close)
            settle()
            val request = assertNotNull(state.navRequest)

            assertEquals(ReaderDestination.Close, request.destination)

            send(ReaderEvent.NavHandled(request.id))
            settle()
            assertNull(state.navRequest)
        }

    @Test
    fun `a missing chapter can open the series page of the title`() =
        runReaderTest(opened = ChapterRef(SERIES, "gone")) {
            settle()
            assertEquals(ReaderPhase.ChapterMissing, state.phase)

            send(ReaderEvent.OpenSeries)
            settle()
            val request = assertNotNull(state.navRequest)

            assertEquals(ReaderDestination.OpenSeries(SERIES), request.destination)

            send(ReaderEvent.NavHandled(request.id))
            settle()
            assertNull(state.navRequest)
        }

    @Test
    fun `leaving for the series page writes what is pending first as closing does`() {
        lateinit var recorder: RecordingController
        runReaderTest(
            controllers = { host ->
                recorder = RecordingController(host)
                listOf(recorder)
            },
        ) {
            settle()
            send(ReaderEvent.OpenSeries)
            settle()

            assertEquals(1, recorder.closing)
            assertEquals(ReaderDestination.OpenSeries(SERIES), state.navRequest?.destination)

            send(ReaderEvent.Close)
            settle()

            assertEquals(2, recorder.closing)
            assertEquals(ReaderDestination.Close, state.navRequest?.destination)
        }
    }

    @Test
    fun `the series page request is the holder's own and never reaches the controllers`() {
        lateinit var spy: RecordingController
        runReaderTest(
            controllers = { host ->
                spy = RecordingController(host) { true }
                listOf(spy)
            },
        ) {
            settle()
            send(ReaderEvent.OpenSeries)
            settle()

            assertEquals(emptyList(), spy.seen)
        }
    }

    @Test
    fun `the chrome toggles on a tap and hides itself after the delay of its sensitivity`() =
        runReaderTest {
            settle()
            assertTrue(state.chrome.visible)

            send(ReaderEvent.ToggleChrome)
            settle()
            assertEquals(false, state.chrome.visible)

            send(ReaderEvent.ToggleChrome)
            settle()
            assertTrue(state.chrome.visible)
            advance(29_000)
            assertTrue(state.chrome.visible)
            advance(1_500)
            assertEquals(false, state.chrome.visible)
        }

    @Test
    fun `a controller toggles the controls and restarts their countdown through the host`() {
        lateinit var recorder: RecordingController
        runReaderTest(
            controllers = { host ->
                recorder = RecordingController(host)
                listOf(recorder)
            },
        ) {
            settle()
            assertTrue(state.chrome.visible)

            recorder.host.chrome.toggle()
            assertEquals(false, state.chrome.visible)

            recorder.host.chrome.toggle()
            advance(20_000)
            recorder.host.chrome.activity()
            advance(20_000)
            assertTrue(state.chrome.visible)
            advance(11_000)
            assertEquals(false, state.chrome.visible)
        }
    }

    @Test
    fun `activity restarts the countdown and a sheet holds it`() =
        runReaderTest {
            settle()
            advance(20_000)
            send(ReaderEvent.ChromeActivity)
            advance(20_000)
            assertTrue(state.chrome.visible)

            send(ReaderEvent.HoldChrome(true))
            advance(120_000)
            assertTrue(state.chrome.visible)

            send(ReaderEvent.HoldChrome(false))
            advance(31_000)
            assertEquals(false, state.chrome.visible)
        }

    @Test
    fun `the lowest sensitivity never hides the chrome`() =
        runReaderTest(settings = ReaderSettings(comics = ComicReaderSettings(menuHideSensitivity = HideSensitivity.Lowest))) {
            settle()
            advance(600_000)

            assertTrue(state.chrome.visible)
        }

    @Test
    fun `a changed setting reaches the state and a source override applies to this title`() =
        runReaderTest {
            settle()
            assertEquals(ComicReadingMode.LongStrip, state.comicSettings.readingMode)

            preferences.update { it.withReadingModeOverride(SRC, ComicReadingMode.PagedRtl) }
            settle()
            assertEquals(ComicReadingMode.PagedRtl, state.comicSettings.readingMode)

            preferences.update { it.copy(novels = it.novels.copy(fontSize = 130.0)) }
            settle()
            assertEquals(130.0, state.novelSettings.fontSize)
        }

    @Test
    fun `the incognito banner follows the session switch and the source's own switch`() {
        runReaderTest {
            settle()
            assertEquals(false, state.title?.incognito)

            incognito.set(true)
            settle()
            assertEquals(true, state.title?.incognito)
        }
        runReaderTest(source = testInstalled(SRC).copy(alwaysIncognito = true)) {
            settle()
            assertEquals(true, state.title?.incognito)
        }
    }

    @Test
    fun `the banner stays up when the session switch goes off on a source that is always incognito`() =
        runReaderTest(source = testInstalled(SRC).copy(alwaysIncognito = true)) {
            settle()
            incognito.set(true)
            settle()
            incognito.set(false)
            settle()

            assertEquals(true, state.title?.incognito)
        }

    @Test
    fun `the banner drops when the session switch goes off on an ordinary source`() =
        runReaderTest {
            settle()
            incognito.set(true)
            settle()
            incognito.set(false)
            settle()

            assertEquals(false, state.title?.incognito)
        }

    @Test
    fun `a signed in reader opens a mature title`() =
        runReaderTest(details = testManga(MANGA, contentRating = ContentRating.Mature), rules = ContentRules(signedIn = true)) {
            settle()

            assertEquals(ReaderPhase.Ready, state.phase)
        }

    @Test
    fun `retry after stepping reloads the chapter on screen`() {
        lateinit var stepper: RecordingController
        runReaderTest(
            controllers = { host ->
                // The session controller of the later task answers Retry by reloading the open chapter; this one records it.
                stepper = RecordingController(host) { it == ReaderEvent.Retry }
                listOf(stepper)
            },
        ) {
            settle()
            // The reader stepped from c2 to c3 and the pages of c3 failed; the controls were hidden by a tap.
            stepper.host.update {
                it.copy(chapter = it.chapter?.copy(id = "c3", position = 2), body = ReaderBody.Failed(FAILURE.toScreenError()))
            }
            send(ReaderEvent.ToggleChrome)
            settle()
            val detailsBefore = client.detailsCalls.size

            send(ReaderEvent.Retry)
            settle()

            assertEquals(listOf<ReaderEvent>(ReaderEvent.Retry), stepper.seen)
            assertEquals(ReaderPhase.Ready, state.phase)
            assertEquals("c3", state.chapter?.id)
            assertEquals(false, state.chrome.visible)
            assertEquals(detailsBefore, client.detailsCalls.size)
        }
    }

    @Test
    fun `a retry before the reader opened never reaches the controllers`() {
        lateinit var spy: RecordingController
        runReaderTest(
            configure = { detailsHandler = { Outcome.Failure(FAILURE) } },
            controllers = { host ->
                spy = RecordingController(host) { true }
                listOf(spy)
            },
        ) {
            settle()
            assertEquals(ReaderPhase.Failed, state.phase)

            send(ReaderEvent.Retry)
            settle()

            assertEquals(emptyList(), spy.seen)
            assertEquals(2, client.detailsCalls.size)
        }
    }

    @Test
    fun `the controllers hear that the chapter opened before its pages arrive`() {
        val gate = CompletableDeferred<Unit>()
        lateinit var recorder: RecordingController
        runReaderTest(
            configure = {
                pagesHandler = { _, _, _ ->
                    gate.await()
                    Outcome.Success(comicPages())
                }
            },
            controllers = { host ->
                recorder = RecordingController(host)
                listOf(recorder)
            },
        ) {
            settle()

            assertEquals(1, recorder.opened)
            assertEquals(ReaderBody.Loading, recorder.bodyWhenOpened)
            assertEquals(ReaderPhase.Ready, state.phase)

            gate.complete(Unit)
            settle()
            assertIs<ReaderBody.Comic>(state.body)
            assertEquals(1, recorder.opened)
        }
    }

    @Test
    fun `a setting changed while the first chapter loads reaches the state at once`() {
        val gate = CompletableDeferred<Unit>()
        runReaderTest(
            configure = {
                pagesHandler = { _, _, _ ->
                    gate.await()
                    Outcome.Success(comicPages())
                }
            },
        ) {
            settle()
            assertEquals(ReaderBody.Loading, state.body)

            preferences.update { it.copy(novels = it.novels.copy(fontSize = 130.0)) }
            settle()

            assertEquals(130.0, state.novelSettings.fontSize)
            assertEquals(ReaderBody.Loading, state.body)
        }
    }

    @Test
    fun `the screen starting and stopping and a sheet closing reach every controller`() {
        lateinit var first: RecordingController
        lateinit var second: RecordingController
        runReaderTest(
            controllers = { host ->
                first = RecordingController(host) { true }
                second = RecordingController(host) { true }
                listOf(first, second)
            },
        ) {
            settle()
            send(ReaderEvent.ScreenStarted)
            send(ReaderEvent.ScreenStopped)
            send(ReaderEvent.CloseSheet)
            send(ReaderEvent.NextChapter)
            settle()

            val everyone = listOf(ReaderEvent.ScreenStarted, ReaderEvent.ScreenStopped, ReaderEvent.CloseSheet)
            assertEquals(everyone, second.seen)
            assertEquals(everyone + ReaderEvent.NextChapter, first.seen)
        }
    }

    @Test
    fun `a landing the view placed releases the held position`() {
        lateinit var recorder: RecordingController
        runReaderTest(
            controllers = { host ->
                recorder = RecordingController(host)
                listOf(recorder)
            },
        ) {
            history.seed(testHistoryRecord(MANGA, SRC, "c2", progress = 0.4))
            settle()
            val landing = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
            assertEquals(0, recorder.progress.landed)

            send(ReaderEvent.LandingHandled(landing.id))
            settle()

            assertEquals(1, recorder.progress.landed)
        }
    }

    @Test
    fun `a downloaded chapter is read from its files and the source is not asked`() =
        runReaderTest {
            seams =
                ReaderSeams(
                    downloads =
                        DownloadedPages { chapter ->
                            if (chapter ==
                                ChapterRef(SERIES, "c2")
                            ) {
                                ChapterContent(listOf("file:///d/c2/1.jpg", "file:///d/c2/2.jpg"), null, null)
                            } else {
                                null
                            }
                        },
                )
            settle()

            val pages =
                assertIs<ReaderBody.Comic>(state.body)
                    .book.chapters
                    .single()
                    .pages
            assertEquals(listOf("file:///d/c2/1.jpg", "file:///d/c2/2.jpg"), pages.map { it.url })
            assertEquals(emptyList(), client.pagesCalls)
        }

    @Test
    fun `a chapter with no download falls back to the source`() =
        runReaderTest {
            seams = ReaderSeams(downloads = DownloadedPages { null })
            settle()

            assertEquals(
                3,
                assertIs<ReaderBody.Comic>(state.body)
                    .book.chapters
                    .single()
                    .pages.size,
            )
            assertEquals(listOf("m1/c2"), client.pagesCalls)
        }
}
