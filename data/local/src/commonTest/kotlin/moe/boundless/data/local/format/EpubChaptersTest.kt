package moe.boundless.data.local.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EpubChaptersTest {
    private fun para(
        word: String,
        count: Int = 120,
    ) = List(count) { word }.joinToString(" ")

    private fun doc(
        text: String,
        headings: List<EpubHeading> = emptyList(),
    ) = EpubDocText(text, emptyMap(), headings)

    private fun detect(
        docs: List<EpubDocText>,
        toc: List<EpubTocEntry> = emptyList(),
    ) = EpubChapterDetector.detect(docs, toc)

    // ---- from the table of contents

    @Test
    fun `one chapter per spine document the contents points at`() {
        val chapters =
            detect(
                listOf(doc("Alpha ${para("a")}"), doc("Beta ${para("b")}"), doc("Gamma ${para("c")}")),
                listOf(EpubTocEntry("One", 0), EpubTocEntry("Two", 1), EpubTocEntry("Three", 2)),
            )
        assertEquals(listOf("One", "Two", "Three"), chapters.map { it.title })
        assertTrue(chapters[1].text.startsWith("Beta"))
        assertTrue(chapters[2].text.startsWith("Gamma"))
    }

    @Test
    fun `entries into the middle of one big document split it there`() {
        val first = "Chapter one begins. "
        val second = "Chapter two begins. "
        val text = "$first${para("x")}\n\n$second${para("y")}"
        val chapters =
            detect(
                listOf(EpubDocText(text, mapOf("c1" to 0, "c2" to text.indexOf(second)))),
                listOf(EpubTocEntry("Start", 0, "c1"), EpubTocEntry("Next", 0, "c2")),
            )
        assertEquals(listOf("Start", "Next"), chapters.map { it.title })
        assertTrue(chapters[0].text.startsWith("Chapter one"))
        assertFalse("Chapter two" in chapters[0].text)
        assertTrue(chapters[1].text.startsWith("Chapter two"))
    }

    @Test
    fun `a chapter spread over several documents keeps all of them`() {
        val chapters =
            detect(
                listOf(doc("One ${para("a")}"), doc("One, continued ${para("b")}"), doc("Two ${para("c")}")),
                listOf(EpubTocEntry("One", 0), EpubTocEntry("Two", 2)),
            )
        assertEquals(2, chapters.size)
        assertTrue("One, continued" in chapters[0].text)
        assertTrue(chapters[1].text.startsWith("Two"))
    }

    @Test
    fun `text after the last entry stays in the last chapter`() {
        val chapters =
            detect(
                listOf(doc("One ${para("a")}"), doc("Two ${para("b")}"), doc("Afterword ${para("c")}")),
                listOf(EpubTocEntry("One", 0), EpubTocEntry("Two", 1)),
            )
        assertEquals(2, chapters.size)
        assertTrue("Afterword" in chapters[1].text)
    }

    @Test
    fun `a long title page ahead of the contents is a front matter chapter`() {
        val chapters =
            detect(
                listOf(doc("Dedication ${para("d", 300)}"), doc("One ${para("a")}"), doc("Two ${para("b")}")),
                listOf(EpubTocEntry("One", 1), EpubTocEntry("Two", 2)),
            )
        assertEquals(listOf("Front Matter", "One", "Two"), chapters.map { it.title })
    }

    @Test
    fun `a short one joins the first chapter instead`() {
        val chapters =
            detect(
                listOf(doc("The Book, by Someone"), doc("One ${para("a")}"), doc("Two ${para("b")}")),
                listOf(EpubTocEntry("One", 1), EpubTocEntry("Two", 2)),
            )
        assertEquals(listOf("One", "Two"), chapters.map { it.title })
        assertTrue(chapters.first().text.startsWith("The Book, by Someone"))
    }

    @Test
    fun `two entries at one place name the chapter after the deeper one`() {
        val chapters =
            detect(
                listOf(doc("Part One ${para("a")}"), doc("Two ${para("b")}")),
                listOf(EpubTocEntry("Part One", 0), EpubTocEntry("Chapter 1", 0), EpubTocEntry("Chapter 2", 1)),
            )
        assertEquals(listOf("Chapter 1", "Chapter 2"), chapters.map { it.title })
    }

    @Test
    fun `a link into a missing anchor starts at the top of its document`() {
        val chapters =
            detect(
                listOf(doc("One ${para("a")}"), doc("Two ${para("b")}")),
                listOf(EpubTocEntry("One", 0, "gone"), EpubTocEntry("Two", 1)),
            )
        assertEquals(listOf("One", "Two"), chapters.map { it.title })
    }

    @Test
    fun `titles are tidied and never blank`() {
        val chapters =
            detect(
                listOf(doc("One ${para("a")}"), doc("Two ${para("b")}")),
                listOf(EpubTocEntry("  A \n  Long   Title ", 0), EpubTocEntry("", 1)),
            )
        assertEquals(listOf("A Long Title", "Chapter 2"), chapters.map { it.title })
    }

    @Test
    fun `an entry that points at no document is ignored`() {
        val chapters =
            detect(
                listOf(doc("One ${para("a")}"), doc("Two ${para("b")}")),
                listOf(EpubTocEntry("One", 0), EpubTocEntry("Lost", 9), EpubTocEntry("Two", 1)),
            )
        assertEquals(listOf("One", "Two"), chapters.map { it.title })
    }

    // ---- a contents too coarse to trust

    // About 15 000 characters each, so a contents of a few entries over several of them hands over chapters that are too long.
    private fun chapterDocs(count: Int) =
        (1..count).map { doc("Part text $it ${para("w$it", 5000)}", listOf(EpubHeading(0, 1, "Heading $it"))) }

    @Test
    fun `a contents of only a title page and a start entry gives way to the spine of a long book`() {
        val chapters = detect(chapterDocs(8), listOf(EpubTocEntry("Title Page", 0), EpubTocEntry("Start reading", 1)))
        assertEquals((1..8).map { "Heading $it" }, chapters.map { it.title })
    }

    @Test
    fun `a contents of three parts gives way to the chapters of the spine`() {
        val chapters = detect(chapterDocs(9), listOf(EpubTocEntry("One", 0), EpubTocEntry("Two", 3), EpubTocEntry("Three", 6)))
        assertEquals(9, chapters.size)
    }

    @Test
    fun `a contents of four entries is trusted whatever the spine holds`() {
        val chapters =
            detect(chapterDocs(40), listOf(EpubTocEntry("A", 0), EpubTocEntry("B", 10), EpubTocEntry("C", 20), EpubTocEntry("D", 30)))
        assertEquals(listOf("A", "B", "C", "D"), chapters.map { it.title })
    }

    @Test
    fun `a short book keeps its short contents even when its spine could be split`() {
        val docs = (1..7).map { doc("Piece $it ${para("p$it", 130)}", listOf(EpubHeading(0, 1, "Piece $it"))) }
        val chapters = detect(docs, listOf(EpubTocEntry("Cover", 0), EpubTocEntry("Story", 1)))
        assertEquals(listOf("Cover", "Story"), chapters.map { it.title })
    }

    @Test
    fun `a short contents stands when the book has no finer structure to offer`() {
        // Three spine documents are not twice as many chapters as two entries, and four is the fewest that counts as finer.
        val chapters = detect(chapterDocs(3), listOf(EpubTocEntry("One", 0), EpubTocEntry("Two", 1)))
        assertEquals(listOf("One", "Two"), chapters.map { it.title })
    }

    @Test
    fun `a short contents gives way to the headings of a book that is one document`() {
        val titles = (1..6).map { "Section $it" }
        val text = titles.joinToString("\n\n") { "$it\n\n${para(it.replace(' ', 'x'), 4000)}" }
        val headings = titles.map { EpubHeading(text.indexOf(it), 2, it) }
        val chapters =
            detect(
                listOf(EpubDocText(text, mapOf("a" to 0, "b" to text.indexOf("Section 4")), headings)),
                listOf(EpubTocEntry("Start", 0, "a"), EpubTocEntry("Later", 0, "b")),
            )
        assertEquals(titles, chapters.map { it.title })
    }

    // ---- without a table of contents

    @Test
    fun `one chapter per spine document named by its heading`() {
        val chapters =
            detect(
                listOf(
                    doc("The Road\n\n${para("a")}", listOf(EpubHeading(0, 1, "The Road"))),
                    doc(para("b")),
                    doc("Home\n\n${para("c")}", listOf(EpubHeading(0, 2, "Home"))),
                ),
            )
        assertEquals(listOf("The Road", "Chapter 2", "Home"), chapters.map { it.title })
    }

    @Test
    fun `a document with no heading element is named by a chapter line it opens with`() {
        val chapters =
            detect(
                listOf(
                    doc("CHAPTER I.\n\nDown the Rabbit-Hole\n\n${para("a")}"),
                    doc("CHAPTER II.\nThe Pool of Tears\n\n${para("b")}"),
                    doc("CHAPTER III.\n\nIt was a long and tiresome afternoon for everyone.\n\n${para("c")}"),
                ),
            )
        // A line under the chapter line joins the name when it reads as a title and not as a sentence.
        assertEquals(listOf("CHAPTER I. Down the Rabbit-Hole", "CHAPTER II. The Pool of Tears", "CHAPTER III."), chapters.map { it.title })
    }

    @Test
    fun `a long unnamed first chapter is not called front matter`() {
        val chapters =
            detect(
                listOf(
                    doc(para("a", 3000)),
                    doc("CHAPTER II.\n\nThe Middle\n\n${para("b")}"),
                    doc("CHAPTER III.\n\nThe End\n\n${para("c")}"),
                ),
            )
        assertEquals(listOf("Chapter 1", "CHAPTER II. The Middle", "CHAPTER III. The End"), chapters.map { it.title })
    }

    @Test
    fun `unnamed pages before the first named chapter are one front matter chapter`() {
        val chapters =
            detect(
                listOf(
                    doc("The Project Gutenberg eBook of A Book. ${para("t", 80)}"),
                    doc("by An Author. Contents. ${para("c", 80)}"),
                    doc("CHAPTER I.\n\nThe Start\n\n${para("a")}"),
                    doc("CHAPTER II.\n\nThe Middle\n\n${para("b")}"),
                ),
            )
        assertEquals(listOf("Front Matter", "CHAPTER I. The Start", "CHAPTER II. The Middle"), chapters.map { it.title })
        assertTrue("by An Author" in chapters.first().text)
    }

    @Test
    fun `tiny documents fold into the chapter after them`() {
        val chapters =
            detect(
                listOf(
                    doc("Cover Page"),
                    doc("Copyright 2024"),
                    doc("One ${para("a")}"),
                    doc("Two ${para("b")}"),
                    doc("The End"),
                ),
            )
        assertEquals(listOf("Chapter 1", "Chapter 2"), chapters.map { it.title })
        assertTrue(chapters[0].text.startsWith("Cover Page"))
        assertTrue(chapters[1].text.endsWith("The End"))
    }

    @Test
    fun `documents with no text are skipped`() {
        val chapters = detect(listOf(EpubDocText.Empty, doc("One ${para("a")}"), EpubDocText.Empty, doc("Two ${para("b")}")))
        assertEquals(2, chapters.size)
    }

    @Test
    fun `a whole book in one document is split at its headings`() {
        val a = "The Beginning"
        val b = "The Middle"
        val c = "The End"
        val text = "$a\n\n${para("x")}\n\n$b\n\n${para("y")}\n\n$c\n\n${para("z")}"
        val chapters =
            detect(
                listOf(
                    EpubDocText(
                        text,
                        emptyMap(),
                        listOf(EpubHeading(text.indexOf(a), 2, a), EpubHeading(text.indexOf(b), 2, b), EpubHeading(text.indexOf(c), 2, c)),
                    ),
                ),
            )
        assertEquals(listOf(a, b, c), chapters.map { it.title })
        assertTrue(chapters[1].text.startsWith(b))
    }

    @Test
    fun `parts and chapters in one document both mark chapters`() {
        val text = listOf("Part One", para("p"), "First", para("x"), "Second", para("y"), "Third", para("z")).joinToString("\n\n")
        val chapters =
            detect(
                listOf(
                    EpubDocText(
                        text,
                        emptyMap(),
                        listOf(
                            EpubHeading(text.indexOf("Part One"), 1, "Part One"),
                            EpubHeading(text.indexOf("First"), 2, "First"),
                            EpubHeading(text.indexOf("Second"), 2, "Second"),
                            EpubHeading(text.indexOf("Third"), 2, "Third"),
                        ),
                    ),
                ),
            )
        assertEquals(listOf("Part One", "First", "Second", "Third"), chapters.map { it.title })
    }

    @Test
    fun `a single heading is the book title and not a chapter break`() {
        val chapters = detect(listOf(doc("Title\n\n${para("a", 400)}", listOf(EpubHeading(0, 1, "Title")))))
        assertEquals(1, chapters.size)
    }

    @Test
    fun `chapter lines in a book with no markup split it`() {
        val text =
            listOf("Prologue", para("a"), "Chapter 1: The Gate", para("b"), "CHAPTER II", para("c"), "Chapter Twelve - Rain", para("d"))
                .joinToString("\n\n")
        val chapters = detect(listOf(doc(text)))
        assertEquals(listOf("Prologue", "Chapter 1: The Gate", "CHAPTER II", "Chapter Twelve - Rain"), chapters.map { it.title })
    }

    @Test
    fun `ordinary sentences that start like a heading do not split`() {
        val text =
            listOf(
                "Part of the reason was the weather.",
                para("a"),
                "Book club met on Tuesdays.",
                para("b"),
                "Chapter and verse, he recited.",
                para("c"),
            ).joinToString("\n\n")
        assertEquals(1, detect(listOf(doc(text))).size)
    }

    @Test
    fun `Chinese and Japanese chapter lines split too`() {
        val text = listOf("第一章 开始", para("甲", 60), "第二章 路上", para("乙", 60)).joinToString("\n\n")
        assertEquals(listOf("第一章 开始", "第二章 路上"), detect(listOf(doc(text))).map { it.title })
    }

    @Test
    fun `an empty book has no chapters`() {
        assertTrue(detect(listOf(EpubDocText.Empty)).isEmpty())
        assertTrue(detect(emptyList()).isEmpty())
    }

    @Test
    fun `a single short document is still one chapter`() {
        val chapters = detect(listOf(doc("Just a note.")))
        assertEquals(1, chapters.size)
        assertEquals("Just a note.", chapters.single().text)
    }

    // ---- the text and where things in it start

    private fun body(html: String): Element = Markup.parse(html).first("body")!!

    @Test
    fun `extract gives the same text as the reading text`() {
        val samples =
            listOf(
                """<html><body><h1>Title</h1><p>First   paragraph with <b>bold</b> and
 a line break.</p><div><p>Second</p><p>Third <sub>2</sub>O</p></div><script>var x = 1;</script>
<ul><li>one</li><li>two</li></ul></body></html>""",
                "<html><body><p>Line<br/>break<br/><br/><br/>more</p><pre>  keep\n\n\n  this </pre></body></html>",
                "<html><body>\n\n  <p>  leading and trailing  </p>  \n\n</body></html>",
                "<html><body>plain text with no markup at all</body></html>",
                "<html><body><p>a</p>\n  \t <p>b</p><table><tr><td>x</td><td>y</td></tr></table></body></html>",
            )
        for (html in samples) {
            val root = body(html)
            assertEquals(BlockText.of(root), BlockText.extract(root).text, html)
        }
    }

    @Test
    fun `extract finds the wanted ids and the headings where they start`() {
        val root =
            body(
                """<html><body><h1 id="top">Book</h1><p>Intro text here.</p>
<h2 id="c2">Second Part</h2><p>More text follows.</p><p id="other">Skipped</p></body></html>""",
            )
        val doc = BlockText.extract(root, setOf("c2", "top"))
        assertEquals(setOf("c2", "top"), doc.anchors.keys)
        assertTrue(doc.text.substring(doc.anchors.getValue("c2")).startsWith("Second Part"))
        assertEquals(0, doc.anchors["top"])
        assertEquals(listOf(1 to "Book", 2 to "Second Part"), doc.headings.map { it.level to it.title })
        assertTrue(doc.text.substring(doc.headings[1].offset).startsWith("Second Part"))
    }

    @Test
    fun `markers never leak into the text`() {
        val doc = BlockText.extract(body("""<html><body><p id="a">One</p><p>Two</p></body></html>"""), setOf("a"))
        assertEquals("One\n\nTwo", doc.text)
    }

    @Test
    fun `a private use character in the book cannot forge a marker`() {
        val doc = BlockText.extract(body("<html><body><p>a0b</p></body></html>"))
        assertEquals("a0b", doc.text)
    }
}
