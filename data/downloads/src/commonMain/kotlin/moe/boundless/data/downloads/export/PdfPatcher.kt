package moe.boundless.data.downloads.export

import moe.boundless.core.model.export.ExportMarkup
import okio.FileHandle

/** A PDF to read from without holding all of it. */
internal interface PdfSource {
    val size: Long

    /** Up to [length] bytes from [offset]; fewer at the end of the file. */
    fun read(
        offset: Long,
        length: Int,
    ): ByteArray
}

internal class FilePdfSource(
    private val handle: FileHandle,
) : PdfSource {
    override val size: Long get() = handle.size()

    override fun read(
        offset: Long,
        length: Int,
    ): ByteArray {
        val count = minOf(length.toLong(), size - offset).toInt().coerceAtLeast(0)
        val buffer = ByteArray(count)
        var done = 0
        while (done < count) {
            val got = handle.read(offset + done, buffer, done, count - done)
            if (got <= 0) break
            done += got
        }
        return if (done == count) buffer else buffer.copyOf(done)
    }
}

internal class MemoryPdfSource(
    private val bytes: ByteArray,
) : PdfSource {
    override val size: Long get() = bytes.size.toLong()

    override fun read(
        offset: Long,
        length: Int,
    ): ByteArray {
        val from = offset.toInt().coerceIn(0, bytes.size)
        return bytes.copyOfRange(from, minOf(bytes.size, from + length))
    }
}

/** An entry of the bookmark panel: a name and the page (counting from 0) it goes to. */
internal class PdfOutlineEntry(
    val title: String,
    val page: Int,
)

internal enum class PageLabelStyle(
    val key: String?,
) {
    None(null),
    Decimal("D"),
    RomanLower("r"),
}

/** From [firstPage] on (counting from 0) pages are numbered in [style], after an optional [prefix], starting at [start]. */
internal class PageLabelRange(
    val firstPage: Int,
    val style: PageLabelStyle,
    val prefix: String? = null,
    val start: Int = 1,
)

/** A clickable area of [page] that goes to [targetPage]; the area is in PDF units, from the bottom left of the page. */
internal class PdfLink(
    val page: Int,
    val left: Double,
    val bottom: Double,
    val right: Double,
    val top: Double,
    val targetPage: Int,
)

/** What is added to a finished PDF. */
internal class PdfPatch(
    val title: String,
    val author: String?,
    val subject: String?,
    val keywords: String?,
    val language: String?,
    val rightToLeft: Boolean,
    val outline: List<PdfOutlineEntry>,
    val labels: List<PageLabelRange>,
    val links: List<PdfLink>,
    val nowEpochMillis: Long,
)

/**
 * Adds what the platforms' own PDF writers cannot to a finished PDF, as an incremental update appended to the file: the document
 * details, a bookmark panel, page numbers as a book has them (roman for the front, then 1), links from the contents page, and the
 * direction the pages are read. Android's `PdfDocument` and Core Graphics both write a classic cross reference table, which is what
 * this reads; a file written another way is left as it is (the update is null) and the export goes on without these.
 */
