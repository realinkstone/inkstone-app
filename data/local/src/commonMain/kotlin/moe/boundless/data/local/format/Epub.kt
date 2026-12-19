package moe.boundless.data.local.format

/** One chapter of a book: the author's own chapter where the book names them, otherwise a spine document, in reading order. */
public data class EpubChapter(
    val title: String,
    val text: String,
)

/** What an EPUB holds: its details and its chapters in reading order. */
public data class EpubBook(
    val title: String?,
    val author: String?,
    val summary: String?,
    /** The chapters found by [EpubChapterDetector]: the table of contents where the book has one, its own structure where it does not. */
    val chapters: List<EpubChapter>,
    /** The path inside the archive of the cover picture, best guess first, or null when the book declares none. */
    val coverPath: String?,
) {
    /** The whole book as one text, each chapter under its title (not said twice when the text already opens with it). */
    public fun joinedText(): String =
        chapters.joinToString("\n\n\n") { if (it.text.startsWith(it.title)) it.text else "${it.title}\n\n${it.text}" }
}

/** An EPUB that cannot be imported, with the sentence to show. */
public class EpubException(
    message: String,
) : Exception(message)

/**
 * A walk of the EPUB package as the specification lays it out: `META-INF/container.xml` names the package document (never assumed to
 * be `OEBPS/content.opf`), whose manifest and spine give the author's own document order, which every reader trusts over any file
 * name. The chapters come from the book's table of contents (the EPUB 3 navigation document or the EPUB 2 NCX, links into the middle
 * of a file included), and where it has none from its own structure (see [EpubChapterDetector]). A book with copy protection is
 * refused whole; one that only scrambles its fonts is not. A spine item that is missing or unreadable is skipped, since the rest is
 * still worth having.
 */
public object EpubReader {
    public fun read(archive: Archive): EpubBook {
        val pkg = open(archive)
        val items = pkg.items
        val spinePaths = pkg.spinePaths
        val names = pkg.names
        val navPath = pkg.navPath
        val toc = readToc(archive, names, items, navPath, pkg.tocId, pkg.spineIndex)
        val wanted = HashMap<Int, MutableSet<String>>()
        for (entry in toc) entry.fragment?.let { wanted.getOrPut(entry.docIndex) { HashSet() } += it }

        val docs = ArrayList<EpubDocText>()
        spinePaths.forEachIndexed { index, path ->
            // A document that is missing or unreadable keeps its place, so the contents still point at the right documents.
            // The contents page lists the chapters; it is not one of them.
            if ((path == navPath && toc.size >= 2) || archive.read(path) == null) {
                docs += EpubDocText.Empty
                return@forEachIndexed
            }
            docs +=
                try {
                    val document = Markup.parse(archive.read(path)!!.decodeToString())
                    BlockText.extract(document.first("body") ?: document, wanted[index].orEmpty())
                } catch (_: Exception) {
                    // One damaged chapter does not cost the book.
                    EpubDocText.Empty
                }
        }
        val chapters = EpubChapterDetector.detect(docs, toc)

        return EpubBook(
            pkg.metadata("title"),
            pkg.metadata("creator"),
            pkg.metadata("description"),
            chapters,
            coverOf(archive, names, pkg.opf, pkg.opfDir, items, pkg.spine),
        )
    }

