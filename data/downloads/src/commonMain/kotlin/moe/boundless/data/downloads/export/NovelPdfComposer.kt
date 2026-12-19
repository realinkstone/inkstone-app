package moe.boundless.data.downloads.export

import moe.boundless.core.model.export.ExportMarkup

/** A chapter of the book: its name and, when asked, its paragraphs. */
internal class NovelPdfChapter(
    val label: String,
    val paragraphs: () -> List<String>,
)

/** What the book says of itself and its chapters; [exportedOn] is a date in words. */
internal class NovelPdfBook(
    val title: String,
    val author: String?,
    val summary: String?,
    val genres: List<String>,
    val language: String,
    val rightToLeft: Boolean,
    val coverPath: String?,
    val exportedOn: String,
    val chapters: List<NovelPdfChapter>,
)

/** Where everything fell: the first pass finds it and the second sets the contents page by it. Pages count from 0. */
internal class BookLayout(
    val pageCount: Int,
    val hasCover: Boolean,
    /** The first page after the cover. */
    val frontStart: Int,
    /** The first page of the first chapter. */
    val bodyStart: Int,
    val chapterPages: List<Int>,
    val contentsPage: Int?,
    val links: List<PdfLink>,
) {
    /** Page numbers as a book has them: the cover is "Cover", the front pages are i, ii, iii, and the first chapter is page 1. */
    fun pageLabels(): List<PageLabelRange> =
        buildList {
            if (hasCover) add(PageLabelRange(0, PageLabelStyle.None, "Cover"))
            add(PageLabelRange(frontStart, PageLabelStyle.RomanLower))
            add(PageLabelRange(bodyStart, PageLabelStyle.Decimal))
        }

    /** The bookmark panel: the cover, the contents, then each chapter. */
    fun outline(book: NovelPdfBook): List<PdfOutlineEntry> =
        buildList {
            if (hasCover) add(PdfOutlineEntry(book.title, 0))
            contentsPage?.let { add(PdfOutlineEntry("Contents", it)) }
            for ((i, chapter) in book.chapters.withIndex()) {
                chapterPages.getOrNull(i)?.let { add(PdfOutlineEntry(NovelPdfComposer.clean(chapter.label), it)) }
            }
        }
}

/**
 * Sets a novel as a book: a cover, a title page, a page about the book, the contents with page numbers, then each chapter on a page of
 * its own with its number and name, running heads and folios, and no paragraph left with a single line alone at the top or bottom of
 * a page. The platform breaks the lines (see [BookTypesetter]); this decides what goes on which page. The book is composed twice: the
 * first time with no page to draw on, to learn where each chapter falls, and the second to draw, with the contents set by what the first
 * found. Both passes take the same steps, so a page is where the first pass said it would be.
 */
