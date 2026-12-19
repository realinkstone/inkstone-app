package moe.boundless.feature.reader.rules

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.ReadingPosition
import moe.boundless.core.model.reader.CacheAhead
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ReaderBudgets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Chapter steps, the transition thresholds, the opening rules and the page window. */
class ReaderNavigationRulesTest {
    private val buttons = ChapterNavigationSettings()
    private val skipRead = ChapterNavigationSettings(skipReadChapters = true)

    @Test
    fun `a step is the neighbour and counts what it skipped`() {
        assertEquals(ChapterStep.To(3, 0), ChapterNavigator.step(2, 6, true, buttons) { false })
        assertEquals(ChapterStep.To(4, 1), ChapterNavigator.step(2, 6, true, skipRead) { it == 3 })
        assertEquals(ChapterStep.To(0, 1), ChapterNavigator.step(2, 6, false, skipRead) { it == 1 })
    }

    @Test
    fun `stepping off the end says so and a forward step still finishes the chapter`() {
        val forward = ChapterNavigator.step(5, 6, true, buttons) { false } as ChapterStep.End
        val backward = ChapterNavigator.step(0, 6, false, buttons) { false } as ChapterStep.End

        assertTrue(forward.finishesChapter)
        assertEquals("You're all caught up. No newer chapters yet.", forward.message)
        assertFalse(backward.finishesChapter)
        assertEquals("This is the first chapter.", backward.message)
    }

    @Test
    fun `the skipped toast is singular for one chapter`() {
        assertNull(ChapterNavigator.skippedMessage(0))
        assertEquals("Skipped 1 read chapter", ChapterNavigator.skippedMessage(1))
        assertEquals("Skipped 3 read chapters", ChapterNavigator.skippedMessage(3))
    }

    @Test
    fun `only the next chapter or a forward skip counts as finishing the one left`() {
        assertTrue(ChapterNavigator.stepsForward(2, 3, 0))
        assertTrue(ChapterNavigator.stepsForward(2, 5, 2))
        assertFalse(ChapterNavigator.stepsForward(2, 5, 0))
        assertFalse(ChapterNavigator.stepsForward(2, 1, 0))
    }

    @Test
    fun `the true bottom is within forty of the extent and a strip that fits is always there`() {
        assertTrue(ChapterTransitions.atTrueBottom(1000.0, 960.0))
        assertFalse(ChapterTransitions.atTrueBottom(1000.0, 959.0))
        assertTrue(ChapterTransitions.atTrueBottom(0.0, 0.0))
    }

    @Test
    fun `auto advance needs the bottom the decoded last page a next chapter and fires once`() {
        assertTrue(ChapterTransitions.shouldAutoAdvance(false, 1000.0, 980.0, lastPageDecoded = true, hasNext = true))
        assertFalse(ChapterTransitions.shouldAutoAdvance(true, 1000.0, 980.0, true, true))
        assertFalse(ChapterTransitions.shouldAutoAdvance(false, 1000.0, 980.0, lastPageDecoded = false, hasNext = true))
        assertFalse(ChapterTransitions.shouldAutoAdvance(false, 1000.0, 980.0, true, hasNext = false))
        assertFalse(ChapterTransitions.shouldAutoAdvance(false, 1000.0, 500.0, true, true))
    }

    @Test
    fun `the last chapter finishes at its true bottom once its pages are in`() {
        assertTrue(ChapterTransitions.shouldFinishLastChapter(false, true, true, true, 1000.0, 990.0))
        assertFalse(ChapterTransitions.shouldFinishLastChapter(false, false, true, true, 1000.0, 990.0))
        assertFalse(ChapterTransitions.shouldFinishLastChapter(false, true, false, true, 0.0, 0.0))
        assertFalse(ChapterTransitions.shouldFinishLastChapter(true, true, true, true, 1000.0, 990.0))
    }

