package moe.boundless.data.downloads.export

import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NovelPdfComposerTest {
    private val sentences =
        listOf(
            "The old road wound down through the valley, past the mill and the broken bridge.",
            "She had walked it a hundred times and never once seen the lamps lit before dusk.",
            "\"Tell me again,\" he said, \"why we left the city in the first place.\"",
            "Nobody answered, because the answer was heavier than the cart and just as hard to pull.",
            "By the time the moon rose over the ridge they had decided to say nothing at all.",
            "A cold wind came down from the hills carrying the smell of rain and woodsmoke.",
        )

    private fun paragraph(
        seed: Int,
        count: Int,
    ): String = (0 until count).joinToString(" ") { sentences[(seed + it) % sentences.size] }

    private fun chapter(
        index: Int,
        paragraphs: Int,
        long: Boolean = true,
        scene: Boolean = true,
    ): NovelPdfChapter =
        NovelPdfChapter("Chapter ${index + 1}: The ${listOf("Gate", "Garden", "Storm", "Return", "Letter")[index % 5]} of ${index + 1}") {
            buildList {
                for (p in 0 until paragraphs) {
                    add(paragraph(index + p, if (long) 2 + (p * 7 + index) % 9 else 1 + p % 2))
                    if (scene && p == paragraphs / 2) add("***")
                }
            }
        }

    private fun book(
        chapters: Int = 4,
        paragraphs: Int = 14,
        cover: String? = "cover.jpg",
        rtl: Boolean = false,
        summary: String? = "A short story about a long road, and the people who walk it when they have nowhere else to go.",
    ) = NovelPdfBook(
        title = "The Long Road Home",
        author = "Ann Author",
        summary = summary,
        genres = listOf("Fantasy", "Drama"),
        language = if (rtl) "ar" else "en",
        rightToLeft = rtl,
        coverPath = cover,
        exportedOn = "11 November 2026",
        chapters = List(chapters) { chapter(it, paragraphs) },
    )

    private class Run(
        val first: BookLayout,
        val layout: BookLayout,
        val sink: RecordingSink,
    )

    private fun compose(
        book: NovelPdfBook,
        images: Map<String, BookImageSize> = mapOf("cover.jpg" to BookImageSize(1000, 1500)),
    ): Run {
        val typesetter = AwtTypesetter(images)
        val composer = NovelPdfComposer(typesetter)
        val first = runBlocking { composer.compose(book, null, null) {} }
        val sink = RecordingSink(typesetter)
        val layout = runBlocking { composer.compose(book, sink, first) {} }
        System.getenv("BOOK_PNG_DIR")?.let { sink.save(File(it)) }
        return Run(first, layout, sink)
    }

    @Test
    fun `both passes find the same pages`() {
        val run = compose(book())
        assertEquals(run.first.pageCount, run.layout.pageCount)
        assertEquals(run.first.chapterPages, run.layout.chapterPages)
        assertEquals(run.layout.pageCount, run.sink.pages.size)
    }

    @Test
    fun `a book opens with its cover, a title page, a page about it, the contents, then each chapter on a page of its own`() {
        val book = book()
        val run = compose(book)
        val layout = run.layout

        assertTrue(layout.hasCover)
        assertEquals(1, layout.frontStart)
        assertTrue(
            run.sink.pages[0]
                .things
                .single() is Drawn.Picture,
        )
        val title =
            run.sink.pages[1]
                .texts
                .flatMap { it.lines }
        assertTrue("The Long Road Home" in title.joinToString(" "))
        assertTrue("ANN AUTHOR" in title)
        assertTrue(
            run.sink.pages[2]
                .texts
                .flatMap { it.lines }
                .any { it.contains("ABOUT THIS BOOK") },
        )
        assertEquals(3, layout.contentsPage)
        assertEquals(book.chapters.size, layout.chapterPages.size)
        assertTrue(layout.chapterPages.zipWithNext().all { (a, b) -> b > a }, "chapters fall on later and later pages")
        assertEquals(layout.chapterPages.first(), layout.bodyStart)
        for ((i, chapter) in book.chapters.withIndex()) {
            val opening =
                run.sink.pages[layout.chapterPages[i]]
                    .texts
                    .flatMap { it.lines }
            val name = chapter.label.substringAfter(": ")
            assertTrue(opening.any { it.contains(name) }, "chapter ${i + 1} opens with its name")
            assertTrue(opening.any { it == "CHAPTER ${i + 1}" }, "and its number")
        }
        assertTrue(layout.pageLabels().map { it.firstPage } == listOf(0, 1, layout.bodyStart))
    }

    @Test
    fun `the contents page numbers are the pages the chapters are on`() {
        val book = book(chapters = 6)
        val run = compose(book)
        val layout = run.layout
        val shown =
            (layout.contentsPage!! until layout.bodyStart).flatMap { page ->
                run.sink.pages[page].texts.filter { it.block.style.align == BookAlign.End }.flatMap { it.lines }.filter {
                    it.all(
                        Char::isDigit,
                    )
                }
            }
        assertEquals(book.chapters.indices.map { (layout.chapterPages[it] - layout.bodyStart + 1).toString() }, shown)
        // Each row is a link to its chapter.
        assertEquals(layout.chapterPages, run.layout.links.map { it.targetPage })
    }

    @Test
    fun `a paragraph that runs over a page never leaves one line alone at either end`() {
        val run = compose(book(chapters = 6, paragraphs = 30))
        val parts = HashMap<AwtBlock, MutableList<Int>>()
        for (page in run.sink.pages) {
            for (text in page.texts) {
                if (text.block.style.font != BookFont.Body || text.block.style.size < 10.9) continue
                parts.getOrPut(text.block) { ArrayList() } += text.endLine - text.firstLine
            }
        }
        val split = parts.filter { it.value.size > 1 }
        assertTrue(split.isNotEmpty(), "the test needs paragraphs that run over a page")
        for ((_, sizes) in split) assertTrue(sizes.all { it >= 2 }, "a paragraph was split into $sizes")
    }

    @Test
    fun `a folio on each numbered page counts from the first chapter, and the front pages count in roman`() {
        val run = compose(book())
        val layout = run.layout

        fun folios(page: Int) =
            run.sink.pages[page]
                .texts
                .filter { it.block.style.font == BookFont.Label && it.lines.size == 1 }
                .map { it.lines.single() }
        assertTrue("2" in folios(layout.bodyStart + 1), "the second numbered page says 2")
        assertTrue("1" in folios(layout.bodyStart), "the first chapter's first page says 1")
        val contents =
            run.sink.pages[layout.contentsPage!!]
                .texts
                .flatMap { it.lines }
        assertTrue("iii" in contents, "the contents page is the third front page: $contents")
        assertEquals("iv", NovelPdfComposer.roman(4))
        assertEquals("xliv", NovelPdfComposer.roman(44))
    }

    @Test
    fun `running heads alternate the book and the chapter and the opening of a chapter has none`() {
        val run = compose(book(chapters = 2, paragraphs = 40))
        val layout = run.layout
        val opener =
            run.sink.pages[layout.chapterPages[0]]
                .texts
                .flatMap { it.lines }
        assertFalse(opener.any { it == "THE LONG ROAD HOME" })
        val heads =
            (layout.bodyStart + 1 until layout.chapterPages[1]).map { page ->
                run.sink.pages[page]
                    .texts
                    .first()
                    .lines
                    .single()
            }
        assertTrue("THE LONG ROAD HOME" in heads && heads.any { it.startsWith("CHAPTER 1") }, "$heads")
    }

    @Test
    fun `many chapters run the contents over more than one page`() {
        val run = compose(book(chapters = 140, paragraphs = 3))
        val layout = run.layout
        assertTrue(layout.bodyStart - layout.contentsPage!! >= 2)
        assertEquals(140, layout.links.size)
        assertTrue(layout.links.all { link -> link.page in layout.contentsPage until layout.bodyStart })
        assertEquals(140, layout.outline(book(chapters = 140, paragraphs = 3)).count { it.title.startsWith("Chapter") })
    }

    @Test
    fun `a right to left book puts the page numbers on the left of the contents`() {
        val run = compose(book(rtl = true))
        val row =
            run.sink.pages[run.layout.contentsPage!!]
                .texts
                .filter { it.block.style.font == BookFont.Body }
        val number = row.first { it.block.style.align == BookAlign.Start && it.lines.single().all(Char::isDigit) }
        val label = row.first { it.lines.single().startsWith("Chapter") }
        assertTrue(number.x < label.x)
    }

    @Test
    fun `no cover means the title page comes first`() {
        val run = compose(book(cover = null, summary = null))
        assertFalse(run.layout.hasCover)
        assertEquals(0, run.layout.frontStart)
        assertNull(
            run.sink.pages[0]
                .things
                .firstOrNull { it is Drawn.Picture },
        )
        // A cover that cannot be read is the same as none.
        val unreadable = compose(book(cover = "missing.jpg"), images = emptyMap())
        assertFalse(unreadable.layout.hasCover)
        // With no summary there is no page about the book: the contents follow the title page.
        assertEquals(1, run.layout.contentsPage)
        assertNotNull(run.layout.outline(book(cover = null, summary = null)).firstOrNull { it.title == "Contents" })
    }

    @Test
    fun `a single chapter has no contents page`() {
        val run = compose(book(chapters = 1))
        assertNull(run.layout.contentsPage)
        assertEquals(1, run.layout.chapterPages.size)
    }
}
