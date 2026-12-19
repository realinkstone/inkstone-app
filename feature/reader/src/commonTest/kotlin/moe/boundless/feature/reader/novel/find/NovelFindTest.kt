package moe.boundless.feature.reader.novel.find

import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.core.model.reader.novel.ProseFind
import moe.boundless.core.model.reader.novel.ProseMatch
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.novel.NovelController
import moe.boundless.feature.reader.novel.viewport.NovelBehind
import moe.boundless.feature.reader.novel.viewport.NovelRig
import moe.boundless.feature.reader.novel.viewport.PagedNovel
import moe.boundless.feature.reader.novel.viewport.chapterRef
import moe.boundless.feature.reader.novel.viewport.runNovelTest
import moe.boundless.feature.reader.novel.viewport.storyParagraphs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Find in Chapter through the real holder: the bar, the hits, the steps and the places the viewport is sent to. */
class NovelFindTest {
    private val quick = listOf("The Quick brown fox", "a quick reply, QUICKLY", "nothing here", "one more Quick one")

    private val NovelRig.find: ReaderSheet.Find get() = assertIs<ReaderSheet.Find>(state.sheet)

    private fun NovelRig.search(query: String) {
        send(ReaderEvent.OpenFind)
        send(ReaderEvent.FindQuery(query))
    }

    @Test
    fun `opening Find shows the bar with nothing found`() =
        runNovelTest {
            start()

            send(ReaderEvent.OpenFind)

            assertEquals(ReaderSheet.Find(query = "", matchCount = 0, current = -1), state.sheet)
            assertTrue(text.matches.isEmpty())
            assertEquals(-1, text.currentMatch)
        }

    @Test
    fun `opening it again changes nothing`() =
        runNovelTest {
            start()
            search("word3")
            val before = state

            send(ReaderEvent.OpenFind)

            assertEquals(before.sheet, state.sheet)
        }

    @Test
    fun `a chapter with no text has nothing to search`() =
        runNovelTest(paragraphs = emptyList()) {
            start()

            send(ReaderEvent.OpenFind)

            assertNull(state.sheet)
        }

    @Test
    fun `a query finds every hit ignoring case with offsets into the paragraph`() =
        runNovelTest(paragraphs = quick) {
            start()
            search("quick")

            assertEquals(listOf(ProseMatch(0, 4, 9), ProseMatch(1, 2, 7), ProseMatch(1, 15, 20), ProseMatch(3, 9, 14)), text.matches)
            assertEquals(0, text.currentMatch)
            assertEquals(ReaderSheet.Find(query = "quick", matchCount = 4, current = 0), state.sheet)
        }

    @Test
    fun `an upper case query finds lower case text and the typed query is kept as typed`() =
        runNovelTest(paragraphs = quick) {
            start()
            search("  QUICK ")

            assertEquals(4, text.matches.size)
            assertEquals("  QUICK ", find.query)
        }

    @Test
    fun `hits overlap and never cross a paragraph`() =
        runNovelTest(paragraphs = listOf("aaaa", "She turned away from the", "door and left.")) {
            start()
            search("aa")
            assertEquals(listOf(ProseMatch(0, 0, 2), ProseMatch(0, 1, 3), ProseMatch(0, 2, 4)), text.matches)

            send(ReaderEvent.FindQuery("the door"))
            assertTrue(text.matches.isEmpty())
            send(ReaderEvent.FindQuery("the"))
            assertEquals(1, text.matches.size)
        }

    @Test
    fun `whitespace in the query matches the single spaces on screen`() =
        runNovelTest(paragraphs = listOf("a b c", "x y", "a  b")) {
            start()
            search("  b   c ")
            assertEquals(listOf(ProseMatch(0, 2, 5)), text.matches)

            send(ReaderEvent.FindQuery("a b"))
            assertEquals(listOf(ProseMatch(0, 0, 3)), text.matches)
        }

    @Test
    fun `a letter that changes length when folded keeps the offsets true`() =
        runNovelTest(paragraphs = listOf("İstanbul is old", "ÉCOLE de Paris")) {
            start()
            search("is old")
            val hit = text.matches.single()
            assertEquals("is old", paragraphs[hit.paragraph].substring(hit.start, hit.end))

            send(ReaderEvent.FindQuery("école"))
            val school = text.matches.single()
            assertEquals("ÉCOLE", paragraphs[school.paragraph].substring(school.start, school.end))
        }