    /**
     * The book as pictures when it is made of them (manga, comics, picture books), else null. Its pages are spine documents that hold
     * little but a picture (an `img`, an SVG `image` or an element with a background picture), or the package says the layout is
     * fixed; a book with text chapters, illustrated or not, is never one. One document may hold every page, as a strip does. The
     * chapters follow the contents, down to the place in a document an entry points at, and are empty when the book has none worth
     * splitting on. Reading stops early on a book that is plainly text, so asking of a long novel is cheap.
     */
    public fun pictures(archive: Archive): EpubPictureBook? {
        val pkg = open(archive)
        val fixed = pkg.isFixedLayout()
        val toc = readToc(archive, pkg.names, pkg.items, pkg.navPath, pkg.tocId, pkg.spineIndex)
        val wanted = HashMap<Int, MutableSet<String>>()
        for (entry in toc) entry.fragment?.let { wanted.getOrPut(entry.docIndex) { HashSet() } += it }
        val sheets = HashMap<String, List<CssRule>>()

        val docPages = ArrayList<List<String>>()
        val docOffsets = ArrayList<Map<String, Int>>()
        var total = 0
        var textDocs = 0
        pkg.spinePaths.forEachIndexed { index, path ->
            val document =
                try {
                    if (path == pkg.navPath) null else archive.read(path)?.let { Markup.parse(it.decodeToString()) }
                } catch (_: Exception) {
                    null
                }
            if (document == null) {
                docPages.add(emptyList())
                docOffsets.add(emptyMap())
                return@forEachIndexed
            }
            val dir = dirOf(path)
            val body = document.first("body") ?: document
            val rules = styleRules(archive, pkg.names, document, dir, sheets)
            val scan = EpubPictureScan.scan(body, wanted[index].orEmpty(), rules) { pictureAt(pkg.names, dir, it) }
            val hasText = BlockText.of(body).length >= TEXT_PAGE_CHARS
            if (scan.pictures.isNotEmpty() && (fixed || !hasText)) {
                docPages.add(scan.pictures)
                docOffsets.add(scan.idOffsets)
                total += scan.pictures.size
            } else {
                docPages.add(emptyList())
                docOffsets.add(emptyMap())
                if (hasText) textDocs++
            }
            if (!fixed && textDocs > MAX_TEXT_DOCS) return null
        }
        if (total < 2 || (!fixed && textDocs * 4 > total)) return null

        val firstPageOf = ArrayList<Int>(docPages.size)
        var before = 0
        for (pages in docPages) {
            firstPageOf += before
            before += pages.size
        }
        val entries =
            toc.map { entry ->
                val inside = entry.fragment?.let { docOffsets[entry.docIndex][it] } ?: 0
                EpubPictureChapter(entry.title, firstPageOf[entry.docIndex] + minOf(inside, docPages[entry.docIndex].size))
            }
        return EpubPictureBook(
            pkg.metadata("title"),
            pkg.metadata("creator"),
            pkg.metadata("description"),
            docPages.flatten(),
            EpubPictureChapters.split(entries, total),
        )
    }

    // The path in the archive of the raster picture an address in a document at [baseDir] names, or null when it names none.
    private fun pictureAt(
        names: List<String>,
        baseDir: String,
        ref: String,
    ): String? {
        if (ref.isEmpty() || URI_SCHEME.containsMatchIn(ref)) return null
        val path = resolve(names, baseDir, ref)
        return path.takeIf { it in names && FormatDetection.hasImageExtension(it) }
    }

    // The rules that paint a background picture in a document: its own style blocks and the style sheets it links. A sheet is read once
    // however many documents link it; its pictures are addresses relative to the sheet.
    private fun styleRules(
        archive: Archive,
        names: List<String>,
        document: Element,
        dir: String,
        sheets: MutableMap<String, List<CssRule>>,
    ): List<CssRule> {
        val rules = ArrayList<CssRule>()
        for (link in document.all("link")) {
            val href = link.attribute("href") ?: continue
            if (link.attribute("rel")?.lowercase()?.contains("stylesheet") != true || URI_SCHEME.containsMatchIn(href)) continue
            val sheet = resolve(names, dir, href)
            rules +=
                sheets.getOrPut(sheet) {
                    archive
                        .read(sheet)
                        ?.let { bytes ->
                            Css.rules(bytes.decodeToString()) { pictureAt(names, dirOf(sheet), it) }
                        }.orEmpty()
                }
        }
        for (style in document.all("style")) {
            val text = style.children.filterIsInstance<Text>().joinToString("") { it.text }
            rules += Css.rules(text) { pictureAt(names, dir, it) }
        }
        return rules
    }

