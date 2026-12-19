package moe.boundless.data.downloads.export

import moe.boundless.core.model.export.ExportException
import moe.boundless.core.model.export.ExportMarkup
import okio.BufferedSink
import kotlin.math.max
import kotlin.math.roundToInt

/** A chapter's entry in the PDF's bookmark panel: its label and the first of its pages. */
internal class PdfBookmark(
    val title: String,
    /** The object number [PdfWriter.addPage] returned for the chapter's first page. */
    val page: Int,
)

/** What the PDF says about itself. */
internal class PdfInfo(
    val title: String,
    val author: String?,
    val summary: String?,
    val createdAt: Long,
)

/**
 * Writes a PDF one page picture at a time to [sink], so only the picture being added is ever held. Each page is the size of its
 * picture and shows it edge to edge; the picture's own data is written as it is (see [PdfImages]). [finish] adds the bookmarks, the
 * document details and the cross reference table. Pictures are the only content, so no fonts are involved.
 */
internal class PdfWriter(
    private val sink: BufferedSink,
) {
    private var position = 0L
    private val offsets = HashMap<Int, Long>()
    private val pages = ArrayList<Int>()
    private var nextObject = FIRST_FREE_OBJECT

    init {
        emit("%PDF-1.5\n")
        // Bytes above 127 tell a transfer program the file is binary.
        sink.write(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))
        position += 6
    }

    /** Adds a page showing [image] and returns the number of its page object. */
    fun addPage(image: PdfImage): Int {
        val imageObject = nextObject++
        val contentObject = nextObject++
        val pageObject = nextObject++
        val scale = if (max(image.width, image.height) > MAX_PAGE_UNITS) MAX_PAGE_UNITS.toDouble() / max(image.width, image.height) else 1.0
        val width = max(1, (image.width * scale).roundToInt())
        val height = max(1, (image.height * scale).roundToInt())

        begin(imageObject)
        val parms = image.decodeParms?.let { " /DecodeParms $it" }.orEmpty()
        emit(
            "<< /Type /XObject /Subtype /Image /Width ${image.width} /Height ${image.height} /ColorSpace ${image.colorSpace} " +
                "/BitsPerComponent ${image.bitsPerComponent} /Filter ${image.filter}$parms /Length ${image.data.size} >>\nstream\n",
        )
        sink.write(image.data)
        position += image.data.size
        emit("\nendstream\nendobj\n")

        val content = "q $width 0 0 $height 0 0 cm /Im0 Do Q\n"
        begin(contentObject)
        emit("<< /Length ${content.length} >>\nstream\n$content" + "endstream\nendobj\n")

        begin(pageObject)
        emit(
            "<< /Type /Page /Parent $PAGES_OBJECT 0 R /MediaBox [0 0 $width $height] " +
                "/Resources << /XObject << /Im0 $imageObject 0 R >> >> /Contents $contentObject 0 R >>\nendobj\n",
        )
        pages += pageObject
        return pageObject
    }

    /** Ends the file. [rightToLeft] asks the viewer to turn pages from the right, as a manga is read. */
    fun finish(
        info: PdfInfo,
        bookmarks: List<PdfBookmark>,
        rightToLeft: Boolean,
    ) {
        if (pages.isEmpty()) throw ExportException("None of these pages could be read.")
        begin(PAGES_OBJECT)
        emit("<< /Type /Pages /Count ${pages.size} /Kids [${pages.joinToString(" ") { "$it 0 R" }}] >>\nendobj\n")

        // One chapter is no reason for a bookmark panel.
        val outline = if (bookmarks.size > 1) writeOutline(bookmarks) else null
        begin(CATALOG_OBJECT)
        val outlineEntries = if (outline != null) " /Outlines $outline 0 R /PageMode /UseOutlines" else ""
        val direction = " /ViewerPreferences << /Direction /${if (rightToLeft) "R2L" else "L2R"} >>"
        emit("<< /Type /Catalog /Pages $PAGES_OBJECT 0 R$outlineEntries$direction >>\nendobj\n")

        begin(INFO_OBJECT)
        val details = StringBuilder("<< /Title ${text(info.title)} /Producer (Boundless) /CreationDate (${date(info.createdAt)})")
        info.author
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { details.append(" /Author ${text(it)}") }
        info.summary
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { details.append(" /Subject ${text(it.take(SUBJECT_LENGTH))}") }
        emit("$details >>\nendobj\n")

        val xref = position
        val count = nextObject
        val table = StringBuilder("xref\n0 $count\n0000000000 65535 f \n")
        for (number in 1 until count) {
            val offset = offsets[number] ?: throw ExportException("The PDF could not be written.")
            if (offset > MAX_OFFSET) throw ExportException("This export is too large for one PDF. Choose fewer chapters.")
            table.append(offset.toString().padStart(OFFSET_DIGITS, '0')).append(" 00000 n \n")
        }
        table.append("trailer\n<< /Size $count /Root $CATALOG_OBJECT 0 R /Info $INFO_OBJECT 0 R >>\nstartxref\n$xref\n%%EOF\n")
        emit(table.toString())
    }

    private fun writeOutline(bookmarks: List<PdfBookmark>): Int {
        val root = nextObject++
        val items = bookmarks.map { nextObject++ }
        for ((i, bookmark) in bookmarks.withIndex()) {
            begin(items[i])
            val previous = if (i > 0) " /Prev ${items[i - 1]} 0 R" else ""
            val next = if (i < bookmarks.lastIndex) " /Next ${items[i + 1]} 0 R" else ""
            emit("<< /Title ${text(bookmark.title)} /Parent $root 0 R$previous$next /Dest [${bookmark.page} 0 R /Fit] >>\nendobj\n")
        }
        begin(root)
        emit("<< /Type /Outlines /First ${items.first()} 0 R /Last ${items.last()} 0 R /Count ${items.size} >>\nendobj\n")
        return root
    }

    private fun begin(number: Int) {
        offsets[number] = position
        emit("$number 0 obj\n")
    }

    // Only ASCII is written through here: text outside it goes in as hex (see [text]), so a character is a byte.
    private fun emit(ascii: String) {
        sink.writeUtf8(ascii)
        position += ascii.length
    }

    // A PDF text string: plain when it is printable ASCII, else UTF-16 with a byte order mark, written as hex.
    private fun text(value: String): String {
        if (value.all { it.code in PRINTABLE_FIRST..PRINTABLE_LAST }) {
            return "(" + value.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)") + ")"
        }
        val out = StringBuilder("<FEFF")
        for (c in value) {
            out.append(
                c.code
                    .toString(HEX_RADIX)
                    .padStart(UNIT_DIGITS, '0')
                    .uppercase(),
            )
        }
        return out.append(">").toString()
    }

    private fun date(epochMillis: Long): String {
        val t = ExportMarkup.utcFields(epochMillis)

        fun two(v: Int) = v.toString().padStart(2, '0')
        return "D:${t.year.toString().padStart(4, '0')}${two(t.month)}${two(t.day)}${two(t.hour)}${two(t.minute)}${two(t.second)}Z"
    }

    private companion object {
        const val CATALOG_OBJECT = 1
        const val PAGES_OBJECT = 2
        const val INFO_OBJECT = 3
        const val FIRST_FREE_OBJECT = 4

        /** Acrobat refuses a page past 14400 units; a long strip is scaled down to fit. */
        const val MAX_PAGE_UNITS = 14_000
        const val MAX_OFFSET = 9_999_999_999L
        const val OFFSET_DIGITS = 10
        const val SUBJECT_LENGTH = 400
        const val PRINTABLE_FIRST = 0x20
        const val PRINTABLE_LAST = 0x7E
        const val HEX_RADIX = 16
        const val UNIT_DIGITS = 4
    }
}