    @Test
    fun `an indent in front of the text does not hide it`() =
        runNovelTest(paragraphs = listOf("Hello there, said the old captain.")) {
            start()
            changeNovels { it.copy(firstLineIndent = true) }
            search("hello")

            assertEquals(listOf(ProseMatch(0, 2, 7)), text.matches)
        }

    @Test
    fun `a search stops at two thousand hits`() =
        runNovelTest(paragraphs = listOf("e".repeat(ProseFind.MAX_MATCHES + 500))) {
            start()
            search("e")

            assertEquals(ProseFind.MAX_MATCHES, text.matches.size)
            assertEquals(ProseFind.MAX_MATCHES, find.matchCount)
        }

    @Test
    fun `no match says so and an empty query clears the hits`() =
        runNovelTest(paragraphs = quick) {
            start()
            search("zebra")
            assertEquals(ReaderSheet.Find(query = "zebra", matchCount = 0, current = -1), state.sheet)
            assertNull(text.landing)

            send(ReaderEvent.FindQuery("quick"))
            assertEquals(4, text.matches.size)

            send(ReaderEvent.FindQuery(""))
            assertTrue(text.matches.isEmpty())
            assertEquals(-1, text.currentMatch)
            assertEquals(ReaderSheet.Find(query = "", matchCount = 0, current = -1), state.sheet)

            send(ReaderEvent.FindQuery("quick"))
            send(ReaderEvent.FindQuery("   "))
            assertTrue(text.matches.isEmpty())
        }

    @Test
    fun `the search starts from the paragraph the reader is on and wraps to the first hit`() {
        runNovelTest(paragraphs = quick) {
            start()
            send(
                ReaderEvent.NovelViewport(
                    paragraph = 2,
                    offset = 0,
                    fraction = 0.5,
                    page = -1,
                    pageCount = 0,
                    extent = 900.0,
                    scrollOffset = 450.0,
                ),
            )
            search("quick")

            assertEquals(3, text.currentMatch)
            assertEquals(3, find.current)
        }
        runNovelTest(paragraphs = quick) {
            start()
            send(
                ReaderEvent.NovelViewport(
                    paragraph = 1,
                    offset = 0,
                    fraction = 0.3,
                    page = -1,
                    pageCount = 0,
                    extent = 900.0,
                    scrollOffset = 300.0,
                ),
            )
            search("quick")

            assertEquals(1, text.currentMatch)
        }
        runNovelTest(paragraphs = quick + listOf("tail")) {
            start()
            send(
                ReaderEvent.NovelViewport(
                    paragraph = 4,
                    offset = 0,
                    fraction = 0.9,
                    page = -1,
                    pageCount = 0,
                    extent = 900.0,
                    scrollOffset = 800.0,
                ),
            )
            search("quick")

            assertEquals(0, text.currentMatch, "no hit after the reader's paragraph starts again at the first")
        }
    }

    @Test
    fun `next and previous step through the hits and wrap`() =
        runNovelTest(paragraphs = quick) {
            start()
            search("quick")

            send(ReaderEvent.FindStep(1))
            assertEquals(1, text.currentMatch)
            assertEquals(1, find.current)
            send(ReaderEvent.FindStep(1))
            send(ReaderEvent.FindStep(1))
            assertEquals(3, text.currentMatch)
            send(ReaderEvent.FindStep(1))
            assertEquals(0, text.currentMatch)

            send(ReaderEvent.FindStep(-1))
            assertEquals(3, text.currentMatch)
            assertEquals(4, find.matchCount)
        }

    @Test
    fun `stepping with no hits does nothing`() =
        runNovelTest(paragraphs = quick) {
            start()
            search("zebra")
            val before = state

            send(ReaderEvent.FindStep(1))
            send(ReaderEvent.FindStep(-1))

            assertEquals(before.sheet, state.sheet)
            assertNull(text.landing)
        }

    @Test
    fun `a query and a step send the viewport to the hit`() =
        runNovelTest {
            start()
            search("paragraph number 25.")
            val document = ProseDocument(paragraphs)
            val hit = text.matches.single()
            val landing = assertNotNull(text.landing)
            assertEquals(ProseAnchor(hit.paragraph, hit.start), document.anchorAt(assertNotNull(landing.fraction)))
            assertEquals(25, hit.paragraph)
        }