    // The package document, opened: what both reads of a book start from. A book with copy protection is refused here.
    private fun open(archive: Archive): Pkg {
        archive.read("META-INF/encryption.xml")?.let {
            if (isCopyProtected(it)) throw EpubException("This EPUB is copy-protected and can't be imported.")
        }
        val names = archive.names()
        val container =
            archive.read("META-INF/container.xml") ?: throw EpubException("This EPUB is missing its container.xml and cannot be read.")
        val declared =
            Markup.parse(container.decodeToString()).first("rootfile")?.attribute("full-path")
                ?: throw EpubException("This EPUB has no readable package document.")
        val opfPath = resolve(names, "", declared)
        val opf =
            Markup.parse(
                (archive.read(opfPath) ?: throw EpubException("This EPUB has no readable package document.")).decodeToString(),
            )
        val opfDir = dirOf(opfPath)

        val items = LinkedHashMap<String, Item>()
        for (item in opf.all("item")) {
            val id = item.attribute("id") ?: continue
            val href = item.attribute("href") ?: continue
            items[id] = Item(resolve(names, opfDir, href), item.attribute("media-type"), item.attribute("properties").orEmpty())
        }
        val spine = opf.all("itemref").mapNotNull { it.attribute("idref") }
        val spinePaths = spine.mapNotNull { items[it]?.path }
        val spineIndex = HashMap<String, Int>()
        spinePaths.forEachIndexed { index, path -> if (path !in spineIndex) spineIndex[path] = index }
        val navPath = items.values.firstOrNull { "nav" in it.properties.split(' ') }?.path
        return Pkg(names, opf, opfDir, items, spine, spinePaths, spineIndex, navPath, opf.first("spine")?.attribute("toc"))
    }

    private class Pkg(
        val names: List<String>,
        val opf: Element,
        val opfDir: String,
        val items: Map<String, Item>,
        /** The idrefs of the spine, in reading order. */
        val spine: List<String>,
        /** The archive paths of the spine documents, in reading order. */
        val spinePaths: List<String>,
        val spineIndex: Map<String, Int>,
        val navPath: String?,
        val tocId: String?,
    ) {
        fun metadata(name: String): String? =
            opf
                .first(name)
                ?.innerText
                ?.trim()
                ?.ifEmpty { null }

        // Pages that are laid out as pictures: the EPUB 3 rendition says so, or the Kindle style flag does. A `meta` has no children
        // in the tree, so the rendition's value is the text right after it.
        fun isFixedLayout(): Boolean {
            val children = opf.first("metadata")?.children ?: return false
            for ((index, node) in children.withIndex()) {
                if (node !is Element || node.name != "meta") continue
                if (node.attribute("name") == "fixed-layout" && node.attribute("content") == "true") return true
                val value = (children.getOrNull(index + 1) as? Text)?.text?.trim()
                if (node.attribute("property") == "rendition:layout" && value == "pre-paginated") return true
            }
            return false
        }
    }

    private class Item(
        val path: String,
        val mediaType: String?,
        val properties: String,
    )

    // A spine document with this much text is a page of reading, not a page of a picture book.
    private const val TEXT_PAGE_CHARS = 120
    private const val MAX_TEXT_DOCS = 12
    private val URI_SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
    private val WHITE_SPACE = Regex("""\s+""")
    private val FONT_OBFUSCATION =
        setOf("http://www.idpf.org/2008/embedding", "http://ns.adobe.com/pdf/enc#RC")

    // A book whose only encryption scrambles its embedded fonts (a common, harmless thing: Calibre and several stores do it) has
    // readable text. Anything else, or a file that says nothing it declares, is copy protection.
    private fun isCopyProtected(encryption: ByteArray): Boolean {
        val entries =
            try {
                Markup.parse(encryption.decodeToString()).all("encrypteddata")
            } catch (_: Exception) {
                return true
            }
        if (entries.isEmpty()) return true
        return entries.any { entry -> entry.first("encryptionmethod")?.attribute("algorithm") !in FONT_OBFUSCATION }
    }

