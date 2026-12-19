package moe.boundless.data.local.format

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class MobiReaderTest {
    private fun u16(value: Int) = byteArrayOf((value shr 8).toByte(), value.toByte())

    private fun u32(value: Int) = byteArrayOf((value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())

    /** A MOBI file of [records] text records, with the details the tests need. */
    private fun mobi(
        records: List<ByteArray>,
        compression: Int = 1,
        encryption: Int = 0,
        title: String? = "A Title",
        author: String? = "An Author",
        coverRecord: ByteArray? = null,
        utf8: Boolean = true,
        extraFlags: Int = 0,
    ): ByteArray {
        val headerLength = 232
        val exthStart = 16 + headerLength
        val exthRecords = ArrayList<ByteArray>()
        if (author != null) exthRecords += u32(100) + u32(8 + author.encodeToByteArray().size) + author.encodeToByteArray()
        if (coverRecord != null) exthRecords += u32(201) + u32(12) + u32(0)
        val exth =
            if (exthRecords.isEmpty()) {
                ByteArray(0)
            } else {
                "EXTH".encodeToByteArray() + u32(12 + exthRecords.sumOf { it.size }) +
                    u32(exthRecords.size) +
                    exthRecords.fold(ByteArray(0)) { a, b -> a + b }
            }
        val nameBytes = title?.encodeToByteArray() ?: ByteArray(0)
        val nameOffset = if (title == null) 0 else exthStart + exth.size
        val record0 = ByteArray(exthStart + exth.size + nameBytes.size)
        u16(compression).copyInto(record0, 0)
        u16(records.size).copyInto(record0, 8)
        u16(encryption).copyInto(record0, 12)
        "MOBI".encodeToByteArray().copyInto(record0, 16)
        u32(headerLength).copyInto(record0, 20)
        u32(if (utf8) 65001 else 1252).copyInto(record0, 28)
        u32(nameOffset).copyInto(record0, 84)
        u32(nameBytes.size).copyInto(record0, 88)
        u32(1 + records.size).copyInto(record0, 108)
        u32(6).copyInto(record0, 0x68)
        u16(extraFlags).copyInto(record0, 0xF2)
        exth.copyInto(record0, exthStart)
        nameBytes.copyInto(record0, exthStart + exth.size)

        val all = listOf(record0) + records + listOfNotNull(coverRecord)
        val head = ByteArray(78 + all.size * 8)
        "BOOKMOBI".encodeToByteArray().copyInto(head, 60)
        u16(all.size).copyInto(head, 76)
        var offset = head.size
        all.forEachIndexed { index, record ->
            u32(offset).copyInto(head, 78 + index * 8)
            offset += record.size
        }
        return all.fold(head) { a, b -> a + b }
    }

    private fun html(body: String) = "<html><body>$body</body></html>".encodeToByteArray()

    @Test
    fun `an uncompressed book gives its text title and author`() {
        val book = MobiReader.read(mobi(listOf(html("<p>First.</p><p>Second.</p>"))))
        assertEquals("First.\n\nSecond.", book.text)
        assertEquals("A Title", book.title)
        assertEquals("An Author", book.author)
        assertNull(book.cover)
    }

    @Test
    fun `text records join in order`() {
        val one = "<html><body><p>One ".encodeToByteArray()
        val two = "two</p></body></html>".encodeToByteArray()
        assertEquals("One two", MobiReader.read(mobi(listOf(one, two))).text)
    }

    @Test
    fun `palmdoc compression expands literals space pairs and back references`() {
        // "<p>abcabcabc xyz</p>": literals, then a back reference (distance 3, length 6), then a space pair for " x", then "yz".
        val literals = "<p>abc".encodeToByteArray()
        val reference = byteArrayOf(0x80.toByte(), ((3 shl 3) or (6 - 3)).toByte())
        val spacePair = byteArrayOf(('x'.code or 0x80).toByte())
        val tail = "yz</p>".encodeToByteArray()
        val record = literals + reference + spacePair + tail
        assertEquals("abcabcabc xyz", MobiReader.read(mobi(listOf(record), compression = 2)).text)
    }

    @Test
    fun `a copy lead byte copies that many raw bytes`() {
        val record =
            "<p>".encodeToByteArray() + byteArrayOf(0x03) + byteArrayOf(0x80.toByte(), 0x81.toByte(), 0x82.toByte()) +
                "x</p>".encodeToByteArray()
        val text = MobiReader.read(mobi(listOf(record), compression = 2, utf8 = false)).text
        assertEquals("\u20AC\u0081\u201Ax", text)
    }

    @Test
    fun `a latin 1 book is decoded as latin 1`() {
        val record =
            byteArrayOf(
                '<'.code.toByte(),
                'p'.code.toByte(),
                '>'.code.toByte(),
                0xE9.toByte(),
                '<'.code.toByte(),
                '/'.code.toByte(),
                'p'.code.toByte(),
                '>'.code.toByte(),
            )
        assertEquals("é", MobiReader.read(mobi(listOf(record), utf8 = false)).text)
    }

    @Test
    fun `an embedded cover is returned`() {
        val picture = ByteArray(64) { it.toByte() }
        val book = MobiReader.read(mobi(listOf(html("<p>x</p>")), coverRecord = picture))
        assertContentEquals(picture, book.cover)
    }

    @Test
    fun `a book without a title or author has neither`() {
        val book = MobiReader.read(mobi(listOf(html("<p>x</p>")), title = null, author = null))
        assertNull(book.title)
        assertNull(book.author)
    }

    @Test
    fun `copy protection unsupported compression and damage are refused with a sentence`() {
        val text = listOf(html("<p>x</p>"))
        assertEquals(
            "This MOBI is copy-protected and can't be imported.",
            assertFailsWith<MobiException> {
                MobiReader.read(mobi(text, encryption = 2))
            }.message,
        )
        assertFailsWith<MobiException> { MobiReader.read(mobi(text, compression = 17480)) }
        assertEquals("This file is too small to be a real MOBI.", assertFailsWith<MobiException> { MobiReader.read(ByteArray(10)) }.message)
        assertEquals(
            "This MOBI file is truncated or corrupt.",
            assertFailsWith<MobiException> { MobiReader.read(mobi(text).copyOf(79)) }.message,
        )
        assertEquals("This MOBI file is truncated or corrupt.", assertFailsWith<MobiException> { MobiReader.read(ByteArray(100)) }.message)
    }

    private fun words(
        word: String,
        count: Int = 150,
    ) = List(count) { word }.joinToString(" ")

    @Test
    fun `a book is cut into chapters at its own page breaks`() {
        val book =
            MobiReader.read(
                mobi(
                    listOf(
                        html(
                            "<h2>Gate</h2><p>${words("alpha")}</p><mbp:pagebreak/>" +
                                "<h2>Road</h2><p>${words("beta")}</p><mbp:pagebreak/>" +
                                "<h2>Home</h2><p>${words("gamma")}</p>",
                        ),
                    ),
                ),
            )
        assertEquals(listOf("Gate", "Road", "Home"), book.chapters.map { it.title })
        assertEquals(true, book.chapters[1].text.startsWith("Road"))
        assertEquals(false, "alpha" in book.chapters[1].text)
        // The whole text is still there for a reader that wants it as one.
        assertEquals(true, "alpha" in book.text && "gamma" in book.text)
    }

    @Test
    fun `page breaks with no headings are named by their place`() {
        val book =
            MobiReader.read(
                mobi(
                    listOf(html("<p>${words("alpha")}</p><mbp:pagebreak/><p>${words("beta")}</p><mbp:pagebreak/><p>${words("gamma")}</p>")),
                ),
            )
        assertEquals(listOf("Chapter 1", "Chapter 2", "Chapter 3"), book.chapters.map { it.title })
    }

    @Test
    fun `a book with no page breaks is split at its headings or its chapter lines`() {
        val byHeadings = MobiReader.read(mobi(listOf(html("<h2>One</h2><p>${words("a")}</p><h2>Two</h2><p>${words("b")}</p>"))))
        assertEquals(listOf("One", "Two"), byHeadings.chapters.map { it.title })

        val byLines =
            MobiReader.read(
                mobi(listOf(html("<p>Chapter 1: Gate</p><p>${words("a")}</p><p>Chapter 2: Road</p><p>${words("b")}</p>"))),
            )
        assertEquals(listOf("Chapter 1: Gate", "Chapter 2: Road"), byLines.chapters.map { it.title })
    }

    @Test
    fun `a book with no structure at all is one chapter holding all of it`() {
        val book = MobiReader.read(mobi(listOf(html("<p>First.</p><p>Second.</p>"))))
        assertEquals(1, book.chapters.size)
        assertEquals("First.\n\nSecond.", book.chapters.single().text)
    }

    @Test
    fun `short pages fold into the chapter after them`() {
        val book =
            MobiReader.read(
                mobi(
                    listOf(
                        html(
                            "<p>Title page</p><mbp:pagebreak/><h2>One</h2><p>${words(
                                "a",
                            )}</p><mbp:pagebreak/><h2>Two</h2><p>${words("b")}</p>",
                        ),
                    ),
                ),
            )
        assertEquals(listOf("One", "Two"), book.chapters.map { it.title })
        assertEquals(
            true,
            book.chapters
                .first()
                .text
                .startsWith("Title page"),
        )
    }

    @Test
    fun `the extra data at the end of every text record is not part of the text`() {
        // Flags 3: a multi byte overlap (its count is in the low two bits of the byte before the entries) and one trailing entry
        // whose length is a number read backwards from the end, high bit marking its last byte, counting itself.
        val multibyte = byteArrayOf(0x7F, 0x01)
        val entry = byteArrayOf(0x41, 0x42, 0x83.toByte())
        val one = "<html><body><p>One ".encodeToByteArray() + multibyte + entry
        val two = "two</p></body></html>".encodeToByteArray() + multibyte + entry
        assertEquals("One two", MobiReader.read(mobi(listOf(one, two), extraFlags = 3)).text)
    }

    @Test
    fun `only the multi byte overlap is cut when that is the only flag`() {
        val record = html("<p>Text</p>") + byteArrayOf(0x55, 0x66, 0x02)
        // The last byte says 2 plus one: three bytes, itself included.
        assertEquals("Text", MobiReader.read(mobi(listOf(record), extraFlags = 1)).text)
    }

    @Test
    fun `a record with no extra flags keeps every byte`() {
        assertEquals(
            "One two",
            MobiReader.read(mobi(listOf("<html><body><p>One ".encodeToByteArray(), "two</p></body></html>".encodeToByteArray()))).text,
        )
    }

    @Test
    fun `a compressed reference to nothing is passed over and does not stop the book`() {
        // 0x80 0x00 is a copy of three bytes from a distance of zero, which points at nothing.
        val compressed = "<html><body><p>Fine</p></body></html>".encodeToByteArray().let { it + byteArrayOf(0x80.toByte(), 0x00) }
        assertEquals("Fine", MobiReader.read(mobi(listOf(compressed), compression = 2)).text)
    }
}
