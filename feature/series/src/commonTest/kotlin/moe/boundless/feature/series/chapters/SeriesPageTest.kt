package moe.boundless.feature.series.chapters

import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.ChapterChoices
import moe.boundless.core.preferences.ChapterListSettings
import moe.boundless.data.library.ReadState
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.feature.series.SeriesDestination
import moe.boundless.feature.series.SeriesLibraryState
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.library.anchorAt
import moe.boundless.feature.series.library.readState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

// Inkstone has no signed out floor, so a reader who hides mature titles is the strict case here.
private val hideMature = ContentRules(ContentSettings(matureAction = ContentAction.Hide))

private fun readyPage(
    medium: SourceMedium = SourceMedium.Comics,
    rules: ContentRules = ContentRules(signedIn = true),
    settings: ChapterListSettings? = ChapterListSettings(newestFirst = false),
    read: ReadState? = ReadState.None,
): SeriesPage =
    SeriesPage().apply {
        source = testInstalled(id = "src", medium = medium)
        this.rules = rules
        beginFirst()
        settings?.let(::updateSettings)
        read?.let(::updateReadState)
    }

private fun SeriesPage.load(
    details: SourceManga = testManga(),
    chapters: List<SourceChapter> = (1..3).map { ch("c$it", it.toDouble()) },
) {
    chaptersLoaded(chapters)
    detailsLoaded(details)
}

/** The state the page builds, without a view model around it. */
class SeriesPageTest {
    @Test
    fun `a page starts loading and shows nothing`() {
        val state = SeriesPage().toState()

        assertEquals(SeriesPhase.Loading, state.phase)
        assertNull(state.header)
        assertTrue(state.chapters.rows.isEmpty())
    }

    @Test
    fun `a list is handed out again until an input changes`() {
        val page = readyPage().apply { load() }

        val first = page.toState().chapters

        assertSame(first, page.toState().chapters)
        assertEquals(listOf("c1", "c2", "c3"), first.rows.map { it.id })

        page.updateReadState(ReadState(readChapterIds = setOf("c1")))

        val second = page.toState().chapters
        assertNotSame(first, second)
        assertEquals(listOf(true, false, false), second.rows.map { it.isRead })
    }

    @Test
    fun `a change of a flag rebuilds the list state and not its rows`() {
        val page = readyPage().apply { load() }
        val before = page.toState().chapters

        page.fillingDates = true
        val during = page.toState().chapters

        assertTrue(during.isFillingDates)
        assertFalse(before.isFillingDates)
        assertSame(before.rows, during.rows)
    }

    @Test
    fun `the rows wait for the saved switches and the read state`() {
        val page = readyPage(settings = null, read = null).apply { load() }

        assertTrue(page.toState().chapters.isLoading)
        assertTrue(
            page
                .toState()
                .chapters.rows
                .isEmpty(),
        )

        page.updateSettings(ChapterListSettings(newestFirst = false))
        assertTrue(page.toState().chapters.isLoading)

        page.updateReadState(ReadState.None)
        assertFalse(page.toState().chapters.isLoading)
        assertEquals(
            3,
            page
                .toState()
                .chapters.rows.size,
        )
    }

    @Test
    fun `a title that turns out to be a novel rebuilds a list that was built as a comic`() {
        val page = readyPage(medium = SourceMedium.Both, settings = ChapterListSettings(newestFirst = true))
        val source = listOf(ch("c2", 2.0), ch("c3", 3.0), ch("c1", 1.0))

        page.load(details = testManga(medium = SourceMedium.Comics), chapters = source)
        assertEquals(
            listOf("c3", "c2", "c1"),
            page
                .toState()
                .chapters.rows
                .map { it.id },
        )
        assertTrue(page.toState().chapters.canSort)

        page.detailsLoaded(testManga(medium = SourceMedium.Novel))

        assertEquals(
            listOf("c2", "c3", "c1"),
            page
                .toState()
                .chapters.rows
                .map { it.id },
        )
        assertFalse(page.toState().chapters.canSort)
        assertFalse(page.canSort)
    }

    @Test
    fun `a source that is a novel and a title with no medium of its own is a novel`() {
        val page = readyPage(medium = SourceMedium.Novel).apply { load() }

        assertFalse(page.toState().chapters.canSort)
    }

    @Test
    fun `the gate hides a title and shows it again without new details`() {
        val page = readyPage(rules = hideMature).apply { load(testManga(contentRating = ContentRating.Mature)) }

        assertEquals(SeriesPhase.Blocked, page.phase)
        assertNull(page.toState().header)
        assertTrue(
            page
                .toState()
                .chapters.rows
                .isEmpty(),
        )
        assertNull(page.toState().resume)

        page.rules = ContentRules(signedIn = true)
        assertTrue(page.regate())

        assertEquals(SeriesPhase.Ready, page.phase)
        assertTrue(page.toState().header?.coverBlurred == true)
        assertEquals(
            3,
            page
                .toState()
                .chapters.rows.size,
        )
    }