    // The book's table of contents as entries pointing at spine documents: the EPUB 3 navigation document when it lists at least two
    // chapters, otherwise the EPUB 2 NCX. Empty when there is neither. A broken contents page only means the chapters are found another way.
    private fun readToc(
        archive: Archive,
        names: List<String>,
        items: Map<String, Item>,
        navPath: String?,
        tocId: String?,
        spineIndex: Map<String, Int>,
    ): List<EpubTocEntry> {
        fun resolveAll(
            baseDir: String,
            links: List<Pair<String, String>>,
        ): List<EpubTocEntry> =
            links.mapNotNull { (title, href) ->
                if (URI_SCHEME.containsMatchIn(href)) return@mapNotNull null
                val pathPart = href.substringBefore('#')
                if (pathPart.isEmpty()) return@mapNotNull null
                val docIndex = spineIndex[resolve(names, baseDir, pathPart)] ?: return@mapNotNull null
                val raw = if ('#' in href) href.substringAfter('#') else ""
                EpubTocEntry(title, docIndex, raw.takeIf { it.isNotEmpty() }?.let { percentDecode(it) ?: it })
            }

        try {
            if (navPath != null) {
                val document = archive.read(navPath)?.let { Markup.parse(it.decodeToString()) }
                val navs = document?.all("nav").orEmpty()
                val nav = navs.firstOrNull { isTocNav(it) } ?: navs.firstOrNull()
                if (nav != null) {
                    val entries =
                        resolveAll(
                            dirOf(navPath),
                            nav.all("a").mapNotNull { a -> a.attribute("href")?.let { tidy(a.innerText) to it } },
                        )
                    if (entries.size >= 2) return entries
                }
            }
            val ncx =
                (tocId?.let { items[it] } ?: items.values.firstOrNull { it.mediaType == "application/x-dtbncx+xml" })
                    ?.takeIf { it.path in names }
            if (ncx != null) {
                val document = Markup.parse(archive.read(ncx.path)!!.decodeToString())
                return resolveAll(
                    dirOf(ncx.path),
                    document.all("navpoint").mapNotNull { point ->
                        val src = point.child("content")?.attribute("src") ?: return@mapNotNull null
                        tidy(point.child("navlabel")?.innerText.orEmpty()) to src
                    },
                )
            }
        } catch (_: Exception) {
            // The chapters are found another way.
        }
        return emptyList()
    }

    private fun isTocNav(nav: Element): Boolean =
        nav.attribute("type")?.split(WHITE_SPACE)?.contains("toc") == true ||
            nav.attribute("role")?.split(WHITE_SPACE)?.contains("doc-toc") == true

    private fun tidy(raw: String): String = raw.replace(WHITE_SPACE, " ").trim()

    // The cover candidates, best first, the first that is a real picture in the archive wins: an item flagged cover-image, the
    // `cover` meta, the guide's cover reference, an item named cover, and the first picture of the first spine page.
    private fun coverOf(
        archive: Archive,
        names: List<String>,
        opf: Element,
        opfDir: String,
        items: Map<String, Item>,
        spine: List<String>,
    ): String? {
        val candidates = LinkedHashSet<String>()
        for (item in items.values) if ("cover-image" in item.properties.split(' ')) candidates += item.path
        val metaCover = opf.all("meta").firstOrNull { it.attribute("name") == "cover" }?.attribute("content")
        if (metaCover != null) {
            val byId = items[metaCover]
            if (byId != null) {
                candidates += byId.path
            } else {
                val wanted = baseName(stripSuffix(metaCover))
                for (item in items.values) if (baseName(item.path) == wanted) candidates += item.path
            }
        }
        val guide = opf.all("reference").firstOrNull { it.attribute("type")?.lowercase() == "cover" }?.attribute("href")
        if (guide != null) {
            val path = resolve(names, opfDir, guide)
            if (FormatDetection.hasImageExtension(
                    path,
                )
            ) {
                candidates += path
            } else {
                firstImageIn(archive, names, path)?.let { candidates += it }
            }
        }
        for ((id, item) in items) {
            if ((id.lowercase() == "cover" || baseName(item.path).contains("cover", ignoreCase = true)) &&
                isRaster(item)
            ) {
                candidates += item.path
            }
        }
        spine.firstNotNullOfOrNull { items[it] }?.let { first -> firstImageIn(archive, names, first.path)?.let { candidates += it } }

        val rasters =
            items.values
                .filter { isRaster(it) }
                .map { it.path }
                .toSet()
        return candidates.firstOrNull { (it in rasters || FormatDetection.hasImageExtension(it)) && it in names }
    }

