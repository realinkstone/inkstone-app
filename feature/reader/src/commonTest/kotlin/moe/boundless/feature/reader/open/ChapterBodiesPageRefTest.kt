package moe.boundless.feature.reader.open

import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.SourceChapter
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.rules.ReaderKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A page of a comic keeps the headers and the recipe its source gave it, and the others keep the chapter's. */
class ChapterBodiesPageRefTest {
    private fun refs(content: ChapterContent) =
        assertIs<ReaderBody.Comic>(
            ChapterBodies.of(
                kind = ReaderKind.Comic,
                sourceId = "s",
                chapter = SourceChapter("c1", "Chapter 1", 1.0, null, null, null),
                label = "Chapter 1",
                content = content,
                nowEpochMillis = 0L,
                landing = null,
                endsSeries = false,
                nextLabel = null,
                firstLineIndent = false,
            ),
        ).book.chapters
            .single()
            .pages

    @Test
    fun `a page with headers of its own has them laid over the chapter's and its neighbours keep the chapter's`() {
        val pages =
            refs(
                ChapterContent(
                    pages = listOf("https://a/0.webp", "https://a/1.webp"),
                    headers = mapOf("Referer" to "https://site/", "X-A" to "1"),
                    text = null,
                    pageHeaders = mapOf("https://a/1.webp" to mapOf("Referer" to "https://other/")),
                ),
            )

        assertEquals(mapOf("Referer" to "https://site/", "X-A" to "1"), pages[0].headers)
        assertEquals(mapOf("Referer" to "https://other/", "X-A" to "1"), pages[1].headers)
    }

    @Test
    fun `a page with only headers of its own and a chapter with none gets exactly its own`() {
        val pages =
            refs(
                ChapterContent(
                    pages = listOf("https://a/0.webp"),
                    headers = null,
                    text = null,
                    pageHeaders = mapOf("https://a/0.webp" to mapOf("Referer" to "https://site/")),
                ),
            )

        assertEquals(mapOf("Referer" to "https://site/"), pages[0].headers)
    }

    @Test
    fun `a page with a recipe is scrambled and carries it and a page without one is neither`() {
        val pages =
            refs(
                ChapterContent(
                    pages = listOf("https://a/0.webp", "https://a/1.webp"),
                    headers = null,
                    text = null,
                    pageRecipes = mapOf("https://a/1.webp" to """{"cols":1}"""),
                ),
            )

        assertFalse(pages[0].scrambled)
        assertNull(pages[0].recipe)
        assertTrue(pages[1].scrambled)
        assertEquals("""{"cols":1}""", pages[1].recipe)
    }
}
