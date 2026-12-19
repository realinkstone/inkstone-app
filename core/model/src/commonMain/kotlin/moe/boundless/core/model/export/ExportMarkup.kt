package moe.boundless.core.model.export

/** One file of an EPUB package. [href] is relative to `OEBPS/`. */
public data class EpubItem(
    val id: String,
    val href: String,
    val mediaType: String,
    val properties: String? = null,
)

/** One line of an EPUB's table of contents. */
public data class EpubNavEntry(
    val label: String,
    val href: String,
)

/** One page of a comic as ComicInfo describes it: its place, and whether it is the front cover or the first page of a chapter. */
public data class ComicInfoPage(
    val image: Int,
    val frontCover: Boolean = false,
    val bookmark: String? = null,
)

/** The text files of a CBZ or an EPUB: ComicInfo, the package, the navigation and the pages (the Flutter `export_markup.dart`). */
public object ExportMarkup {
    public const val EPUB_MIMETYPE: String = "application/epub+zip"

    public val epubContainerXml: String =
        """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>
"""

    public val epubNovelCss: String =
        """html { -webkit-text-size-adjust: 100%; }
body { margin: 0 5%; line-height: 1.55; text-align: justify; -webkit-hyphens: auto; hyphens: auto; orphans: 2; widows: 2; }
p { margin: 0; text-indent: 1.35em; }
p.first, p.break + p { text-indent: 0; }
p.first::first-letter { font-size: 2.9em; font-weight: bold; float: left; line-height: 0.82; padding: 0.05em 0.08em 0 0; }
p.break { text-align: center; text-indent: 0; margin: 1.3em 0; letter-spacing: 0.6em; opacity: 0.6; page-break-after: avoid; }
section.chapter { page-break-before: always; }
.opener { text-align: center; margin: 22% 0 2.4em; page-break-after: avoid; }
.eyebrow { font-size: 0.75em; letter-spacing: 0.22em; text-transform: uppercase; opacity: 0.6; margin: 0; text-indent: 0; }
h1.title { font-size: 1.75em; line-height: 1.2; margin: 0.4em 0 0; font-weight: bold; text-align: center; }
hr.orn { width: 3em; border: 0; border-top: 1px solid currentColor; opacity: 0.45; margin: 0.9em auto 0; }
.front { text-align: center; margin: 26% 0 0; }
.front h1 { font-size: 2.1em; line-height: 1.15; margin: 0.2em 0 0.3em; }
.front .by { letter-spacing: 0.18em; text-transform: uppercase; font-size: 0.8em; opacity: 0.7; margin: 0.6em 0 0; text-indent: 0; }
.front .genres { font-size: 0.8em; opacity: 0.6; margin: 1.6em 0 0; text-indent: 0; }
.front .summary { font-style: italic; text-align: center; text-indent: 0; margin: 2em 6% 0; font-size: 0.95em; opacity: 0.85; }
.front .made { font-size: 0.7em; opacity: 0.5; margin: 3.5em 0 0; text-indent: 0; }
.cover { margin: 0; text-align: center; page-break-after: always; }
.cover img { max-width: 100%; max-height: 98vh; }
.toc { margin: 14% 0 0; }
.toc h1 { text-align: center; font-size: 1.4em; letter-spacing: 0.2em; text-transform: uppercase; margin: 0 0 0.4em; }
.toc ol { list-style: none; margin: 1.6em 0 0; padding: 0; }
.toc li { margin: 0.55em 0; text-indent: 0; text-align: start; }
.toc a { color: inherit; text-decoration: none; }
.toc .n { display: inline-block; min-width: 2.6em; opacity: 0.55; font-variant-numeric: tabular-nums; }
[dir="rtl"] p.first::first-letter { float: right; padding: 0.05em 0 0 0.08em; }
[dir="rtl"] p.break, [dir="rtl"] .eyebrow { letter-spacing: 0; }
"""

    /** A paragraph that is only a row of symbols, the break between two scenes. */
    public fun isSceneBreak(paragraph: String): Boolean {
        val text = paragraph.trim()
        return text.length in 1..SCENE_BREAK_MAX && text.none { it.isLetterOrDigit() }
    }

