package moe.boundless.data.backup.importers.proto

import okio.Buffer
import okio.EOFException
import okio.ForwardingSource
import okio.IOException
import okio.buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The streaming wire reader: the top level of a file, one field at a time. */
class ProtoReaderTest {
    private fun readerOf(bytes: ByteArray): ProtoReader = ProtoReader(Buffer().write(bytes))

    private fun bytesOf(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun walksTheFieldsOfAMessageInOrder() {
        val reader =
            readerOf(
                TestProtoWriter()
                    .varint(1, 300)
                    .string(2, "text")
                    .float(3, 2.5f)
                    .double(4, 8.0)
                    .build(),
            )
        assertTrue(reader.next())
        assertEquals(1, reader.field)
        assertEquals(ProtoReader.VARINT, reader.wireType)
        assertEquals(300L, reader.varint())
        assertTrue(reader.next())
        assertEquals(ProtoReader.LENGTH_DELIMITED, reader.wireType)
        assertEquals("text", reader.bytes().utf8())
        assertTrue(reader.next())
        assertEquals(2.5f, Float.fromBits(reader.fixed32()))
        assertTrue(reader.next())
        assertEquals(8.0, Double.fromBits(reader.fixed64()))
        assertFalse(reader.next())
        assertTrue(reader.atEnd())
    }

    @Test
    fun aValueLeftAloneIsSkippedByTheNextCall() {
        val reader =
            readerOf(
                TestProtoWriter()
                    .string(1, "skipped")
                    .varint(2, 7)
                    .float(3, 1f)
                    .double(4, 1.0)
                    .varint(5, 9)
                    .build(),
            )
        assertTrue(reader.next())
        assertTrue(reader.next())
        assertEquals(2, reader.field)
        assertTrue(reader.next())
        assertTrue(reader.next())
        assertTrue(reader.next())
        assertEquals(5, reader.field)
        assertEquals(9L, reader.varint())
        assertFalse(reader.next())
    }

    @Test
    fun anEmptySourceHasNoFields() {
        assertFalse(readerOf(ByteArray(0)).next())
    }

    @Test
    fun theTenByteFormOfANegativeVarintIsRead() {
        val reader = readerOf(TestProtoWriter().varint(1, -2L).build())
        assertTrue(reader.next())
        assertEquals(-2L, reader.varint())
    }

    @Test
    fun aVarintOfElevenBytesIsTooLong() {
        val tooLong = bytesOf(0x08) + ByteArray(10) { 0xFF.toByte() } + bytesOf(0x01)
        val reader = readerOf(tooLong)
        assertTrue(reader.next())
        assertFailsWith<ProtoFormatException> { reader.varint() }
    }

    @Test
    fun aValueLongerThanTheCapIsSkippedWithoutBeingHeld() {
        val reader = readerOf(TestProtoWriter().string(1, "x".repeat(50)).varint(2, 5).build())
        assertTrue(reader.next())
        assertNull(reader.bytesWithin(10))
        assertTrue(reader.next())
        assertEquals(2, reader.field)
        assertEquals(5L, reader.varint())
    }

    @Test
    fun aValueWithinTheCapIsReturned() {
        val reader = readerOf(TestProtoWriter().string(1, "abc").build())
        assertTrue(reader.next())
        assertEquals("abc", reader.bytesWithin(3)?.utf8())
    }

    @Test
    fun aLengthThatClaimsMoreThanTheSourceHoldsIsTruncatedWhetherHeldOrSkipped() {
        // Field 1, length 100, three bytes of value.
        val lying = bytesOf(0x0A, 100, 1, 2, 3)
        val held = readerOf(lying)
        assertTrue(held.next())
        assertFailsWith<ProtoFormatException> { held.bytes() }
        val skipped = readerOf(lying)
        assertTrue(skipped.next())
        assertFailsWith<ProtoFormatException> { skipped.bytesWithin(10) }
    }

    @Test
    fun aNegativeLengthIsTruncated() {
        // Field 1, wire type 2, then a ten byte varint that is -1.
        val negative = bytesOf(0x0A) + ByteArray(9) { 0xFF.toByte() } + bytesOf(0x01)
        val reader = readerOf(negative)
        assertTrue(reader.next())
        assertFailsWith<ProtoFormatException> { reader.bytes() }
    }

    @Test
    fun badTagsAndShortFixedValuesFail() {
        assertFailsWith<ProtoFormatException> { readerOf(bytesOf(0x00, 0x01)).next() }
        assertFailsWith<ProtoFormatException> { readerOf(bytesOf(0x7B, 0x00)).next() }
        assertFailsWith<ProtoFormatException> { readerOf(bytesOf(0x08)).also { it.next() }.varint() }
        val shortFloat = readerOf(bytesOf(0x1D, 1, 2))
        assertTrue(shortFloat.next())
        assertFailsWith<ProtoFormatException> { shortFloat.fixed32() }
        val shortDouble = readerOf(bytesOf(0x21, 1, 2))
        assertTrue(shortDouble.next())
        assertFailsWith<ProtoFormatException> { shortDouble.skip() }
    }

    @Test
    fun aFieldNumberBeyondIntIsKeptAsTheLargestInt() {
        // Field 2^40 as a varint field: the tag is 2^43, six bytes of 0x80 and then 0x02. Its value is 5.
        val huge = readerOf(ByteArray(6) { 0x80.toByte() } + bytesOf(0x02, 0x05))
        assertTrue(huge.next())
        assertEquals(Int.MAX_VALUE, huge.field)
        assertEquals(5L, huge.varint())
        assertFalse(huge.next())
    }

    @Test
    fun anIoFailureOfTheSourcePassesThroughAsItIs() {
        val broken =
            object : ForwardingSource(Buffer().write(TestProtoWriter().varint(1, 1).build())) {
                override fun read(
                    sink: Buffer,
                    byteCount: Long,
                ): Long = throw EOFException("source exhausted prematurely")
            }.buffer()
        val reader = ProtoReader(broken)
        assertFailsWith<IOException> { reader.next() }
    }
}
