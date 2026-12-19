package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.novel.ProseDecoration
import moe.boundless.core.model.reader.novel.ProseDecorations
import moe.boundless.core.model.reader.novel.ProseMatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The decorations of a chapter and the look of a run they cover (`_decorationsOf`, `ProseDecoration.textStyle`, `FindDecoration`). */
class DecorationsTest {
    private val paragraphs = listOf("The fox ran over the hill.", "A quiet night followed, and the fox slept.")

    private fun mark(
        id: String,
        quote: String,
        paragraph: Int,
        created: Long = 0L,
        kind: MarkKind = MarkKind.Highlight,
        color: MarkColor = MarkColor.Yellow,
        style: MarkStyle = MarkStyle.Highlighter,
    ) = NovelMark(
        id = id,
        chapterId = "c",
        kind = kind,
        quote = quote,
        paragraph = paragraph,
        color = color,
        style = style,
        createdAtEpochMillis = created,
    )

    @Test
    fun `a mark becomes a decoration over the text it quotes`() {
        val out = Decorations.ofChapter(paragraphs, listOf(mark("a", "quiet night", 1)), emptyList(), -1)

        val d = out.getValue(1).single()
        assertEquals(2, d.start)
        assertEquals(13, d.end)
        assertEquals("quiet night", paragraphs[1].substring(d.start, d.end))
        assertEquals("a", Decorations.markIdOf(d.tag))
    }

    @Test
    fun `a mark whose text is gone and a bookmark are not drawn`() {
        val out =
            Decorations.ofChapter(
                paragraphs,
                listOf(mark("gone", "not in the chapter", 0), mark("b", "The fox ran", 0, kind = MarkKind.Bookmark)),
                emptyList(),
                -1,
            )

        assertTrue(out.isEmpty())
    }

    @Test
    fun `marks are laid in the order they were made then the hits with the current one last`() {
        val marks = listOf(mark("late", "fox", 0, created = 20), mark("early", "The fox", 0, created = 10))
        val hits = listOf(ProseMatch(0, 4, 7), ProseMatch(1, 0, 1))

        val out = Decorations.ofChapter(paragraphs, marks, hits, currentMatch = 1)

        assertEquals(listOf("mark:early", "mark:late", Decorations.HIT_TAG), out.getValue(0).map { it.tag })
        assertEquals(listOf(Decorations.CURRENT_TAG), out.getValue(1).map { it.tag })
    }

    @Test
    fun `nothing to draw gives no decorations`() {
        assertTrue(Decorations.ofChapter(paragraphs, emptyList(), emptyList(), -1).isEmpty())
    }

    @Test
    fun `a highlighter fills the run with its colour at 38 percent on a light page and 45 on a dark one`() {
        val marks = mapOf("a" to mark("a", "fox", 0))

        val light = Decorations.look(listOf("mark:a"), marks, darkPage = false)
        val dark = Decorations.look(listOf("mark:a"), marks, darkPage = true)

        assertEquals(Decorations.withAlpha(MarkColor.Yellow.argb, 0.38), light.background)
        assertEquals(Decorations.withAlpha(MarkColor.Yellow.argb, 0.45), dark.background)
        assertNull(light.underline)
        assertEquals(97, light.background ushr 24)
        assertEquals(115, dark.background ushr 24)
    }

    @Test
    fun `an underline and a wavy underline draw a line in the mark colour and no fill`() {
        val marks =
            mapOf(
                "u" to mark("u", "fox", 0, color = MarkColor.Blue, style = MarkStyle.Underline),
                "w" to mark("w", "fox", 0, color = MarkColor.Pink, style = MarkStyle.WavyUnderline),
            )

        val plain = assertNotNull(Decorations.look(listOf("mark:u"), marks, false).underline)
        val wavy = assertNotNull(Decorations.look(listOf("mark:w"), marks, false).underline)

        assertEquals(MarkColor.Blue.argb, plain.argb)
        assertEquals(false, plain.wavy)
        assertEquals(MarkColor.Pink.argb, wavy.argb)
        assertEquals(true, wavy.wavy)
        assertEquals(0, Decorations.look(listOf("mark:u"), marks, false).background)
    }

    @Test
    fun `a later decoration is laid over an earlier one so a highlight and an underline both show`() {
        val marks =
            mapOf(
                "h" to mark("h", "fox", 0),
                "u" to mark("u", "fox", 0, style = MarkStyle.Underline),
                "g" to mark("g", "fox", 0, color = MarkColor.Green),
            )

        val look = Decorations.look(listOf("mark:h", "mark:u", "mark:g"), marks, false)

        assertEquals(Decorations.withAlpha(MarkColor.Green.argb, 0.38), look.background)
        assertNotNull(look.underline)
    }

    @Test
    fun `a find hit is amber and the current hit orange and a hit is stronger on a dark page`() {
        val light = Decorations.look(listOf(Decorations.HIT_TAG), emptyMap(), false)
        val dark = Decorations.look(listOf(Decorations.HIT_TAG), emptyMap(), true)
        val current = Decorations.look(listOf(Decorations.CURRENT_TAG), emptyMap(), false)

        assertEquals(Decorations.withAlpha(0xFFC107, 0.45), light.background)
        assertEquals(Decorations.withAlpha(0xFFC107, 0.5), dark.background)
        assertEquals(Decorations.withAlpha(0xFF6A00, 0.82), current.background)
    }

    @Test
    fun `a hit laid over a mark wins the fill and a tag of an unknown mark is ignored`() {
        val marks = mapOf("a" to mark("a", "fox", 0))

        val over = Decorations.look(listOf("mark:a", Decorations.CURRENT_TAG), marks, false)
        val unknown = Decorations.look(listOf("mark:missing"), marks, false)

        assertEquals(Decorations.withAlpha(0xFF6A00, 0.82), over.background)
        assertTrue(unknown.isPlain)
    }

    @Test
    fun `runs of the shared cut carry the look of every decoration over them`() {
        val marks = mapOf("a" to mark("a", "fox", 0))
        val runs = ProseDecorations.runs(26, listOf(ProseDecoration(4, 7, "mark:a"), ProseDecoration(4, 7, Decorations.HIT_TAG)))

        val looks = runs.map { Decorations.look(it.tags, marks, false) }

        assertEquals(listOf(true, false, true), looks.map { it.isPlain })
        assertEquals(Decorations.withAlpha(0xFFC107, 0.45), looks[1].background)
    }

    @Test
    fun `the mark under an offset is the latest one laid there`() {
        val decorations =
            listOf(
                ProseDecoration(0, 10, "mark:old"),
                ProseDecoration(4, 8, "mark:new"),
                ProseDecoration(2, 9, Decorations.HIT_TAG),
            )

        assertEquals("old", Decorations.markAt(decorations, 1))
        assertEquals("new", Decorations.markAt(decorations, 5))
        assertEquals("old", Decorations.markAt(decorations, 9))
        assertNull(Decorations.markAt(decorations, 10))
    }
}