internal class NovelPdfComposer(
    private val typesetter: BookTypesetter,
) {
    /**
     * Runs one pass. With no [sink] nothing is drawn; [known] is the layout the first pass found, used for the numbers on the contents
     * page. [chapterDone] is told how many chapters are set after each one.
     */
    suspend fun compose(
        book: NovelPdfBook,
        sink: BookPageSink?,
        known: BookLayout?,
        chapterDone: suspend (Int) -> Unit,
    ): BookLayout = Pass(book, sink, known).run(chapterDone)

    private inner class Pass(
        private val book: NovelPdfBook,
        private val sink: BookPageSink?,
        private val known: BookLayout?,
    ) {
        private val styles = Styles(book.rightToLeft)
        private var pageIndex = -1
        private var open = false
        private var kind = Kind.Body
        private var y = 0.0
        private var pageHeight = PAGE_HEIGHT
        private var contentOnPage = false
        private var chapterLabel = ""
        private var frontStart = 0
        private var bodyStart = -1
        private var contentsFirst: Int? = null
        private val chapterPages = ArrayList<Int>()
        private val links = ArrayList<PdfLink>()

        suspend fun run(chapterDone: suspend (Int) -> Unit): BookLayout {
            val cover = book.coverPath?.takeIf { typesetter.imageSize(it) != null }
            if (cover != null) coverPage(cover)
            frontStart = pageIndex + 1
            titlePage()
            if (!book.summary.isNullOrBlank()) aboutPage(book.summary)
            if (book.chapters.size > 1) contentsPages()
            for ((i, chapter) in book.chapters.withIndex()) {
                setChapter(chapter)
                chapterDone(i + 1)
            }
            end()
            return BookLayout(
                pageIndex + 1,
                cover != null,
                frontStart,
                bodyStart.coerceAtLeast(frontStart),
                chapterPages,
                contentsFirst,
                links,
            )
        }

        // ---- Pages ------------------------------------------------------------------------------------------------------------

        private fun begin(
            next: Kind,
            height: Double = PAGE_HEIGHT,
        ) {
            end()
            pageIndex++
            kind = next
            open = true
            contentOnPage = false
            pageHeight = height
            sink?.beginPage(PAGE_WIDTH, height)
            y = MARGIN_TOP
            decorate()
        }

        private fun end() {
            if (open) {
                sink?.endPage()
                open = false
            }
        }

        // The running head and the folio. The first pass draws nothing, so it sets nothing here.
        private fun decorate() {
            if (sink == null) return
            when (kind) {
                Kind.Body -> {
                    val number = pageIndex - bodyStart + 1
                    val head = if (number % 2 == 0) book.title else chapterLabel
                    val block = typesetter.layout(head.uppercase(), styles.runningHead, TEXT_WIDTH)
                    if (block.lineCount > 0) sink.drawText(block, 0, 1, MARGIN_X, HEAD_TOP)
                    folio(number.toString())
                }

                Kind.ChapterOpen -> {
                    folio((pageIndex - bodyStart + 1).toString())
                }

                Kind.Contents -> {
                    folio(roman(pageIndex - frontStart + 1))
                }

                else -> {}
            }
        }

        private fun folio(text: String) {
            val block = typesetter.layout(text, styles.folio, TEXT_WIDTH)
            sink?.drawText(block, 0, block.lineCount, MARGIN_X, pageHeight - FOLIO_FROM_BOTTOM)
        }

        private fun coverPage(path: String) {
            val size = typesetter.imageSize(path) ?: return
            val height = (PAGE_WIDTH * size.height / size.width).coerceIn(PAGE_WIDTH, PAGE_WIDTH * 2)
            begin(Kind.Cover, height)
            // The page takes the shape of the cover when it can, so the picture fills it; a cover too long or too wide is fitted inside.
            val scale = minOf(PAGE_WIDTH / size.width, height / size.height)
            val drawnWidth = size.width * scale
            val drawnHeight = size.height * scale
            sink?.drawImage(path, (PAGE_WIDTH - drawnWidth) / 2, (height - drawnHeight) / 2, drawnWidth, drawnHeight)
        }

        private fun titlePage() {
            begin(Kind.Title)
            y = MARGIN_TOP + TEXT_HEIGHT * TITLE_DROP
            y += text(book.title, styles.bookTitle, MARGIN_X, TEXT_WIDTH, y) + 14
            rule(y)
            y += 22
            book.author
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { y += text(it.uppercase(), styles.author, MARGIN_X, TEXT_WIDTH, y) + 10 }
            val genres = book.genres.map { it.trim() }.filter { it.isNotEmpty() }
            if (genres.isNotEmpty()) y += text(genres.joinToString("  ·  "), styles.small, MARGIN_X, TEXT_WIDTH, y) + 6
            val colophon = typesetter.layout("Exported from Boundless  ·  ${book.exportedOn}", styles.small, TEXT_WIDTH)
            sink?.drawText(
                colophon,
                0,
                colophon.lineCount,
                MARGIN_X,
                PAGE_HEIGHT - MARGIN_BOTTOM - height(colophon) + FOLIO_FROM_BOTTOM / 2,
            )
        }

        private fun aboutPage(summary: String) {
            begin(Kind.About)
            y = MARGIN_TOP + TEXT_HEIGHT * ABOUT_DROP
            y += text("ABOUT THIS BOOK", styles.eyebrow, MARGIN_X, TEXT_WIDTH, y) + 8
            rule(y)
            y += 22
            for (paragraph in ExportMarkup.splitParagraphs(
                clean(summary),
            )) {
                place(typesetter.layout(paragraph, styles.summary, TEXT_WIDTH)) {
                    begin(Kind.About)
                }
            }
        }

        private fun contentsPages() {
            begin(Kind.Contents)
            contentsFirst = pageIndex
            y = MARGIN_TOP + 22
            y += text("Contents", styles.contentsHeading, MARGIN_X, TEXT_WIDTH, y) + 8
            rule(y)
            y += 26
            val rtl = book.rightToLeft
            val labelWidth = TEXT_WIDTH - NUMBER_WIDTH - NUMBER_GAP
            for ((i, chapter) in book.chapters.withIndex()) {
                val label = typesetter.layout(clean(chapter.label), styles.entry, labelWidth)
                if (label.lineCount == 0) continue
                val rowHeight = height(label)
                if (y + rowHeight > bottomLimit()) {
                    begin(Kind.Contents)
                    y = MARGIN_TOP + 8
                }
                val target = known?.chapterPages?.getOrNull(i) ?: 0
                val numberText = if (known == null) "000" else (target - known.bodyStart + 1).toString()
                val number = typesetter.layout(numberText, styles.entryNumber, NUMBER_WIDTH)
                val labelX = if (rtl) MARGIN_X + NUMBER_WIDTH + NUMBER_GAP else MARGIN_X
                val numberX = if (rtl) MARGIN_X else MARGIN_X + TEXT_WIDTH - NUMBER_WIDTH
                sink?.drawText(label, 0, label.lineCount, labelX, y)
                val last = label.lineCount - 1
                val lastTop = if (last == 0) 0.0 else label.lineBottom(last - 1)
                val lastHeight = label.lineBottom(last) - lastTop
                if (sink != null) {
                    sink.drawText(number, 0, number.lineCount, numberX, y + lastTop + (lastHeight - height(number)) / 2)
                    // A row of dots from the end of the last line of the name to the number.
                    val labelEnd = if (rtl) labelX + labelWidth - label.lineWidth(last) else labelX + label.lineWidth(last)
                    val numberEdge = if (rtl) numberX + number.lineWidth(0) else numberX + NUMBER_WIDTH - number.lineWidth(0)
                    val from = if (rtl) numberEdge + LEADER_GAP else labelEnd + LEADER_GAP
                    val to = if (rtl) labelEnd - LEADER_GAP else numberEdge - LEADER_GAP
                    if (to - from >
                        LEADER_MIN
                    ) {
                        sink.drawLine(
                            from,
                            y + lastTop + lastHeight * BASELINE,
                            to,
                            y + lastTop + lastHeight * BASELINE,
                            0.9,
                            0.55,
                            dotted = true,
                        )
                    }
                    links += PdfLink(pageIndex, MARGIN_X, pageHeight - (y + rowHeight), MARGIN_X + TEXT_WIDTH, pageHeight - y, target)
                }
                y += rowHeight + ENTRY_GAP
            }
        }

        private fun setChapter(chapter: NovelPdfChapter) {
            // The first chapter's page is the first of the numbered pages, and its folio is read as the page opens.
            if (bodyStart < 0) bodyStart = pageIndex + 1
            begin(Kind.ChapterOpen)
            chapterLabel = clean(chapter.label)
            chapterPages += pageIndex
            y = MARGIN_TOP + TEXT_HEIGHT * CHAPTER_DROP
            val (eyebrow, name) = ExportMarkup.splitChapterLabel(chapterLabel)
            if (eyebrow != null) y += text(eyebrow.uppercase(), styles.eyebrow, MARGIN_X, TEXT_WIDTH, y) + 8
            y += text(name, styles.chapterTitle, MARGIN_X, TEXT_WIDTH, y) + 12
            rule(y)
            y += 30
            contentOnPage = false

            var flush = true
            for (raw in chapter.paragraphs()) {
                val paragraph = clean(raw)
                if (paragraph.isEmpty()) continue
                if (ExportMarkup.isSceneBreak(paragraph)) {
                    sceneBreak()
                    flush = true
                    continue
                }
                place(typesetter.layout(paragraph, if (flush) styles.bodyFlush else styles.body, TEXT_WIDTH)) { begin(Kind.Body) }
                flush = false
            }
        }

        // A row of stars between two scenes, kept off the bottom of a page where nothing would follow it.
        private fun sceneBreak() {
            val block = typesetter.layout("*   *   *", styles.sceneBreak, TEXT_WIDTH)
            val needed = height(block) + SCENE_GAP * 2 + styles.body.leading * MIN_LINES
            if (contentOnPage && y + needed > bottomLimit()) {
                begin(Kind.Body)
                sink?.drawText(block, 0, block.lineCount, MARGIN_X, y)
                y += height(block) + SCENE_GAP
            } else {
                y += SCENE_GAP
                sink?.drawText(block, 0, block.lineCount, MARGIN_X, y)
                y += height(block) + SCENE_GAP
            }
            contentOnPage = true
        }

        /**
         * Puts [block] on the page, and on the next ones when it does not fit, never leaving one line of a paragraph alone at the bottom
         * of a page or at the top of the next. [nextPage] opens the page it goes on to.
         */
        private fun place(
            block: BookTextBlock,
            nextPage: () -> Unit,
        ) {
            val count = block.lineCount
            var first = 0
            while (first < count) {
                val offset = if (first == 0) 0.0 else block.lineBottom(first - 1)
                val available = bottomLimit() - y
                var fit = 0
                while (first + fit < count && block.lineBottom(first + fit) - offset <= available + EPSILON) fit++
                val remaining = count - first
                var take = fit
                if (fit < remaining) {
                    // Not all of it fits: do not strand a line at either end.
                    take = if (remaining - fit < MIN_LINES) remaining - MIN_LINES else fit
                    if (take < MIN_LINES) take = 0
                }
                if (take == 0) {
                    if (contentOnPage) {
                        nextPage()
                        continue
                    }
                    take = maxOf(1, fit)
                }
                sink?.drawText(block, first, first + take, MARGIN_X, y)
                y += block.lineBottom(first + take - 1) - offset
                contentOnPage = true
                first += take
                if (first < count) nextPage()
            }
        }

        private fun text(
            text: String,
            style: BookTextStyle,
            x: Double,
            width: Double,
            top: Double,
        ): Double {
            val block = typesetter.layout(text, style, width)
            sink?.drawText(block, 0, block.lineCount, x, top)
            return height(block)
        }

        private fun rule(at: Double) {
            sink?.drawLine((PAGE_WIDTH - RULE_WIDTH) / 2, at, (PAGE_WIDTH + RULE_WIDTH) / 2, at, 0.6, 0.55, dotted = false)
        }

        private fun bottomLimit(): Double = pageHeight - MARGIN_BOTTOM

        private fun height(block: BookTextBlock): Double = if (block.lineCount == 0) 0.0 else block.lineBottom(block.lineCount - 1)
    }

    private enum class Kind { Cover, Title, About, Contents, ChapterOpen, Body }

    private class Styles(
        rtl: Boolean,
    ) {
        val body = BookTextStyle(BookFont.Body, 11.0, 15.5, BookAlign.Justify, firstLineIndent = 15.0, rightToLeft = rtl)
        val bodyFlush = BookTextStyle(BookFont.Body, 11.0, 15.5, BookAlign.Justify, rightToLeft = rtl)
        val summary = BookTextStyle(BookFont.BodyItalic, 11.0, 16.0, BookAlign.Start, rightToLeft = rtl)
        val sceneBreak = BookTextStyle(BookFont.Label, 11.0, 16.0, BookAlign.Center, gray = 0.4, rightToLeft = rtl)
        val eyebrow =
            BookTextStyle(BookFont.Label, 9.0, 12.0, BookAlign.Center, tracking = if (rtl) 0.0 else 0.24, gray = 0.4, rightToLeft = rtl)
        val chapterTitle = BookTextStyle(BookFont.Heading, 22.0, 27.0, BookAlign.Center, rightToLeft = rtl)
        val bookTitle = BookTextStyle(BookFont.Heading, 28.0, 34.0, BookAlign.Center, rightToLeft = rtl)
        val author =
            BookTextStyle(BookFont.Label, 11.0, 15.0, BookAlign.Center, tracking = if (rtl) 0.0 else 0.2, gray = 0.25, rightToLeft = rtl)
        val small = BookTextStyle(BookFont.Label, 8.5, 12.0, BookAlign.Center, gray = 0.45, rightToLeft = rtl)
        val runningHead =
            BookTextStyle(BookFont.Label, 8.0, 10.0, BookAlign.Center, tracking = if (rtl) 0.0 else 0.1, gray = 0.4, rightToLeft = rtl)
        val folio = BookTextStyle(BookFont.Label, 9.0, 11.0, BookAlign.Center, gray = 0.3)
        val contentsHeading = BookTextStyle(BookFont.Heading, 18.0, 22.0, BookAlign.Center, rightToLeft = rtl)
        val entry = BookTextStyle(BookFont.Body, 10.5, 14.5, BookAlign.Start, rightToLeft = rtl)
        val entryNumber = BookTextStyle(BookFont.Body, 10.5, 14.5, if (rtl) BookAlign.Start else BookAlign.End, rightToLeft = rtl)
    }

    internal companion object {
        /** A trade paperback page, 5.5 by 8.5 inches. */
        const val PAGE_WIDTH = 396.0
        const val PAGE_HEIGHT = 612.0
        const val MARGIN_X = 46.0
        const val MARGIN_TOP = 56.0
        const val MARGIN_BOTTOM = 68.0
        const val TEXT_WIDTH = PAGE_WIDTH - 2 * MARGIN_X
        const val TEXT_HEIGHT = PAGE_HEIGHT - MARGIN_TOP - MARGIN_BOTTOM
        private const val HEAD_TOP = 30.0
        private const val FOLIO_FROM_BOTTOM = 44.0
        private const val TITLE_DROP = 0.2
        private const val ABOUT_DROP = 0.14
        private const val CHAPTER_DROP = 0.14
        private const val NUMBER_WIDTH = 34.0
        private const val NUMBER_GAP = 10.0
        private const val ENTRY_GAP = 4.0
        private const val LEADER_GAP = 6.0
        private const val LEADER_MIN = 14.0
        private const val BASELINE = 0.78
        private const val SCENE_GAP = 7.0
        private const val RULE_WIDTH = 38.0
        private const val MIN_LINES = 2
        private const val EPSILON = 0.01

        /** A line of text with what a PDF page cannot hold taken out. */
        fun clean(text: String): String =
            buildString(text.length) {
                for (c in text) {
                    when {
                        c == '\t' || c == ' ' || c == ' ' -> {
                            append(' ')
                        }

                        c < ' ' && c != '\n' -> {}

                        c == '\u007F' -> {}

                        else -> {
                            append(c)
                        }
                    }
                }
            }.trim()

        /** [value] as a lower case roman numeral, for the pages before the first chapter. */
        fun roman(value: Int): String {
            var rest = value
            val out = StringBuilder()
            for ((number, letters) in ROMAN) {
                while (rest >= number) {
                    out.append(letters)
                    rest -= number
                }
            }
            return out.toString()
        }

        private val ROMAN =
            listOf(
                1000 to "m",
                900 to "cm",
                500 to "d",
                400 to "cd",
                100 to "c",
                90 to "xc",
                50 to "l",
                40 to "xl",
                10 to "x",
                9 to "ix",
                5 to "v",
                4 to "iv",
                1 to "i",
            )
    }
}
