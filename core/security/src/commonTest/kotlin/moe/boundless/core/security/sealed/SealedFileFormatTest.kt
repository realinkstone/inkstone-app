package moe.boundless.core.security.sealed

import okio.Buffer
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SealedFileFormatTest {
    private val sample =
        linkedMapOf(
            "source-setting/a/password" to byteArrayOf(1, 2, 3),
            "source-state/b" to ByteArray(0),
            "session-cookies/https%3A%2F%2Fx.example" to ByteArray(300) { it.toByte() },
            "passé中文🔒" to byteArrayOf(-1, 0, 127),
        )

    @Test
    fun `entries survive an encode and decode`() {
        val decoded = assertNotNull(SealedFileFormat.decode(SealedFileFormat.encode(sample)))

        assertEquals(sample.keys.toList(), decoded.keys.toList())
        sample.forEach { (key, blob) -> assertContentEquals(blob, decoded.getValue(key)) }
    }

    @Test
    fun `an empty map survives`() {
        assertEquals(emptyMap(), SealedFileFormat.decode(SealedFileFormat.encode(emptyMap())))
    }

    @Test
    fun `nothing at all is not a file of this format`() {
        assertNull(SealedFileFormat.decode(ByteArray(0)))
    }

    @Test
    fun `other bytes are not a file of this format`() {
        assertNull(SealedFileFormat.decode("not a secrets file at all".encodeToByteArray()))
    }

    @Test
    fun `a file of another version is not read`() {
        val bytes = SealedFileFormat.encode(sample)
        bytes[4] = 2

        assertNull(SealedFileFormat.decode(bytes))
    }

    @Test
    fun `a file cut short anywhere is not read`() {
        val bytes = SealedFileFormat.encode(sample)

        for (length in 0 until bytes.size) {
            assertNull(SealedFileFormat.decode(bytes.copyOf(length)), "cut at $length")
        }
    }

    @Test
    fun `bytes after the last entry are not read`() {
        assertNull(SealedFileFormat.decode(SealedFileFormat.encode(sample) + byteArrayOf(0)))
    }

    @Test
    fun `an entry count larger than the file could hold is not read`() {
        val bytes = SealedFileFormat.encode(sample)
        // The count is the four bytes after the magic and the version.
        bytes[5] = 0x7f

        assertNull(SealedFileFormat.decode(bytes))
    }

    @Test
    fun `a length that runs past the end is not read`() {
        val bytes = SealedFileFormat.encode(mapOf("k" to byteArrayOf(9)))
        // The first key length is the four bytes after the header.
        bytes[9] = 0x7f

        assertNull(SealedFileFormat.decode(bytes))
    }

    @Test
    fun `a negative length is not read`() {
        val bytes = SealedFileFormat.encode(mapOf("k" to byteArrayOf(9)))
        bytes[9] = -1

        assertNull(SealedFileFormat.decode(bytes))
    }

    @Test
    fun `a later entry with the same key wins`() {
        val out = Buffer()
        out.writeUtf8("BSEC").writeByte(1).writeInt(2)
        for (blob in 1..2) {
            out
                .writeInt(1)
                .writeUtf8("k")
                .writeInt(1)
                .writeByte(blob)
        }

        val decoded = assertNotNull(SealedFileFormat.decode(out.readByteArray()))

        assertEquals(1, decoded.size)
        assertContentEquals(byteArrayOf(2), decoded.getValue("k"))
    }
}