    @Test
    fun `infinite scroll loads ahead by a fifth of the extent and never less than eight hundred`() {
        assertTrue(ChapterTransitions.shouldLoadNextStripChapter(10_000.0, 8_100.0))
        assertFalse(ChapterTransitions.shouldLoadNextStripChapter(10_000.0, 7_900.0))
        assertTrue(ChapterTransitions.shouldLoadNextStripChapter(3_000.0, 2_300.0))
        assertFalse(ChapterTransitions.shouldLoadNextStripChapter(3_000.0, 2_100.0))
        assertTrue(ChapterTransitions.shouldLoadNextStripChapter(0.0, 0.0))
    }

    @Test
    fun `the next chapter is prefetched from eighty percent once and only when preloading is on`() {
        assertTrue(ChapterTransitions.shouldPrefetchNext(0.8, buttons, alreadyRequested = false, hasNext = true))
        assertFalse(ChapterTransitions.shouldPrefetchNext(0.79, buttons, false, true))
        assertFalse(ChapterTransitions.shouldPrefetchNext(0.9, buttons, alreadyRequested = true, hasNext = true))
        assertFalse(ChapterTransitions.shouldPrefetchNext(0.9, buttons.copy(preloadNextChapter = false), false, true))
        assertFalse(ChapterTransitions.shouldPrefetchNext(0.9, buttons, false, hasNext = false))
    }

    @Test
    fun `the novel reader looks ahead two pages from the end and infinite scroll ignores the toggle`() {
        val off = buttons.copy(preloadNextChapter = false)
        assertTrue(
            ChapterTransitions.shouldPrefetchNovel(
                buttons,
                paged = true,
                page = 8.0,
                pageCount = 10,
                scrollProgress = 0.0,
                alreadyRequested = false,
                hasNext = true,
            ),
        )
        assertFalse(ChapterTransitions.shouldPrefetchNovel(buttons, true, 7.0, 10, 0.0, false, true))
        assertTrue(
            ChapterTransitions.shouldPrefetchNovel(
                buttons,
                paged = false,
                page = 0.0,
                pageCount = 0,
                scrollProgress = 0.85,
                alreadyRequested = false,
                hasNext = true,
            ),
        )
        assertFalse(ChapterTransitions.shouldPrefetchNovel(off, false, 0.0, 0, 0.99, false, true))
        assertTrue(
            ChapterTransitions.shouldPrefetchNovel(off.copy(mode = ChapterNavigationMode.InfiniteScroll), false, 0.0, 0, 0.99, false, true),
        )
    }

    @Test
    fun `the novel edge pull is light only going forward in a mode that advances by itself`() {
        val auto = ChapterNavigationSettings(mode = ChapterNavigationMode.AutoAdvance)

        assertEquals(24.0, ChapterTransitions.novelEdgeThreshold(auto, forward = true))
        assertEquals(70.0, ChapterTransitions.novelEdgeThreshold(auto, forward = false))
        assertEquals(70.0, ChapterTransitions.novelEdgeThreshold(buttons, forward = true))
    }

    @Test
    fun `a stitched chapter counts as read only when it was shown and its last page decoded`() {
        assertTrue(ChapterTransitions.countsAsRead(everShown = true, lastPageDecoded = true))
        assertFalse(ChapterTransitions.countsAsRead(everShown = false, lastPageDecoded = true))
        assertFalse(ChapterTransitions.countsAsRead(everShown = true, lastPageDecoded = false))
    }

    @Test
    fun `a novel title opens the novel reader and everything else the comic reader`() {
        assertEquals(ReaderKind.Novel, ReaderOpening.kindOf(SourceMedium.Novel, SourceMedium.Comics))
        assertEquals(ReaderKind.Novel, ReaderOpening.kindOf(null, SourceMedium.Novel))
        assertEquals(ReaderKind.Comic, ReaderOpening.kindOf(SourceMedium.Comics, SourceMedium.Novel))
        assertEquals(ReaderKind.Comic, ReaderOpening.kindOf(null, SourceMedium.Both))
        assertEquals(ReaderKind.Comic, ReaderOpening.kindOf(null, null))
    }

    @Test
    fun `a chapter never opened starts at the top and a finished one starts again`() {
        assertEquals(StartPosition(0.0, false), ReaderOpening.landing(null, markedRead = false))
        assertEquals(StartPosition(0.0, false), ReaderOpening.landing(ReadingPosition(0.99, 0), markedRead = false))
        assertEquals(StartPosition(0.0, false), ReaderOpening.landing(ReadingPosition(0.01, 0), markedRead = true))
    }