    private fun isRaster(item: Item): Boolean {
        val type = item.mediaType?.lowercase()
        if (type != null && type.startsWith("image/")) return !type.contains("svg")
        return FormatDetection.hasImageExtension(item.path)
    }

    private val IMG_SRC =
        Regex(
            """<img\b[^>]*?\ssrc\s*=\s*["']([^"']+)["']|<image\b[^>]*?\s(?:xlink:)?href\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )

    private fun firstImageIn(
        archive: Archive,
        names: List<String>,
        htmlPath: String,
    ): String? {
        val html = archive.read(htmlPath)?.decodeToString() ?: return null
        val match = IMG_SRC.find(html) ?: return null
        val src = match.groupValues[1].ifEmpty { match.groupValues[2] }
        if (src.isEmpty() || src.startsWith("data:")) return null
        return resolve(names, dirOf(htmlPath), src)
    }

    private fun baseName(path: String): String = path.substringAfterLast('/')

    private fun dirOf(path: String): String = if ('/' in path) path.substringBeforeLast('/') else ""

    private fun stripSuffix(href: String): String = href.substringBefore('#').substringBefore('?')

    // An OPF href is URL encoded while archive entries are written under their raw names, so the raw spelling is tried first, then
    // the percent decoded one; when neither is there the raw one is returned.
    private fun resolve(
        names: List<String>,
        baseDir: String,
        href: String,
    ): String {
        val plain = stripSuffix(href)
        val raw = joinPath(baseDir, plain)
        if (raw in names) return raw
        val decoded = joinPath(baseDir, decodeSegments(plain))
        return if (decoded != raw && decoded in names) decoded else raw
    }

    private fun joinPath(
        baseDir: String,
        relative: String,
    ): String {
        val combined = if (baseDir.isEmpty()) relative else "$baseDir/$relative"
        val resolved = ArrayList<String>()
        for (segment in combined.split('/')) {
            if (segment.isEmpty() || segment == ".") continue
            if (segment == "..") {
                if (resolved.isNotEmpty()) resolved.removeAt(resolved.lastIndex)
            } else {
                resolved += segment
            }
        }
        return resolved.joinToString("/")
    }

    private fun decodeSegments(path: String): String =
        path.split('/').joinToString("/") { segment ->
            val decoded = percentDecode(segment)
            if (decoded == null || decoded == ".." || '/' in decoded || '\\' in decoded) segment else decoded
        }

    private fun percentDecode(segment: String): String? {
        if ('%' !in segment) return segment
        val bytes = ArrayList<Byte>()
        var i = 0
        while (i < segment.length) {
            val c = segment[i]
            if (c == '%') {
                if (i + 3 > segment.length) return null
                val value = segment.substring(i + 1, i + 3).toIntOrNull(16) ?: return null
                bytes += value.toByte()
                i += 3
            } else {
                bytes.addAll(c.toString().encodeToByteArray().toList())
                i++
            }
        }
        return bytes.toByteArray().decodeToString()
    }
}