internal object PdfPatcher {
    /** The bytes to append to the file, or null when the file is not one this can update. */
    fun update(
        source: PdfSource,
        patch: PdfPatch,
    ): ByteArray? =
        try {
            build(source, patch)
        } catch (_: IndexOutOfBoundsException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    internal class Index(
        val size: Int,
        val offsets: Map<Int, Long>,
        val generations: Map<Int, Int>,
        val trailer: PdfDict,
        val startXref: Long,
    )

    private fun build(
        source: PdfSource,
        patch: PdfPatch,
    ): ByteArray? {
        val index = readIndex(source) ?: return null
        val rootRef = index.trailer.ref("Root") ?: return null
        val catalog = readDict(source, index, rootRef.number) ?: return null
        val pagesRoot = catalog.ref("Pages") ?: return null
        val pages = ArrayList<Int>()
        if (!collectPages(source, index, pagesRoot.number, pages, HashSet(), 0)) return null
        if (pages.isEmpty()) return null

        val writer = UpdateWriter(source.size, index)

        fun pageRef(page: Int): PdfRef =
            PdfRef(
                pages[page.coerceIn(0, pages.lastIndex)],
                index.generations[pages[page.coerceIn(0, pages.lastIndex)]] ?: 0,
            )

        fun destination(page: Int): PdfArray =
            PdfArray(listOf(pageRef(page), PdfName("XYZ"), PdfKeyword("null"), PdfKeyword("null"), PdfKeyword("null")))

        var newCatalog = catalog

        // The bookmark panel.
        val entries = patch.outline.filter { it.page in pages.indices }
        if (entries.isNotEmpty()) {
            val root = writer.allocate()
            val items = entries.map { writer.allocate() }
            for ((i, entry) in entries.withIndex()) {
                val dict = LinkedHashMap<String, PdfValue>()
                dict["Title"] = PdfString(PdfText.of(entry.title))
                dict["Parent"] = PdfRef(root)
                if (i > 0) dict["Prev"] = PdfRef(items[i - 1])
                if (i < entries.lastIndex) dict["Next"] = PdfRef(items[i + 1])
                dict["Dest"] = destination(entry.page)
                writer.put(items[i], PdfDict(dict))
            }
            writer.put(
                root,
                PdfDict(
                    linkedMapOf(
                        "Type" to PdfName("Outlines"),
                        "First" to PdfRef(items.first()),
                        "Last" to PdfRef(items.last()),
                        "Count" to PdfNumber(items.size.toString()),
                    ),
                ),
            )
            newCatalog = newCatalog.with("Outlines", PdfRef(root))
            if (catalog.name("PageMode") == null || catalog.name("PageMode") == "UseNone") {
                newCatalog = newCatalog.with("PageMode", PdfName("UseOutlines"))
            }
        }

        // Page numbers as a book has them.
        val ranges = patch.labels.filter { it.firstPage in pages.indices }.sortedBy { it.firstPage }
        if (ranges.isNotEmpty()) {
            val nums = ArrayList<PdfValue>()
            for (range in ranges) {
                nums += PdfNumber(range.firstPage.toString())
                val label = LinkedHashMap<String, PdfValue>()
                range.style.key?.let { label["S"] = PdfName(it) }
                range.prefix?.let { label["P"] = PdfString(PdfText.of(it)) }
                if (range.start != 1) label["St"] = PdfNumber(range.start.toString())
                nums += PdfDict(label)
            }
            newCatalog = newCatalog.with("PageLabels", PdfDict(linkedMapOf("Nums" to PdfArray(nums))))
        }

        // Which way the pages are read, and a window title that is the book's.
        val preferences = LinkedHashMap<String, PdfValue>()
        when (val existing = catalog["ViewerPreferences"]) {
            is PdfDict -> {
                preferences.putAll(existing.entries)
            }

            is PdfRef -> {
                readDict(source, index, existing.number)?.let { preferences.putAll(it.entries) }
            }

            else -> {}
        }
        preferences["Direction"] = PdfName(if (patch.rightToLeft) "R2L" else "L2R")
        preferences["DisplayDocTitle"] = PdfKeyword("true")
        newCatalog = newCatalog.with("ViewerPreferences", PdfDict(preferences))
        patch.language?.takeIf { it.isNotBlank() && it != "und" }?.let { newCatalog = newCatalog.with("Lang", PdfString(PdfText.of(it))) }
        writer.replace(rootRef.number, newCatalog)

        // Links from the contents page to the chapters.
        val byPage = patch.links.filter { it.page in pages.indices && it.targetPage in pages.indices }.groupBy { it.page }
        for ((page, links) in byPage) {
            val pageNumber = pages[page]
            val pageDict = readDict(source, index, pageNumber) ?: continue
            val existing =
                when (val value = pageDict["Annots"]) {
                    null -> emptyList()
                    is PdfArray -> value.items
                    else -> continue
                }
            val annotations = ArrayList(existing)
            for (link in links) {
                val number = writer.allocate()
                writer.put(
                    number,
                    PdfDict(
                        linkedMapOf(
                            "Type" to PdfName("Annot"),
                            "Subtype" to PdfName("Link"),
                            "Rect" to
                                PdfArray(listOf(link.left, link.bottom, link.right, link.top).map { PdfNumber(numberText(it)) }),
                            "Border" to PdfArray(listOf(PdfNumber("0"), PdfNumber("0"), PdfNumber("0"))),
                            "Dest" to destination(link.targetPage),
                        ),
                    ),
                )
                annotations += PdfRef(number)
            }
            writer.replace(pageNumber, pageDict.with("Annots", PdfArray(annotations)))
        }

        // The document details.
        val info = LinkedHashMap<String, PdfValue>()
        index.trailer.ref("Info")?.let { ref -> readDict(source, index, ref.number)?.let { info.putAll(it.entries) } }
        info["Title"] = PdfString(PdfText.of(patch.title))
        patch.author?.takeIf { it.isNotBlank() }?.let { info["Author"] = PdfString(PdfText.of(it)) }
        patch.subject?.takeIf { it.isNotBlank() }?.let { info["Subject"] = PdfString(PdfText.of(it.take(SUBJECT_LENGTH))) }
        patch.keywords?.takeIf { it.isNotBlank() }?.let { info["Keywords"] = PdfString(PdfText.of(it)) }
        info["Producer"] = PdfString("(Boundless)")
        if (info["CreationDate"] == null) info["CreationDate"] = PdfString("(${date(patch.nowEpochMillis)})")
        info["ModDate"] = PdfString("(${date(patch.nowEpochMillis)})")
        val infoNumber = writer.allocate()
        writer.put(infoNumber, PdfDict(info))

        return writer.finish(rootRef, PdfRef(infoNumber), index.trailer["ID"], index.startXref)
    }

    /** Appends objects after the end of the file and the cross reference section that lists them. */
    private class UpdateWriter(
        private val originalSize: Long,
        private val index: Index,
    ) {
        private var next = index.size
        private val bodies = LinkedHashMap<Int, PdfValue>()

        fun allocate(): Int = next++

        fun put(
            number: Int,
            value: PdfValue,
        ) {
            bodies[number] = value
        }

        fun replace(
            number: Int,
            value: PdfValue,
        ) {
            bodies[number] = value
        }

        fun finish(
            root: PdfRef,
            info: PdfRef,
            id: PdfValue?,
            previous: Long,
        ): ByteArray {
            val out = StringBuilder()
            val offsets = HashMap<Int, Long>()
            // A new line first, in case the file ended without one.
            out.append('\n')
            for ((number, value) in bodies) {
                offsets[number] = originalSize + out.length
                out
                    .append(number)
                    .append(' ')
                    .append(index.generations[number] ?: 0)
                    .append(" obj\n")
                value.write(out)
                out.append("\nendobj\n")
            }
            val xref = originalSize + out.length
            out.append("xref\n")
            val numbers = offsets.keys.sorted()
            var i = 0
            while (i < numbers.size) {
                var j = i
                while (j + 1 < numbers.size && numbers[j + 1] == numbers[j] + 1) j++
                out
                    .append(numbers[i])
                    .append(' ')
                    .append(j - i + 1)
                    .append('\n')
                for (k in i..j) {
                    val number = numbers[k]
                    out.append(offsets.getValue(number).toString().padStart(OFFSET_DIGITS, '0')).append(' ')
                    out.append((index.generations[number] ?: 0).toString().padStart(GENERATION_DIGITS, '0')).append(" n \n")
                }
                i = j + 1
            }
            val trailer = LinkedHashMap<String, PdfValue>()
            trailer["Size"] = PdfNumber(next.toString())
            trailer["Root"] = root
            trailer["Info"] = info
            trailer["Prev"] = PdfNumber(previous.toString())
            if (id != null) trailer["ID"] = id
            out.append("trailer\n")
            PdfDict(trailer).write(out)
            out.append("\nstartxref\n").append(xref).append("\n%%EOF\n")
            return out.toString().encodeLatin1()
        }
    }

    private fun numberText(value: Double): String {
        val rounded = kotlin.math.round(value * 100.0) / 100.0
        val text = rounded.toString()
        return if (text.endsWith(".0")) text.dropLast(2) else text
    }

    private fun date(epochMillis: Long): String {
        val t = ExportMarkup.utcFields(epochMillis)

        fun two(v: Int) = v.toString().padStart(2, '0')
        return "D:${t.year.toString().padStart(4, '0')}${two(t.month)}${two(t.day)}${two(t.hour)}${two(t.minute)}${two(t.second)}Z"
    }

    // ---- Reading ---------------------------------------------------------------------------------------------------------------

    internal fun readIndex(source: PdfSource): Index? {
        val tailLength = minOf(source.size, TAIL_BYTES.toLong()).toInt()
        val tail = source.read(source.size - tailLength, tailLength)
        val text = tail.decodeLatin1(0, tail.size)
        val marker = text.lastIndexOf("startxref")
        if (marker < 0) return null
        val startXref = PdfReader(tail, marker + "startxref".length).word()?.toLongOrNull() ?: return null

        val offsets = HashMap<Int, Long>()
        val generations = HashMap<Int, Int>()
        val seen = HashSet<Int>()
        var trailer: PdfDict? = null
        var at = startXref
        var guard = 0
        while (at >= 0 && guard++ < MAX_SECTIONS) {
            val section = readXrefSection(source, at, offsets, generations, seen) ?: return null
            if (section["XRefStm"] != null) return null
            if (trailer == null) trailer = section
            at = (section["Prev"] as? PdfNumber)?.raw?.toLongOrNull() ?: -1
        }
        val size = (trailer?.get("Size") as? PdfNumber)?.int ?: return null
        return Index(size, offsets, generations, trailer, startXref)
    }

    // Reads one section of the table into the maps, a number already seen keeping its newer entry, and returns its trailer.
    private fun readXrefSection(
        source: PdfSource,
        offset: Long,
        offsets: MutableMap<Int, Long>,
        generations: MutableMap<Int, Int>,
        seen: MutableSet<Int>,
    ): PdfDict? {
        var length = FIRST_CHUNK
        var bytes: ByteArray
        while (true) {
            bytes = source.read(offset, length)
            val text = bytes.decodeLatin1(0, bytes.size)
            if (text.contains("trailer") || bytes.size < length || length >= MAX_XREF_BYTES) break
            length *= 2
        }
        val reader = PdfReader(bytes)
        if (reader.word() != "xref") return null
        while (true) {
            val next = reader.word(peek = true) ?: return null
            if (next == "trailer") {
                reader.word()
                break
            }
            val start = reader.word()?.toIntOrNull() ?: return null
            val count = reader.word()?.toIntOrNull() ?: return null
            for (i in 0 until count) {
                val entryOffset = reader.word()?.toLongOrNull() ?: return null
                val generation = reader.word()?.toIntOrNull() ?: return null
                val kind = reader.word() ?: return null
                val number = start + i
                if (seen.add(number) && kind == "n") {
                    offsets[number] = entryOffset
                    generations[number] = generation
                }
            }
        }
        return reader.readValue() as? PdfDict
    }

    // The object at its place in the file, read from its number up to its end.
    internal fun readObject(
        source: PdfSource,
        index: Index,
        number: Int,
    ): PdfValue? {
        val offset = index.offsets[number] ?: return null
        var length = FIRST_CHUNK
        var bytes: ByteArray
        while (true) {
            bytes = source.read(offset, length)
            if (endOf(bytes) >= 0 || bytes.size < length || length >= MAX_OBJECT_BYTES) break
            length *= 2
        }
        val reader = PdfReader(bytes)
        if (reader.word()?.toIntOrNull() != number) return null
        reader.word()
        if (reader.word() != "obj") return null
        return reader.readValue()
    }

    internal fun readDict(
        source: PdfSource,
        index: Index,
        number: Int,
    ): PdfDict? = readObject(source, index, number) as? PdfDict

    private fun endOf(bytes: ByteArray): Int {
        val word = "endobj"
        var i = 0
        while (i + word.length <= bytes.size) {
            var match = true
            for (k in word.indices) {
                if (bytes[i + k].toInt() != word[k].code) {
                    match = false
                    break
                }
            }
            if (match) return i
            i++
        }
        return -1
    }

    // The page objects below [number] in order, the leaves of the tree.
    internal fun collectPages(
        source: PdfSource,
        index: Index,
        number: Int,
        out: MutableList<Int>,
        visited: MutableSet<Int>,
        depth: Int,
    ): Boolean {
        if (depth > MAX_TREE_DEPTH || !visited.add(number)) return false
        val node = readDict(source, index, number) ?: return false
        val kids = node["Kids"]
        if (kids == null) {
            out += number
            return true
        }
        val items =
            when (kids) {
                is PdfArray -> kids.items
                is PdfRef -> (readObject(source, index, kids.number) as? PdfArray)?.items ?: return false
                else -> return false
            }
        for (kid in items) {
            val ref = kid as? PdfRef ?: return false
            if (!collectPages(source, index, ref.number, out, visited, depth + 1)) return false
        }
        return true
    }

    private const val TAIL_BYTES = 2048
    private const val FIRST_CHUNK = 64 * 1024
    private const val MAX_XREF_BYTES = 64 * 1024 * 1024
    private const val MAX_OBJECT_BYTES = 32 * 1024 * 1024
    private const val MAX_SECTIONS = 32
    private const val MAX_TREE_DEPTH = 32
    private const val OFFSET_DIGITS = 10
    private const val GENERATION_DIGITS = 5
    private const val SUBJECT_LENGTH = 400
}