    @Test
    fun `regate does nothing before there are details or once the page failed`() {
        val page = SeriesPage()
        assertFalse(page.regate())

        page.failed(ScreenError("down", ErrorKind.Network))
        assertFalse(page.regate())
        assertEquals(SeriesPhase.Failed, page.phase)
        assertEquals("down", page.toState().error?.message)
    }

    @Test
    fun `the trackable list is built once while its inputs are the same and again when one moves`() {
        val page = readyPage().apply { load() }

        val first = page.toState().trackableChapters
        assertEquals(3, first.size)
        assertSame(first, page.toState().trackableChapters)

        page.updateReadState(readState(read = setOf("c1")))
        val marked = page.toState().trackableChapters
        assertNotSame(first, marked)
        assertTrue(marked.first { it.id == "c1" }.isRead)
        page.chaptersLoaded((1..4).map { ch("c$it", it.toDouble()) })
        assertEquals(4, page.toState().trackableChapters.size)
    }

    @Test
    fun `revealing works once and only on a blurred cover`() {
        val page = readyPage().apply { load(testManga(contentRating = ContentRating.Mature)) }

        assertTrue(page.toState().header?.coverBlurred == true)
        assertTrue(page.reveal())
        assertFalse(page.reveal())
        assertTrue(page.toState().header?.coverBlurred == false)

        val plain = readyPage().apply { load() }
        assertFalse(plain.reveal())
    }

    @Test
    fun `a message and a request clear only by their own id`() {
        val page = SeriesPage()
        page.message = UserMessage(id = 5, text = "Could not refresh", isError = true)
        page.navRequest = NavRequest(7, SeriesDestination.OpenChapter(ChapterRef(SeriesRef("src", "m1"), "c1")))

        assertFalse(page.clearMessage(4))
        assertEquals("Could not refresh", page.message?.text)
        assertTrue(page.clearMessage(5))
        assertNull(page.message)

        assertFalse(page.clearNavRequest(5))
        assertTrue(page.clearNavRequest(7))
        assertNull(page.navRequest)
    }

    @Test
    fun `a search and a group are screen state that clear together`() {
        val page = readyPage()
        page.load(chapters = listOf(ch("a", 1.0, "Alpha"), ch("b", 2.0, "Beta"), ch("c", 3.0, "Beta")))

        assertFalse(page.setScanlator("  "))
        assertTrue(page.setScanlator(" Alpha "))
        assertEquals(
            listOf("a"),
            page
                .toState()
                .chapters.rows
                .map { it.id },
        )
        assertEquals("Alpha", page.toState().filters.scanlator)

        assertTrue(page.setQuery("zzz"))
        assertTrue(
            page
                .toState()
                .chapters.rows
                .isEmpty(),
        )
        assertEquals(3, page.toState().chapters.total)

        assertTrue(page.clearFilters())
        assertFalse(page.clearFilters())
        assertEquals(
            3,
            page
                .toState()
                .chapters.rows.size,
        )
        assertNull(page.toState().filters.scanlator)
        assertEquals("", page.toState().filters.query)
    }

    @Test
    fun `dates merge by id and report whether anything changed`() {
        val page = readyPage().apply { load() }

        assertTrue(page.mergeDates(mapOf("c2" to 50L)))
        assertFalse(page.mergeDates(mapOf("c2" to 50L)))
        assertEquals(
            listOf(null, 50L, null),
            page
                .toState()
                .chapters.rows
                .map { it.timeEpochMillis },
        )
    }

    @Test
    fun `a chapter list that repeats an id keeps the first and counts the kept ones`() {
        val page = readyPage()
        page.chaptersLoaded(listOf(ch("c1", 1.0, name = "First"), ch("c2", 2.0), ch("c1", 3.0, name = "Second")))
        page.detailsLoaded(testManga())

        val chapters = page.toState().chapters
        assertEquals(2, chapters.total)
        assertEquals(listOf("c1", "c2"), chapters.rows.map { it.id })
        assertEquals("First", chapters.rows.first().title)
    }

    @Test
    fun `an unavailable source shows nothing of what was fetched`() {
        val page = readyPage().apply { load() }

        page.showUnavailable()

        val state = page.toState()
        assertEquals(SeriesPhase.SourceUnavailable, state.phase)
        assertNull(state.header)
        assertTrue(state.chapters.rows.isEmpty())
        assertFalse(page.hasDetails)
        assertFalse(page.hasChapters)
    }

