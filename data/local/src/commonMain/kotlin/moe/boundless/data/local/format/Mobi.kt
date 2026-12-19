package moe.boundless.data.local.format

/**
 * What a MOBI book holds: its details, its text as one body, the same text cut into the chapters the book has (at its own page
 * breaks, else at its headings, else at lines like "Chapter 12"; one chapter when it has none), and the cover picture's bytes when
 * the file embeds one.
 */
public class MobiBook(
    public val title: String?,
    public val author: String?,
    public val text: String,
    public val chapters: List<EpubChapter>,
    public val cover: ByteArray?,
)

/** A MOBI that cannot be imported, with the sentence to show. */
public class MobiException(
    message: String,
) : Exception(message)

/**
 * A reader for the MOBI6 books (Mobipocket, `.mobi`, `.prc`, `.azw`) written from the format itself, since there is no maintained
 * library for it. It reads the PalmDOC and MOBI headers every such file has, unpacks the text records (stored or PalmDOC
 * compressed) and runs the result, which is HTML, through the same text extraction an EPUB chapter gets. Not read: HUFF/CDIC
 * compression and copy protection (each refused with a plain sentence rather than decoded into garbage), and the second KF8
 * rendition newer files carry, of which only the MOBI6 one every such file still holds is used.
 */
public object MobiReader {
    public fun read(bytes: ByteArray): MobiBook {
        if (bytes.size < 78) throw MobiException("This file is too small to be a real MOBI.")
        val recordCount = u16(bytes, 76)
        if (recordCount == 0 || bytes.size < 78 + recordCount * 8) throw MobiException("This MOBI file is truncated or corrupt.")
        val offsets = List(recordCount) { u32(bytes, 78 + it * 8) }

        fun record(index: Int): ByteArray {
            val start = offsets[index]
            val end = if (index + 1 < offsets.size) offsets[index + 1] else bytes.size
            if (start < 0 || end > bytes.size || start > end) throw MobiException("This MOBI file is truncated or corrupt.")
            return bytes.copyOfRange(start, end)
        }

        val record0 = record(0)
        if (record0.size < 32 || record0.decodeToString(16, 20) != "MOBI") throw MobiException("This file has no readable MOBI header.")
        val compression = u16(record0, 0)
        val encryption = u16(record0, 12)
        if (encryption != 0) throw MobiException("This MOBI is copy-protected and can't be imported.")
        if (compression != 1 && compression != 2) {
            throw MobiException(
                "This MOBI uses a compression format that isn't supported (only uncompressed or PalmDOC compressed MOBI files are).",
            )
        }
        val textRecords = u16(record0, 8)
        val utf8 = u32(record0, 28) == 65001
        // Newer MOBI headers say that each text record ends with extra data that is not text and must not be decompressed.
        val extraFlags =
            if (u32(record0, 20) >= EXTRA_FLAGS_HEADER_LENGTH && record0.size >= EXTRA_FLAGS_OFFSET + 2 &&
                u32(record0, VERSION_OFFSET) >= 5
            ) {
                u16(record0, EXTRA_FLAGS_OFFSET)
            } else {
                0
            }

        var title: String? = null
        if (record0.size >= 92) {
            val nameOffset = u32(record0, 84)
            val nameLength = u32(record0, 88)
            if (nameOffset > 0 && nameLength >= 0 && nameOffset + nameLength <= record0.size) {
                title = decode(record0.copyOfRange(nameOffset, nameOffset + nameLength), utf8).trim().ifEmpty { null }
            }
        }
        // The EXTH block sits right after the MOBI header, and its own magic is the gate.
        val exthStart = 16 + u32(record0, 20)
        val author = exth(record0, exthStart, 100)?.let { decode(it, utf8).trim().ifEmpty { null } }
        val cover = cover(record0, exthStart, offsets.size, ::record)

        val body = ArrayList<Byte>()
        var i = 1
        while (i <= textRecords && i < offsets.size) {
            val raw = withoutTrailingData(record(i), extraFlags)
            body.addAll((if (compression == 2) palmDoc(raw) else raw).toList())
            i++
        }
        val html = decode(body.toByteArray(), utf8)
        val document = Markup.parse(html)
        val content = document.first("body") ?: document
        val text = BlockText.of(content)
        // A MOBI starts each chapter on a new page, which its markup says with `mbp:pagebreak`; those are the cuts.
        val chapters = EpubChapterDetector.detect(BlockText.extract(content, breakNames = PAGE_BREAK).splitAtBreaks())
        return MobiBook(title, author, text, chapters, cover)
    }

    private val PAGE_BREAK = setOf("pagebreak")
    private const val EXTRA_FLAGS_HEADER_LENGTH = 0xE4
    private const val EXTRA_FLAGS_OFFSET = 0xF2
    private const val VERSION_OFFSET = 0x68
    private const val VARINT_MAX_BITS = 28