    @Test
    fun `a chapter in progress resumes where the reader stopped`() {
        assertEquals(StartPosition(0.45, true), ReaderOpening.landing(ReadingPosition(0.45, 1000), markedRead = false))
        assertEquals(StartPosition(0.45, true), ReaderOpening.landing(ReadingPosition(0.45, 1000), markedRead = true))
        assertEquals(StartPosition(0.0, false), ReaderOpening.landing(ReadingPosition(0.0, 5000), markedRead = false))
    }

    private fun chapter(
        id: String,
        number: Double,
    ) = SourceChapter(id, "Chapter $number", number, null, null, null)

    @Test
    fun `a missing chapter id falls back to the chapter with the same number`() {
        val chapters = listOf(chapter("a", 1.0), chapter("b", 2.0), chapter("c", 3.0))

        assertEquals(1, ReaderOpening.indexOf(chapters, "b"))
        assertEquals(2, ReaderOpening.indexOf(chapters, "gone", number = 3.0))
        assertNull(ReaderOpening.indexOf(chapters, "gone"))
        assertNull(ReaderOpening.indexOf(emptyList(), "a"))
    }

    @Test
    fun `cache ahead warms the next pages and stops at the last`() {
        val standard = ReaderBudgets.Standard

        assertEquals(6..13, PageWindow.warmAhead(5, 100, CacheAhead.Standard, standard))
        assertEquals(6..8, PageWindow.warmAhead(5, 9, CacheAhead.Generous, standard))
        assertTrue(PageWindow.warmAhead(99, 100, CacheAhead.Standard, standard).isEmpty())
        assertEquals(1..99, PageWindow.warmAhead(0, 100, CacheAhead.WholeChapter, standard))
    }

    @Test
    fun `the light tier caps cache ahead at twelve`() {
        assertEquals(1..12, PageWindow.warmAhead(0, 100, CacheAhead.WholeChapter, ReaderBudgets.Light))
    }

    @Test
    fun `the aspect peek reads two behind and as far ahead as cache ahead allows`() {
        val peek = PageWindow.aspectPeek(5, 100, CacheAhead.Minimal, ReaderBudgets.Standard)
        assertEquals(3, peek.first)
        assertEquals(8, peek.last)
        assertEquals(0, PageWindow.aspectPeek(0, 100, CacheAhead.Minimal, ReaderBudgets.Standard).first)
    }

    @Test
    fun `a scrambled page is never warmed and a plain one is`() {
        assertTrue(PageWindow.canWarm(ImageRef("https://cdn.example.com/p1.jpg", "src")))
        assertFalse(PageWindow.canWarm(ImageRef("https://cdn.example.com/p1.jpg", "src", scrambled = true)))
    }

    @Test
    fun `a paged comic lands on the cell its saved share stands for`() {
        assertEquals(
            LandingPlace(page = 2, fraction = null),
            ReaderOpening.landingPlace(ReaderKind.Comic, pagedComic = true, pageCount = 4, fraction = 0.5),
        )
        assertEquals(
            LandingPlace(page = 9, fraction = null),
            ReaderOpening.landingPlace(ReaderKind.Comic, pagedComic = true, pageCount = 10, fraction = 1.0),
        )
    }

    @Test
    fun `a strip and a novel land on the share itself`() {
        assertEquals(
            LandingPlace(page = null, fraction = 0.4),
            ReaderOpening.landingPlace(ReaderKind.Comic, pagedComic = false, pageCount = 40, fraction = 0.4),
        )
        assertEquals(
            LandingPlace(page = null, fraction = 0.4),
            ReaderOpening.landingPlace(ReaderKind.Novel, pagedComic = true, pageCount = 0, fraction = 0.4),
        )
    }

    @Test
    fun `nothing to restore lands nowhere`() {
        assertNull(ReaderOpening.landingPlace(ReaderKind.Comic, pagedComic = true, pageCount = 4, fraction = 0.0))
        assertNull(ReaderOpening.landingPlace(ReaderKind.Comic, pagedComic = false, pageCount = 4, fraction = 0.0))
    }
}
