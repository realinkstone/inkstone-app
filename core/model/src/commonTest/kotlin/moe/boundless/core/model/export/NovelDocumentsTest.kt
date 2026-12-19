package moe.boundless.core.model.export

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NovelDocumentsTest {
    @Test
    fun `the html head is a title page with the author and genres and summary followed by a numbered contents list`() {
        val head =
            NovelDocuments.htmlHead(
                "A & B",
                "An Author",
                "About <it>",
                "en",
                null,
                listOf("One", "Two"),
                listOf("Fantasy", " ", "Action"),
            )
        assertTrue("<title>A &amp; B</title>" in head)
        assertTrue("<h1>A &amp; B</h1>" in head)
        assertTrue("<p class=\"by\">An Author</p>" in head && "<meta name=\"author\" content=\"An Author\">" in head)
        assertTrue("About &lt;it&gt;" in head && "Fantasy  \u00B7  Action" in head)
        assertTrue("<a href=\"#c1\"><span class=\"n\">1</span><span class=\"t\">One</span></a>" in head && "href=\"#c2\"" in head)
        assertFalse("class=\"cover\"" in head)
        assertTrue(head.endsWith("<main>\n"))
    }

    @Test
    fun `one chapter needs no contents list and a cover goes in as a data address on a page of its own`() {
        val head = NovelDocuments.htmlHead("Solo", null, null, "und", "data:image/png;base64,AAAA", listOf("Only"))
        assertFalse("<nav" in head)
        assertTrue("<section class=\"cover-page\"><img class=\"cover\" src=\"data:image/png;base64,AAAA\"" in head)
        assertFalse("class=\"by\"" in head)
    }

    @Test
    fun `an html chapter opens with its number and name and has a drop cap and a scene break and links back to the contents`() {
        val chapter = NovelDocuments.htmlChapter(3, "Chapter 3: <Gate>", listOf("He said \"hi\" & left.", "***", "Next."))
        assertTrue("<section class=\"chapter\" id=\"c3\">" in chapter)
        assertTrue("<p class=\"eyebrow\">Chapter 3</p>" in chapter && "<h1 class=\"title\">&lt;Gate&gt;</h1>" in chapter)
        assertTrue("<p class=\"first\">He said &quot;hi&quot; &amp; left.</p>" in chapter)
        assertTrue("<p class=\"break\">" in chapter && "<p>Next.</p>" in chapter)
        assertTrue("<a href=\"#toc\">Contents</a>" in chapter)
        assertFalse("<a href=\"#toc\">" in NovelDocuments.htmlChapter(1, "Only", listOf("Text."), hasContents = false))
    }

    @Test
    fun `a text file has a ruled title and the author and a numbered contents and each chapter under a rule`() {
        val text =
            NovelDocuments.textHead("Book", "Someone", "A story.", listOf("Fantasy"), listOf("One", "Two")) +
                NovelDocuments.textChapter("One", listOf("First.", "* * *", "Second.")) +
                NovelDocuments.textChapter("Two", listOf("Third."))
        assertEquals(
            "Book\n====\n\nby Someone\n\nFantasy\n\nA story.\n\nContents\n--------\n1. One\n2. Two\n" +
                "\n\n\nOne\n---\n\nFirst.\n\n* * *\n\nSecond.\n" +
                "\n\n\nTwo\n---\n\nThird.\n",
            text,
        )
    }

    @Test
    fun `a text file with no author has no by line and one chapter has no contents`() {
        assertEquals("Book\n====\n", NovelDocuments.textHead("Book", "  "))
        assertFalse("Contents" in NovelDocuments.textHead("Book", null, null, emptyList(), listOf("Only")))
    }
}
