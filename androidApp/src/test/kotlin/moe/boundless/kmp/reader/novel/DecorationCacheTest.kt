package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.novel.ProseMatch
import moe.boundless.feature.reader.NovelText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DecorationCacheTest {
    private val paragraphs = listOf("The fox ran over the hill.", "A quiet night followed.")
    private val mark = NovelMark(id = "m", chapterId = "c", quote = "fox", paragraph = 0)

    private fun text(
        marks: List<NovelMark> = emptyList(),
        matches: List<ProseMatch> = emptyList(),
        current: Int = -1,
        body: List<String> = paragraphs,
    ) = NovelText("c", "Title", body, landing = null, marks = marks, matches = matches, currentMatch = current)

    @Test
    fun `a text with nothing to draw has an empty set`() {
        val cache = DecorationCache()

        cache.update(text(), darkPage = false)

        assertTrue(cache.set.isEmpty)
        assertFalse(cache.set.darkPage)
    }

    @Test
    fun `a new mark changes the set and the same one again does not`() {
        val cache = DecorationCache()
        cache.update(text(), false)

        assertTrue(cache.update(text(marks = listOf(mark)), false))
        assertEquals(setOf(0), cache.set.byParagraph.keys)
        assertEquals(mark, cache.set.marks.getValue("m"))
        assertFalse(cache.update(text(marks = listOf(mark.copy())), false))
    }

    @Test
    fun `a step of the current hit changes the set and keeps the placed marks`() {
        val cache = DecorationCache()
        val hits = listOf(ProseMatch(0, 4, 7), ProseMatch(1, 2, 7))
        cache.update(text(marks = listOf(mark), matches = hits, current = 0), false)

        assertTrue(cache.update(text(marks = listOf(mark), matches = hits, current = 1), false))
        assertEquals(
            listOf(Decorations.markTag("m"), Decorations.HIT_TAG),
            cache.set.byParagraph
                .getValue(0)
                .map { it.tag },
        )
        assertEquals(
            listOf(Decorations.CURRENT_TAG),
            cache.set.byParagraph
                .getValue(1)
                .map { it.tag },
        )
    }

    @Test
    fun `a change of the page tone changes the set`() {
        val cache = DecorationCache()
        cache.update(text(marks = listOf(mark)), false)

        assertTrue(cache.update(text(marks = listOf(mark)), true))
        assertTrue(cache.set.darkPage)
    }

    @Test
    fun `new paragraphs place the marks again`() {
        val cache = DecorationCache()
        cache.update(text(marks = listOf(mark)), false)

        val changed = cache.update(text(marks = listOf(mark), body = listOf("Nothing here.", "The fox is back.")), false)

        assertTrue(changed)
        assertEquals(setOf(1), cache.set.byParagraph.keys)
    }
}