    /**
     * A chapter label split into the small line above the name and the name: "Chapter 12: The Gate" is "Chapter 12" and "The Gate". A
     * label with no name after its number is only the title.
     */
    public fun splitChapterLabel(label: String): Pair<String?, String> {
        val match = CHAPTER_LABEL.matchEntire(label.trim()) ?: return null to label.trim()
        val head = match.groupValues[1].trim()
        val name = match.groupValues[2].trim()
        return if (name.isEmpty()) null to label.trim() else head to name
    }

    /** [input] with the characters XML forbids dropped and the five markup characters escaped. */
    public fun xmlEscape(input: String): String {
        val out = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            val code: Int
            if (c.isHighSurrogate() && i + 1 < input.length && input[i + 1].isLowSurrogate()) {
                code = SUPPLEMENTARY_BASE + ((c.code - HIGH_BASE) shl SURROGATE_SHIFT) + (input[i + 1].code - LOW_BASE)
                if (code <= MAX_CODE_POINT) out.append(c).append(input[i + 1])
                i += 2
                continue
            }
            code = c.code
            when (code) {
                AMP -> out.append("&amp;")
                LT -> out.append("&lt;")
                GT -> out.append("&gt;")
                QUOTE -> out.append("&quot;")
                APOS -> out.append("&apos;")
                else -> if (isXmlChar(code)) out.append(c)
            }
            i++
        }
        return out.toString()
    }

    /** Blank lines end a paragraph; a line break inside one is a space. The same split the prose reader uses. */
    public fun splitParagraphs(text: String): List<String> =
        text
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .split(Regex("""\n\s*\n"""))
            .map { it.replace(Regex("""\s*\n\s*"""), " ").trim() }
            .filter { it.isNotEmpty() }

    /** ComicInfo.xml with the fields in schema order: Title, Series, Number, Summary, Writer, Genre, PageCount, Manga. */
    public fun comicInfoXml(
        series: String,
        pageCount: Int,
        title: String? = null,
        number: Double? = null,
        summary: String? = null,
        writer: String? = null,
        genres: List<String> = emptyList(),
        rightToLeft: Boolean = false,
        languageIso: String? = null,
        year: Int? = null,
        pages: List<ComicInfoPage> = emptyList(),
    ): String {
        val out = StringBuilder()
        out.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        out.append("<ComicInfo xmlns:xsd=\"http://www.w3.org/2001/XMLSchema\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">\n")

        fun field(
            tag: String,
            value: String?,
        ) {
            val trimmed = value?.trim()
            if (trimmed.isNullOrEmpty()) return
            out.append("  <$tag>${xmlEscape(trimmed)}</$tag>\n")
        }
        field("Title", title)
        field("Series", series)
        field("Number", number?.let { ExportNames.formatChapterNumber(it) })
        field("Summary", summary)
        field("Year", year?.toString())
        field("Writer", writer)
        field("Genre", genres.map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", "))
        field("PageCount", pageCount.toString())
        field("LanguageISO", languageIso?.takeIf { it.isNotBlank() && it != "und" })
        field("Manga", if (rightToLeft) "YesAndRightToLeft" else "No")
        if (pages.isNotEmpty()) {
            out.append("  <Pages>\n")
            for (page in pages) {
                val type = if (page.frontCover) " Type=\"FrontCover\"" else ""
                val mark =
                    page.bookmark
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { " Bookmark=\"${xmlEscape(it)}\"" }
                        .orEmpty()
                out.append("    <Page Image=\"${page.image}\"$type$mark />\n")
            }
            out.append("  </Pages>\n")
        }
        out.append("</ComicInfo>\n")
        return out.toString()
    }

    /** A UTC date and time, for a timestamp and for the date a zip entry carries. */
    public data class UtcFields(
        val year: Int,
        val month: Int,
        val day: Int,
        val hour: Int,
        val minute: Int,
        val second: Int,
    )

    /** [epochMillis] as UTC fields. */
    public fun utcFields(epochMillis: Long): UtcFields {
        val seconds = epochMillis.floorDiv(MILLIS_PER_SECOND)
        val days = seconds.floorDiv(SECONDS_PER_DAY)
        val secondOfDay = seconds.mod(SECONDS_PER_DAY).toInt()
        // Days since 1970 to a civil date (Howard Hinnant's algorithm).
        val z = days + DAYS_TO_ERA_START
        val era = z.floorDiv(DAYS_PER_ERA)
        val dayOfEra = z - era * DAYS_PER_ERA
        val yearOfEra =
            (dayOfEra - dayOfEra / DAYS_PER_4_YEARS + dayOfEra / DAYS_PER_100_YEARS - dayOfEra / (DAYS_PER_ERA - 1)) / DAYS_PER_YEAR
        val dayOfYear = dayOfEra - (DAYS_PER_YEAR * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
        val monthIndex = (5 * dayOfYear + 2) / 153
        val day = (dayOfYear - (153 * monthIndex + 2) / 5 + 1).toInt()
        val month = (if (monthIndex < 10) monthIndex + 3 else monthIndex - 9).toInt()
        val year = (yearOfEra + era * 400 + if (month <= 2) 1 else 0).toInt()
        return UtcFields(
            year,
            month,
            day,
            hour = secondOfDay / SECONDS_PER_HOUR,
            minute = secondOfDay % SECONDS_PER_HOUR / SECONDS_PER_MINUTE,
            second = secondOfDay % SECONDS_PER_MINUTE,
        )
    }

    /** `2026-10-22T14:03:09Z`, the form `dcterms:modified` takes. */
    public fun epubTimestamp(epochMillis: Long): String {
        val t = utcFields(epochMillis)
        return "${pad(t.year, 4)}-${pad(t.month, 2)}-${pad(t.day, 2)}T${pad(t.hour, 2)}:${pad(t.minute, 2)}:${pad(t.second, 2)}Z"
    }

    /** The package document: metadata, the manifest of [items] and the spine order of [spine]. */
    public fun epubOpf(
        metadata: ExportMetadata,
        items: List<EpubItem>,
        spine: List<String>,
        fixedLayout: Boolean,
        modifiedEpochMillis: Long,
        coverImageId: String? = null,
    ): String {
        val lang = xmlEscape(metadata.language)
        val out = StringBuilder()
        out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        out.append("<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"book-id\" xml:lang=\"$lang\">\n")
        out.append("  <metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">\n")
        out.append("    <dc:identifier id=\"book-id\">${xmlEscape(metadata.identifier)}</dc:identifier>\n")
        out.append("    <dc:title>${xmlEscape(metadata.title)}</dc:title>\n")
        out.append("    <dc:language>$lang</dc:language>\n")
        metadata.author
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { out.append("    <dc:creator>${xmlEscape(it)}</dc:creator>\n") }
        metadata.summary
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { out.append("    <dc:description>${xmlEscape(it)}</dc:description>\n") }
        for (genre in metadata.genres) {
            if (genre.isBlank()) continue
            out.append("    <dc:subject>${xmlEscape(genre.trim())}</dc:subject>\n")
        }
        out.append("    <meta property=\"dcterms:modified\">${epubTimestamp(modifiedEpochMillis)}</meta>\n")
        if (fixedLayout) {
            out.append("    <meta property=\"rendition:layout\">pre-paginated</meta>\n")
            out.append("    <meta property=\"rendition:orientation\">auto</meta>\n")
            out.append("    <meta property=\"rendition:spread\">none</meta>\n")
            out.append("    <meta name=\"fixed-layout\" content=\"true\"/>\n")
            out.append("    <meta name=\"book-type\" content=\"comic\"/>\n")
            out.append(
                "    <meta name=\"primary-writing-mode\" content=\"${if (metadata.rightToLeft) "horizontal-rl" else "horizontal-lr"}\"/>\n",
            )
        }
        if (coverImageId != null) out.append("    <meta name=\"cover\" content=\"${xmlEscape(coverImageId)}\"/>\n")
        out.append("  </metadata>\n  <manifest>\n")
        for (item in items) {
            val props = item.properties?.let { " properties=\"${xmlEscape(it)}\"" }.orEmpty()
            out.append(
                "    <item id=\"${xmlEscape(
                    item.id,
                )}\" href=\"${xmlEscape(item.href)}\" media-type=\"${xmlEscape(item.mediaType)}\"$props/>\n",
            )
        }
        out.append("  </manifest>\n")
        out.append("  <spine toc=\"ncx\" page-progression-direction=\"${if (metadata.rightToLeft) "rtl" else "ltr"}\">\n")
        for (id in spine) out.append("    <itemref idref=\"${xmlEscape(id)}\"/>\n")
        out.append("  </spine>\n</package>\n")
        return out.toString()
    }

    /** The EPUB 3 navigation document. */
    public fun epubNav(
        title: String,
        language: String,
        entries: List<EpubNavEntry>,
        landmarks: List<EpubNavEntry> = emptyList(),
        rightToLeft: Boolean = false,
    ): String {
        val lang = xmlEscape(language)
        val out = StringBuilder()
        out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!DOCTYPE html>\n")
        out.append(
            "<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\" " +
                "xml:lang=\"$lang\" lang=\"$lang\"${dirAttribute(rightToLeft)}>\n",
        )
        out.append("<head><meta charset=\"UTF-8\"/><title>${xmlEscape(title)}</title></head>\n<body>\n")
        out.append("<nav epub:type=\"toc\" id=\"toc\"><h1>Contents</h1><ol>\n")
        for (entry in entries) out.append("<li><a href=\"${xmlEscape(entry.href)}\">${xmlEscape(entry.label)}</a></li>\n")
        out.append("</ol></nav>\n")
        if (landmarks.isNotEmpty()) {
            out.append("<nav epub:type=\"landmarks\" hidden=\"hidden\"><ol>\n")
            for (mark in landmarks) {
                out.append(
                    "<li><a epub:type=\"${xmlEscape(mark.label)}\" href=\"${xmlEscape(mark.href)}\">${xmlEscape(mark.label)}</a></li>\n",
                )
            }
            out.append("</ol></nav>\n")
        }
        out.append("</body>\n</html>\n")
        return out.toString()
    }

    /** The EPUB 2 table of contents older readers and Kindle read. */
    public fun epubNcx(
        identifier: String,
        title: String,
        entries: List<EpubNavEntry>,
    ): String {
        val out = StringBuilder()
        out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        out.append("<ncx xmlns=\"http://www.daisy.org/z3986/2005/ncx/\" version=\"2005-1\">\n<head>\n")
        out.append("<meta name=\"dtb:uid\" content=\"${xmlEscape(identifier)}\"/>\n")
        out.append(
            "<meta name=\"dtb:depth\" content=\"1\"/>\n<meta name=\"dtb:totalPageCount\" content=\"0\"/>\n<meta name=\"dtb:maxPageNumber\" content=\"0\"/>\n",
        )
        out.append("</head>\n<docTitle><text>${xmlEscape(title)}</text></docTitle>\n<navMap>\n")
        for ((i, entry) in entries.withIndex()) {
            out.append("<navPoint id=\"nav-${i + 1}\" playOrder=\"${i + 1}\"><navLabel><text>${xmlEscape(entry.label)}</text></navLabel>")
            out.append("<content src=\"${xmlEscape(entry.href)}\"/></navPoint>\n")
        }
        out.append("</navMap>\n</ncx>\n")
        return out.toString()
    }

    /** One fixed layout page whose viewport matches its picture. */
    public fun fixedPageXhtml(
        title: String,
        language: String,
        imageHref: String,
        width: Int,
        height: Int,
    ): String {
        val lang = xmlEscape(language)
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<!DOCTYPE html>\n" +
            "<html xmlns=\"http://www.w3.org/1999/xhtml\" xml:lang=\"$lang\" lang=\"$lang\">\n" +
            "<head>\n<meta charset=\"UTF-8\"/>\n" +
            "<meta name=\"viewport\" content=\"width=$width, height=$height\"/>\n" +
            "<title>${xmlEscape(title)}</title>\n" +
            "<style>html, body { margin: 0; padding: 0; width: ${width}px; height: ${height}px; } " +
            "img { display: block; width: ${width}px; height: ${height}px; }</style>\n" +
            "</head>\n<body><img src=\"${xmlEscape(imageHref)}\" alt=\"\"/></body>\n</html>\n"
    }

    private fun dirAttribute(rightToLeft: Boolean): String = if (rightToLeft) " dir=\"rtl\"" else ""

    private fun page(
        language: String,
        title: String,
        css: String?,
        body: String,
        rightToLeft: Boolean = false,
    ): String {
        val lang = xmlEscape(language)
        val link = css?.let { "<link rel=\"stylesheet\" type=\"text/css\" href=\"$it\"/>" }.orEmpty()
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!DOCTYPE html>\n" +
            "<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\" " +
            "xml:lang=\"$lang\" lang=\"$lang\"${dirAttribute(rightToLeft)}>\n" +
            "<head><meta charset=\"UTF-8\"/><title>${xmlEscape(title)}</title>$link</head>\n<body>\n$body</body>\n</html>\n"
    }

    /** The opening of a chapter: the small line with its number, the name large, and a short rule. */
    public fun chapterOpenerHtml(label: String): String {
        val (eyebrow, name) = splitChapterLabel(label)
        val top = eyebrow?.let { "<p class=\"eyebrow\">${xmlEscape(it)}</p>\n" }.orEmpty()
        return "<header class=\"opener\">\n$top<h1 class=\"title\">${xmlEscape(name)}</h1>\n<hr class=\"orn\"/>\n</header>\n"
    }

    /** The paragraphs of a chapter: the first with a drop cap and no indent, a row of symbols as a scene break. */
    public fun chapterParagraphsHtml(paragraphs: List<String>): String {
        val out = StringBuilder()
        var first = true
        for (paragraph in paragraphs) {
            if (isSceneBreak(paragraph)) {
                out.append("<p class=\"break\">&#8258;</p>\n")
                continue
            }
            out.append(if (first) "<p class=\"first\">" else "<p>").append(xmlEscape(paragraph)).append("</p>\n")
            first = false
        }
        return out.toString()
    }

    /** One chapter of a novel as a reflowable page that starts on a new page with its opening. */
    public fun novelChapterXhtml(
        label: String,
        language: String,
        paragraphs: List<String>,
        rightToLeft: Boolean = false,
    ): String =
        page(
            language,
            label,
            "../style.css",
            "<section epub:type=\"chapter\" class=\"chapter\">\n" + chapterOpenerHtml(label) + chapterParagraphsHtml(paragraphs) +
                "</section>\n",
            rightToLeft,
        )

    /** The cover as the first page of a reflowing book. */
    public fun coverPageXhtml(
        title: String,
        language: String,
        imageHref: String,
        rightToLeft: Boolean = false,
    ): String =
        page(
            language,
            title,
            "../style.css",
            "<section epub:type=\"cover\" class=\"cover\"><img src=\"${xmlEscape(imageHref)}\" alt=\"${xmlEscape(title)}\"/></section>\n",
            rightToLeft,
        )

    /** The title page: the title, the author, the genres, the summary and where the book was made. */
    public fun titlePageXhtml(
        meta: ExportMetadata,
        madeWith: String = "Exported from Boundless",
    ): String {
        val body = StringBuilder("<section epub:type=\"titlepage\" class=\"front\">\n")
        body.append("<h1>${xmlEscape(meta.title)}</h1>\n<hr class=\"orn\"/>\n")
        meta.author
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { body.append("<p class=\"by\">${xmlEscape(it)}</p>\n") }
        val genres = meta.genres.map { it.trim() }.filter { it.isNotEmpty() }
        if (genres.isNotEmpty()) body.append("<p class=\"genres\">${xmlEscape(genres.joinToString("  \u00B7  "))}</p>\n")
        meta.summary
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { body.append("<p class=\"summary\">${xmlEscape(it)}</p>\n") }
        body.append("<p class=\"made\">${xmlEscape(madeWith)}</p>\n</section>\n")
        return page(meta.language, meta.title, "../style.css", body.toString(), meta.rightToLeft)
    }

    /** The contents as a page of the book, each chapter numbered and linked. */
    public fun contentsPageXhtml(
        title: String,
        language: String,
        heading: String,
        entries: List<EpubNavEntry>,
        rightToLeft: Boolean = false,
    ): String {
        val body = StringBuilder("<section epub:type=\"toc\" class=\"toc\">\n<h1>${xmlEscape(heading)}</h1>\n<hr class=\"orn\"/>\n<ol>\n")
        for ((i, entry) in entries.withIndex()) {
            body.append("<li><a href=\"${xmlEscape(entry.href)}\"><span class=\"n\">${i + 1}</span>${xmlEscape(entry.label)}</a></li>\n")
        }
        body.append("</ol>\n</section>\n")
        return page(language, title, "../style.css", body.toString(), rightToLeft)
    }

    private fun fixedCss(width: Int): String {
        val unit = width / FIXED_UNITS
        return "html, body { margin: 0; padding: 0; } " +
            "body { background: #f4efe6; color: #1d1b19; font-family: Georgia, 'Times New Roman', serif; " +
            "text-align: center; } .box { padding: ${unit * 18}px ${unit * 8}px 0; } " +
            "h1 { font-size: ${unit * 6}px; line-height: 1.15; margin: ${unit * 2}px 0; } " +
            ".eyebrow { font-size: ${unit * 2}px; letter-spacing: 0.22em; text-transform: uppercase; opacity: 0.6; margin: 0; } " +
            ".rule { width: ${unit * 8}px; margin: ${unit * 3}px auto; border-top: 2px solid #1d1b19; opacity: 0.45; } " +
            ".by { font-size: ${unit * 2}px; letter-spacing: 0.18em; text-transform: uppercase; opacity: 0.7; " +
            "margin: ${unit * 2}px 0 0; } " +
            ".genres { font-size: ${unit * 2}px; opacity: 0.6; margin: ${unit * 4}px 0 0; } " +
            ".summary { font-size: ${unit * 2}px; line-height: 1.5; font-style: italic; opacity: 0.85; " +
            "margin: ${unit * 5}px ${unit * 2}px 0; } " +
            ".made { font-size: ${unit}px; opacity: 0.5; margin: ${unit * 8}px 0 0; } " +
            "ol { list-style: none; margin: ${unit * 4}px 0 0; padding: 0; text-align: start; } " +
            "li { font-size: ${unit * 2}px; margin: ${unit * 2}px 0; } a { color: inherit; text-decoration: none; } " +
            ".n { display: inline-block; min-width: ${unit * 5}px; opacity: 0.55; }"
    }

    private fun fixedPage(
        title: String,
        language: String,
        width: Int,
        height: Int,
        body: String,
        rightToLeft: Boolean = false,
    ): String {
        val lang = xmlEscape(language)
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!DOCTYPE html>\n" +
            "<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\" " +
            "xml:lang=\"$lang\" lang=\"$lang\"${dirAttribute(rightToLeft)}>\n" +
            "<head>\n<meta charset=\"UTF-8\"/>\n<meta name=\"viewport\" content=\"width=$width, height=$height\"/>\n" +
            "<title>${xmlEscape(title)}</title>\n" +
            "<style>html, body { width: ${width}px; height: ${height}px; } ${fixedCss(width)}</style>\n" +
            "</head>\n<body>\n<div class=\"box\">\n$body</div>\n</body>\n</html>\n"
    }

    /** The title page of a fixed layout book, on a page the size of its pictures. */
    public fun fixedTitlePageXhtml(
        meta: ExportMetadata,
        width: Int,
        height: Int,
        madeWith: String = "Exported from Boundless",
    ): String {
        val body = StringBuilder("<h1>${xmlEscape(meta.title)}</h1>\n<div class=\"rule\"></div>\n")
        meta.author
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { body.append("<p class=\"by\">${xmlEscape(it)}</p>\n") }
        val genres = meta.genres.map { it.trim() }.filter { it.isNotEmpty() }
        if (genres.isNotEmpty()) body.append("<p class=\"genres\">${xmlEscape(genres.joinToString("  \u00B7  "))}</p>\n")
        meta.summary?.trim()?.takeIf { it.isNotEmpty() }?.let {
            val short = if (it.length > FIXED_SUMMARY_MAX) it.take(FIXED_SUMMARY_MAX).trimEnd() + "\u2026" else it
            body.append("<p class=\"summary\">${xmlEscape(short)}</p>\n")
        }
        body.append("<p class=\"made\">${xmlEscape(madeWith)}</p>\n")
        return fixedPage(meta.title, meta.language, width, height, body.toString(), meta.rightToLeft)
    }

    /** The contents of a fixed layout book as a page; [entries] link to files in the same folder as this page. */
    public fun fixedContentsPageXhtml(
        title: String,
        language: String,
        heading: String,
        entries: List<EpubNavEntry>,
        width: Int,
        height: Int,
        rightToLeft: Boolean = false,
    ): String {
        val body = StringBuilder("<h1>${xmlEscape(heading)}</h1>\n<div class=\"rule\"></div>\n<ol>\n")
        for ((i, entry) in entries.withIndex()) {
            body.append("<li><a href=\"${xmlEscape(entry.href)}\"><span class=\"n\">${i + 1}</span>${xmlEscape(entry.label)}</a></li>\n")
        }
        body.append("</ol>\n")
        return fixedPage(title, language, width, height, body.toString(), rightToLeft)
    }

    /** The page before a chapter of a fixed layout book: its number small, its name large. */
    public fun fixedChapterPageXhtml(
        label: String,
        language: String,
        width: Int,
        height: Int,
        rightToLeft: Boolean = false,
    ): String {
        val (eyebrow, name) = splitChapterLabel(label)
        val top = eyebrow?.let { "<p class=\"eyebrow\">${xmlEscape(it)}</p>\n" }.orEmpty()
        val body =
            "<div style=\"padding-top:${width / FIXED_UNITS * 14}px\">\n$top<h1>${xmlEscape(name)}</h1>\n" +
                "<div class=\"rule\"></div>\n</div>\n"
        return fixedPage(label, language, width, height, body, rightToLeft)
    }

    private val CHAPTER_LABEL =
        Regex("^((?:[A-Za-z.]+\\s*)?\\d+(?:\\.\\d+)?)\\s*[:\\-\u2013\u2014.]\\s*(.+)\$")

    private fun isXmlChar(c: Int): Boolean = c == TAB || c == LF || c == CR || c in SPACE until HIGH_BASE || c in PRIVATE_START..LAST_BMP

    private fun pad(
        value: Int,
        width: Int,
    ): String = value.toString().padStart(width, '0')

    private const val SCENE_BREAK_MAX = 12
    private const val FIXED_UNITS = 100
    private const val FIXED_SUMMARY_MAX = 600
    private const val AMP = 0x26
    private const val LT = 0x3C
    private const val GT = 0x3E
    private const val QUOTE = 0x22
    private const val APOS = 0x27
    private const val TAB = 0x9
    private const val LF = 0xA
    private const val CR = 0xD
    private const val SPACE = 0x20
    private const val HIGH_BASE = 0xD800
    private const val LOW_BASE = 0xDC00
    private const val PRIVATE_START = 0xE000
    private const val LAST_BMP = 0xFFFD
    private const val SUPPLEMENTARY_BASE = 0x10000
    private const val SURROGATE_SHIFT = 10
    private const val MAX_CODE_POINT = 0x10FFFF
    private const val MILLIS_PER_SECOND = 1000L
    private const val SECONDS_PER_DAY = 86_400L
    private const val SECONDS_PER_HOUR = 3600
    private const val SECONDS_PER_MINUTE = 60
    private const val DAYS_TO_ERA_START = 719_468L
    private const val DAYS_PER_ERA = 146_097L
    private const val DAYS_PER_4_YEARS = 1460L
    private const val DAYS_PER_100_YEARS = 36_524L
    private const val DAYS_PER_YEAR = 365L
}