    // What follows the text of a record, as the header's extra flags describe it: for every flag from the second up, an entry whose
    // length is a variable length number read backwards from the record's end (its high bit marks the last byte of it, and it counts
    // itself), then, if the first flag is set, the bytes of a multi byte character the record was cut in the middle of, whose count
    // is in the low two bits of the byte before the entries.
    private fun withoutTrailingData(
        record: ByteArray,
        flags: Int,
    ): ByteArray {
        if (flags == 0) return record
        var trailing = 0
        var rest = flags shr 1
        while (rest != 0) {
            if (rest and 1 != 0) trailing += trailingEntrySize(record, record.size - trailing)
            rest = rest shr 1
        }
        if (flags and 1 != 0) {
            val index = record.size - trailing - 1
            if (index >= 0) trailing += (record[index].toInt() and 0x3) + 1
        }
        return if (trailing in 1..record.size) record.copyOfRange(0, record.size - trailing) else record
    }

    private fun trailingEntrySize(
        record: ByteArray,
        end: Int,
    ): Int {
        var size = 0
        var shift = 0
        var index = end
        while (index > 0) {
            val value = record[--index].toInt() and 0xFF
            size = size or ((value and 0x7F) shl shift)
            shift += 7
            if (value and 0x80 != 0 || shift >= VARINT_MAX_BITS) break
        }
        return size
    }

    private fun decode(
        bytes: ByteArray,
        utf8: Boolean,
    ): String =
        if (utf8) {
            bytes.decodeToString()
        } else {
            CharArray(bytes.size) {
                val b = bytes[it].toInt() and 0xFF
                // Windows-1252 and not Latin-1: bytes 0x80 to 0x9F are the curly quotes, dashes and the euro sign.
                if (b in 0x80..0x9F) CP1252_HIGH[b - 0x80] else b.toChar()
            }.concatToString()
        }

    private const val CP1252_HIGH =
        "\u20AC\u0081\u201A\u0192\u201E\u2026\u2020\u2021\u02C6\u2030\u0160\u2039\u0152\u008D\u017D\u008F" +
            "\u0090\u2018\u2019\u201C\u201D\u2022\u2013\u2014\u02DC\u2122\u0161\u203A\u0153\u009D\u017E\u0178"

    private fun u16(
        bytes: ByteArray,
        offset: Int,
    ): Int = ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun u32(
        bytes: ByteArray,
        offset: Int,
    ): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    // The PalmDOC compression of a text record, driven by the lead byte: 0x00 is itself, 0x01 to 0x08 copy that many bytes as they
    // are, 0x09 to 0x7F are themselves, 0x80 to 0xBF join the next byte into a distance and a length to copy from the output so far,
    // and 0xC0 to 0xFF stand for a space and that byte with its high bit cleared.
    private fun palmDoc(compressed: ByteArray): ByteArray {
        val out = ArrayList<Byte>(compressed.size * 2)
        var i = 0
        while (i < compressed.size) {
            val byte = compressed[i++].toInt() and 0xFF
            when {
                byte == 0x00 -> {
                    out.add(0)
                }

                byte <= 0x08 -> {
                    var j = 0
                    while (j < byte && i < compressed.size) {
                        out.add(compressed[i++])
                        j++
                    }
                }

                byte <= 0x7F -> {
                    out.add(byte.toByte())
                }

                byte <= 0xBF -> {
                    if (i >= compressed.size) break
                    val combined = ((byte and 0x3F) shl 8) or (compressed[i++].toInt() and 0xFF)
                    val distance = combined shr 3
                    val length = (combined and 0x7) + 3
                    val start = out.size - distance
                    // A reference to nothing (a distance of zero, or from before the start) is damage: it is passed over, not followed.
                    if (distance == 0 || start < 0) continue
                    for (j in 0 until length) out.add(out[start + j])
                }

                else -> {
                    out.add(0x20)
                    out.add((byte xor 0x80).toByte())
                }
            }
        }
        return out.toByteArray()
    }

    // The payload of the first EXTH record of [type] (100 is the author), or null. The block is the magic, its length, a record
    // count, then that many records of a type, a length that includes the eight byte prefix, and the data.
    private fun exth(
        record0: ByteArray,
        start: Int,
        type: Int,
    ): ByteArray? {
        if (start < 0 || start + 12 > record0.size || record0.decodeToString(start, start + 4) != "EXTH") return null
        val count = u32(record0, start + 8)
        var offset = start + 12
        var seen = 0
        while (seen < count && offset + 8 <= record0.size) {
            val recordType = u32(record0, offset)
            val length = u32(record0, offset + 4)
            if (length < 8 || offset + length > record0.size) break
            if (recordType == type) return record0.copyOfRange(offset + 8, offset + length)
            offset += length
            seen++
        }
        return null
    }

    // EXTH 201 (cover) or 202 (thumbnail) is an offset from the first image record, which the MOBI header names at offset 108.
    private fun cover(
        record0: ByteArray,
        exthStart: Int,
        recordCount: Int,
        record: (Int) -> ByteArray,
    ): ByteArray? {
        if (record0.size < 112) return null
        val firstImage = u32(record0, 108)
        if (firstImage == -1) return null
        for (type in intArrayOf(201, 202)) {
            val payload = exth(record0, exthStart, type) ?: continue
            if (payload.size != 4) continue
            val index = firstImage + u32(payload, 0)
            if (index <= 0 || index >= recordCount) continue
            val bytes = runCatching { record(index) }.getOrNull() ?: continue
            if (bytes.size >= 32) return bytes
        }
        return null
    }
}