    @Test
    fun `every step lands on its own hit with a fresh landing`() =
        runNovelTest {
            start()
            search("word3")
            val document = ProseDocument(paragraphs)
            val ids = mutableSetOf<Long>()
            repeat(5) { step ->
                val hit = text.matches[text.currentMatch]
                val landing = assertNotNull(text.landing)
                assertEquals(ProseAnchor(hit.paragraph, hit.start), document.anchorAt(assertNotNull(landing.fraction)), "step $step")
                assertTrue(ids.add(landing.id))
                send(ReaderEvent.FindStep(1))
            }
        }

    @Test
    fun `hits are found in a paged novel and sent to as a place`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 0, pageCount = 12)
            search("paragraph number 14.")

            val hit = text.matches.single()
            val landing = assertNotNull(text.landing)
            assertNull(landing.page)
            assertEquals(ProseAnchor(hit.paragraph, hit.start), ProseDocument(paragraphs).anchorAt(assertNotNull(landing.fraction)))
        }

    @Test
    fun `closing the bar by any way clears the hits`() =
        runNovelTest {
            start()
            search("word3")
            assertEquals(30, text.matches.size)

            send(ReaderEvent.CloseSheet)

            assertTrue(text.matches.isEmpty())
            assertEquals(-1, text.currentMatch)
        }

    @Test
    fun `closing the bar answers false so the sheets close it`() =
        runNovelTest {
            start()
            search("word3")

            val answer = NovelController(host).handle(ReaderEvent.CloseSheet)

            assertFalse(answer)
            assertTrue(text.matches.isEmpty())
        }

    @Test
    fun `a sheet that is not Find closing leaves the hits of nothing alone`() =
        runNovelTest {
            start()
            host.update { it.copy(sheet = ReaderSheet.QuickSettings) }

            // The novel controller is asked directly: the sheets take any sheet away on a close.
            NovelController(host).handle(ReaderEvent.CloseSheet)

            assertTrue(text.matches.isEmpty())
            assertEquals(ReaderSheet.QuickSettings, state.sheet)
        }

    @Test
    fun `another sheet taking the bar's place clears the hits at the next event`() =
        runNovelTest {
            start()
            search("word3")
            assertEquals(30, text.matches.size)

            host.update { it.copy(sheet = ReaderSheet.QuickSettings) }
            scrolled(fraction = 0.2)

            assertTrue(text.matches.isEmpty())
        }

    @Test
    fun `a query or a step with no bar open is ignored`() =
        runNovelTest {
            start()

            send(ReaderEvent.FindQuery("word3"))
            send(ReaderEvent.FindStep(1))

            assertNull(state.sheet)
            assertTrue(text.matches.isEmpty())
            assertNull(text.landing)
        }

    @Test
    fun `an open search follows the reader into the next chapter`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.2)
            search("word3")
            // The reader is on paragraph 6, so the search began at its hit.
            assertEquals(6, text.currentMatch)
            send(ReaderEvent.FindStep(1))
            send(ReaderEvent.FindStep(1))
            assertEquals(8, text.currentMatch)

            send(ReaderEvent.NextChapter)
            settle()
            scrolled(fraction = 0.0)

            assertEquals("c3", chapterId)
            assertEquals(30, text.matches.size)
            assertEquals(0, text.currentMatch)
            assertEquals(ReaderSheet.Find(query = "word3", matchCount = 30, current = 0), state.sheet)
        }

    @Test
    fun `the current hit is kept when the same chapter's text changes`() =
        runNovelTest {
            start()
            search("word3")
            repeat(5) { send(ReaderEvent.FindStep(1)) }
            assertEquals(5, text.currentMatch)

            changeNovels { it.copy(firstLineIndent = true) }
            scrolled(fraction = 0.2)

            assertEquals(30, text.matches.size)
            assertEquals(5, text.currentMatch)
            val hit = text.matches[5]
            assertEquals("word3", paragraphs[hit.paragraph].substring(hit.start, hit.end))
        }

    @Test
    fun `the answer stays with the novel so nothing behind it hears Find`() {
        val spy = NovelBehind()
        runNovelTest(behind = listOf(spy)) {
            start()
            search("word3")
            send(ReaderEvent.FindStep(1))

            assertTrue(spy.seen.isEmpty())
        }
    }

    @Test
    fun `a chapter other than the one on screen is not searched`() =
        runNovelTest(opened = chapterRef("c2")) {
            start()
            search("word3")

            assertEquals(storyParagraphs().size, paragraphs.size)
            assertNotEquals(0, text.matches.size)
        }
}
