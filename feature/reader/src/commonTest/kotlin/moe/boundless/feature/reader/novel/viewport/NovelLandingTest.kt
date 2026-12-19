package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.TapZones
import moe.boundless.data.testing.testHistoryRecord
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.rules.ReaderKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Where the viewport is put: the resume position once, and the place kept through a reflow. */
class NovelLandingTest {
    @Test
    fun `the first landing carries the saved share of the chapter`() =
        runNovelTest(configure = { history.seed(testHistoryRecord(MANGA, SRC, "c2", progress = 0.4, isNovel = true)) }) {
            start()

            val landing = assertNotNull(text.landing)
            assertEquals("c2", landing.chapterId)
            assertEquals(0.4, landing.fraction)
            assertNull(landing.page)
        }

    @Test
    fun `a chapter never opened lands nowhere`() =
        runNovelTest {
            start()

            assertNull(text.landing)
        }

    @Test
    fun `the landing is placed once and reports do not bring it back`() =
        runNovelTest(configure = { history.seed(testHistoryRecord(MANGA, SRC, "c2", progress = 0.4, isNovel = true)) }) {
            start()
            land()
            assertNull(text.landing)

            scrolled(fraction = 0.4)
            scrolled(fraction = 0.45)

            assertNull(text.landing)
        }

    @Test
    fun `a font step puts the viewport back at the place the renderer reported`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.35)

            send(ReaderEvent.StepFontSize(increase = true))

            assertEquals(110.0, stored.fontSize)
            val landing = assertNotNull(text.landing)
            assertEquals(0.35, landing.fraction)
            assertEquals("c2", landing.chapterId)
        }

    @Test
    fun `each reflow lands again with a fresh id`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.35)
            send(ReaderEvent.StepFontSize(increase = true))
            val first = assertNotNull(text.landing)
            land()
            assertNull(text.landing)

            send(ReaderEvent.StepFontSize(increase = true))

            val second = assertNotNull(text.landing)
            assertNotEquals(first.id, second.id)
            assertEquals(0.35, second.fraction)
        }

    @Test
    fun `a reflow before the renderer has reported lands nowhere`() =
        runNovelTest {
            start()

            send(ReaderEvent.StepFontSize(increase = true))

            assertNull(text.landing)
        }

    @Test
    fun `a reflow leaves a landing the renderer has not placed yet`() =
        runNovelTest(configure = { history.seed(testHistoryRecord(MANGA, SRC, "c2", progress = 0.4, isNovel = true)) }) {
            start()
            val resume = assertNotNull(text.landing)
            scrolled(fraction = 0.0)

            send(ReaderEvent.StepFontSize(increase = true))

            assertEquals(resume, text.landing)
        }

    @Test
    fun `a setting that does not move the lines lands nowhere`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.35)

            changeNovels { it.copy(tapZones = TapZones.Edges, autoScrollSpeed = 50.0, einkMode = true) }

            assertNull(text.landing)
        }

    @Test
    fun `every setting that moves the lines lands again`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.35)
            val changes: List<(NovelReaderSettings) -> NovelReaderSettings> =
                listOf(
                    { it.copy(font = NovelFont.Serif) },
                    { it.copy(lineSpacing = 1.4) },
                    { it.copy(paragraphSpacing = 20.0) },
                    { it.copy(margins = 120.0) },
                    { it.copy(marginsVertical = 80.0) },
                    { it.copy(justify = true) },
                    { it.copy(dualPage = false) },
                    { it.copy(fullScreen = false) },
                )
            val ids = mutableSetOf<Long>()
            for (change in changes) {
                changeNovels(change)
                val landing = assertNotNull(text.landing)
                assertEquals(0.35, landing.fraction)
                assertTrue(ids.add(landing.id), "a fresh id for every reflow")
                land()
            }
        }

    @Test
    fun `switching to Paged lands at the place and the next report starts afresh`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.6)

            send(ReaderEvent.ToggleNovelLayout)

            assertEquals(NovelReadingMode.PagedLtr, stored.readingMode)
            assertEquals(0.6, assertNotNull(text.landing).fraction)
            // The scrolling report means nothing to a pager: a key waits for the pager's own.
            key(ReaderKey.PageDown)
            assertNull(command)

            paged(page = 5, pageCount = 10, fraction = 0.6)
            key(ReaderKey.PageDown)
            assertNotNull(command)
        }

    @Test
    fun `switching back to Scroll lands at the place of the page`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 4, pageCount = 10, fraction = 0.42)

            send(ReaderEvent.ToggleNovelLayout)

            assertEquals(NovelReadingMode.Scroll, stored.readingMode)
            assertEquals(0.42, assertNotNull(text.landing).fraction)
        }

    @Test
    fun `First Line Indent indents the open paragraphs and switching it off takes the indent away`() =
        runNovelTest {
            start()
            val plain = paragraphs
            scrolled(fraction = 0.5)

            changeNovels { it.copy(firstLineIndent = true) }
            assertEquals(plain.size, paragraphs.size)
            assertTrue(paragraphs.all { it.startsWith("  ") })
            assertEquals(plain, paragraphs.map { it.removePrefix("  ") })
            assertEquals(0.5, assertNotNull(text.landing).fraction)

            changeNovels { it.copy(firstLineIndent = false) }
            assertEquals(plain, paragraphs)
        }

    @Test
    fun `a chapter opened with First Line Indent on has its paragraphs indented`() =
        runNovelTest(novel = NovelReaderSettings(firstLineIndent = true)) {
            start()

            assertEquals(30, paragraphs.size)
            assertTrue(paragraphs.all { it.startsWith("  Story paragraph number") })
        }

    @Test
    fun `a chapter opened without it keeps its paragraphs as the source sent them`() =
        runNovelTest {
            start()

            assertEquals(storyParagraphs(), paragraphs)
        }
}
