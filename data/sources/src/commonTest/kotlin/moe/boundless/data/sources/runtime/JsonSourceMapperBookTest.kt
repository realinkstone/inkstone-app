package moe.boundless.data.sources.runtime

import moe.boundless.core.model.BookFile
import moe.boundless.core.model.ChapterContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The optional `book` key of `getChapterDetails`: the chapter is a file (an EPUB, a MOBI or a PDF) and not pages or text. */
class JsonSourceMapperBookTest {
    private fun content(json: String): ChapterContent =
        checkNotNull(JsonSourceMapper.chapterContent(jsonObject(json))) { "unreadable: $json" }

    @Test
    fun `a book with an address and headers is read`() {
        val result =
            content(
                """{"pages":[],"book":{"url":"https://files.example/b.epub","headers":{"Cookie":"a=1","Referer":"https://site.example/f"}}}""",
            )

        assertEquals(BookFile("https://files.example/b.epub", mapOf("Cookie" to "a=1", "Referer" to "https://site.example/f")), result.book)
    }

    @Test
    fun `a book with only an address has no headers`() {
        assertEquals(
            BookFile("http://files.example/b.pdf", null),
            content("""{"pages":[],"book":{"url":"http://files.example/b.pdf"}}""").book,
        )
    }

    @Test
    fun `the notice a source writes beside its book is kept as the text`() {
        val result = content("""{"pages":[],"text":"This chapter is a book.","book":{"url":"https://files.example/b.epub"}}""")

        assertEquals("This chapter is a book.", result.text)
        assertEquals("https://files.example/b.epub", result.book?.url)
    }

    @Test
    fun `a chapter with no book key has none`() {
        assertNull(content("""{"pages":["https://cdn.example/1.jpg"]}""").book)
    }

    @Test
    fun `a book that is not an object is left out and the chapter still maps`() {
        val result = content("""{"pages":["https://cdn.example/1.jpg"],"book":"https://files.example/b.epub"}""")

        assertNull(result.book)
        assertEquals(listOf("https://cdn.example/1.jpg"), result.pages)
    }

    @Test
    fun `a book whose address is not http or https is left out`() {
        assertNull(content("""{"pages":[],"text":"Notice.","book":{"url":"file:///private/b.epub"}}""").book)
        assertNull(content("""{"pages":[],"text":"Notice.","book":{"url":"javascript:alert(1)"}}""").book)
        assertNull(content("""{"pages":[],"text":"Notice.","book":{"url":42}}""").book)
        assertNull(content("""{"pages":[],"text":"Notice.","book":{}}""").book)
    }

    @Test
    fun `a book with headers of the wrong type keeps its address`() {
        val result = content("""{"pages":[],"book":{"url":"https://files.example/b.epub","headers":"Cookie: a=1"}}""")

        assertEquals("https://files.example/b.epub", result.book?.url)
        assertNull(result.book?.headers)
    }
}