    @Test
    fun `a chapter error keeps the rows that were shown`() {
        val page = readyPage().apply { load() }

        page.chaptersFailed(ScreenError("offline", ErrorKind.Network))

        val chapters = page.toState().chapters
        assertEquals(3, chapters.rows.size)
        assertEquals("offline", chapters.error?.message)
        assertTrue(page.hasChaptersError)

        page.beginChapters()
        assertNull(page.toState().chapters.error)
        assertTrue(page.toState().chapters.isLoading)
    }

    // The heart, the list ids and the question

    @Test
    fun `the heart and its busy flag are part of the state`() {
        val page = readyPage().apply { load() }
        assertEquals(SeriesLibraryState(), page.toState().library)

        page.inLibrary = true
        page.libraryBusy = true

        assertEquals(SeriesLibraryState(inLibrary = true, isBusy = true), page.toState().library)
    }

    @Test
    fun `a title is offered to the heart only when the page shows it ready`() {
        val series = SeriesRef("src", "m1")
        assertNull(SeriesPage().entryToSave(series))
        assertNull(readyPage().entryToSave(series))

        val ready = readyPage().apply { load(testManga(title = "Shown")) }
        assertEquals("Shown", ready.entryToSave(series)?.title)
        assertEquals(3, ready.entryToSave(series)?.knownChapterCount)

        val blocked = readyPage(rules = hideMature).apply { load(testManga(contentRating = ContentRating.Mature)) }
        assertEquals(SeriesPhase.Blocked, blocked.phase)
        assertNull(blocked.entryToSave(series))
    }

    @Test
    fun `the total of a title offered to the heart is none until a list is held`() {
        val page = readyPage()
        page.detailsLoaded(testManga())

        assertNull(page.entryToSave(SeriesRef("src", "m1"))?.knownChapterCount)
    }

    @Test
    fun `the ids of the list are the kept chapters in the order the source gave`() {
        val page = readyPage()
        page.chaptersLoaded(listOf(ch("c2", 2.0), ch("c1", 1.0), ch("c2", 3.0)))

        assertEquals(listOf("c2", "c1"), page.chapterIds())
        assertEquals(listOf("c1", "c2"), page.idsThrough("c2"))
        assertNull(page.idsThrough("zzz"))
        assertTrue(SeriesPage().chapterIds().isEmpty())
        assertNull(SeriesPage().idsThrough("c1"))
    }

    @Test
    fun `a novel goes through a chapter by number lower to higher whatever order the source gave`() {
        val page = readyPage(medium = SourceMedium.Novel)
        page.load(chapters = listOf(ch("c2", 2.0), ch("c3", 3.0), ch("c1", 1.0)))

        assertEquals(listOf("c1"), page.idsThrough("c1"))
        assertEquals(listOf("c1", "c2"), page.idsThrough("c2"))
        assertEquals(listOf("c1", "c2", "c3"), page.idsThrough("c3"))
    }

    @Test
    fun `the question exists only for an undecided continue of a ready page`() {
        val page = readyPage(read = readState(at = anchorAt("c2", number = 2.0))).apply { load() }
        assertNull(page.resumeQuestion())

        val lost = readyPage(read = readState(at = anchorAt("gone", label = "Gone"))).apply { load() }
        val question = lost.resumeQuestion()
        assertEquals("Title m1", question?.seriesTitle)
        assertEquals(listOf("c1", "c2", "c3"), question?.choices?.map { it.chapterId })

        val blocked =
            readyPage(rules = hideMature, read = readState(at = anchorAt("gone")))
                .apply { load(testManga(contentRating = ContentRating.Mature)) }
        assertNull(blocked.resumeQuestion())
    }

    @Test
    fun `an open question shows only while the page is ready`() {
        val page =
            readyPage(rules = ContentRules(signedIn = true), read = readState(at = anchorAt("gone"))).apply {
                load(testManga(contentRating = ContentRating.Mature))
            }
        page.chapterChoices = page.resumeQuestion()
        assertNotNull(page.toState().chapterChoices)

        page.rules = hideMature
        assertTrue(page.regate())

        assertNull(page.toState().chapterChoices)
        page.rules = ContentRules(signedIn = true)
        assertTrue(page.regate())
        assertNull(page.toState().chapterChoices)
    }

    @Test
    fun `a first load and an unavailable source drop the question`() {
        val page = readyPage(read = readState(at = anchorAt("gone"))).apply { load() }
        page.chapterChoices = page.resumeQuestion()

        page.showUnavailable()
        assertNull(page.chapterChoices)

        page.chapterChoices = ChapterChoices("T", "L", ambiguous = false, choices = emptyList(), highlightChapterId = null)
        page.beginFirst()
        assertNull(page.chapterChoices)
    }
}
