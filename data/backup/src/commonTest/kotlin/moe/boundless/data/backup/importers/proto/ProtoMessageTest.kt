package moe.boundless.data.backup.importers.proto

import okio.ByteString.Companion.toByteString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Dart `proto_reader_test`, behavior for behavior, over the in-memory message. */
class ProtoMessageTest {
    private fun parse(bytes: ByteArray): ProtoMessage = ProtoMessage.parse(bytes.toByteString())

    private fun bytesOf(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun readsVarintsStringsFloatsAndNestedMessages() {
        val message =
            parse(
                TestProtoWriter()
                    .varint(1, 300)
                    .string(2, "héllo")
                    .float(3, 12.5f)
                    .message(4, TestProtoWriter().string(1, "inner"))
                    .boolean(5, true)
                    .build(),
            )
        assertEquals(300L, message.varint(1))
        assertEquals("héllo", message.string(2))
        assertEquals(12.5, message.float(3))
        assertEquals("inner", message.messages(4).single()?.string(1))
        assertTrue(message.boolean(5))
    }

    @Test
    fun aFieldAtItsDefaultIsAbsentAndTheCallerNamesTheDefault() {
        val message = parse(ByteArray(0))
        assertEquals(0L, message.varint(1))
        assertEquals(7L, message.varint(1, fallback = 7))
        assertFalse(message.boolean(2))
        assertTrue(message.boolean(2, fallback = true))
        assertNull(message.string(3))
        assertNull(message.float(4))
        assertFalse(message.has(1))
        assertEquals(0, message.count(1))
    }

    @Test
    fun theLastValueOfAScalarFieldWinsAndARepeatedFieldKeepsEveryValueInOrder() {
        val message =
            parse(
                TestProtoWriter()
                    .varint(1, 1)
                    .varint(1, 2)
                    .string(2, "a")
                    .string(2, "b")
                    .string(2, "")
                    .build(),
            )
        assertEquals(2L, message.varint(1))
        assertEquals(listOf("a", "b"), message.strings(2))
        assertNull(message.string(2), "the last value is empty")
        assertEquals(2, message.count(1))
        assertEquals(3, message.count(2))
    }

    @Test
    fun readsARepeatedVarintFieldPackedOrUnpacked() {
        val unpacked =
            parse(
                TestProtoWriter()
                    .varint(1, 5)
                    .varint(1, 130)
                    .varint(1, 0)
                    .build(),
            )
        assertEquals(listOf(5L, 130L, 0L), unpacked.varints(1))
        val packed = parse(TestProtoWriter().packedVarints(1, listOf(5L, 130L, 0L)).build())
        assertEquals(listOf(5L, 130L, 0L), packed.varints(1))
    }

    @Test
    fun aRepeatedVarintFieldMayMixPackedAndUnpackedValues() {
        val mixed =
            parse(
                TestProtoWriter()
                    .varint(1, 9)
                    .packedVarints(1, listOf(1L, 2L))
                    .varint(1, 3)
                    .build(),
            )
        assertEquals(listOf(9L, 1L, 2L, 3L), mixed.varints(1))
    }

    @Test
    fun aPackedBlobThatIsNotVarintsFailsOnlyWhenAskedFor() {
        val message = parse(TestProtoWriter().bytes(1, bytesOf(0x80)).string(2, "fine").build())
        assertEquals("fine", message.string(2))
        assertFailsWith<ProtoFormatException> { message.varints(1) }
    }

    @Test
    fun reads64BitIdsPast2To53AndNegativeInt64Exactly() {
        val big = 6247824327199706550L
        val message = parse(TestProtoWriter().varint(1, big).varint(2, -1L).build())
        assertEquals(big, message.varint(1))
        assertEquals(-1L, message.varint(2))
        assertEquals(Long.MIN_VALUE, parse(TestProtoWriter().varint(3, Long.MIN_VALUE).build()).varint(3))
    }

    @Test
    fun aNestedValueThatIsNotAMessageYieldsNullNotAnError() {
        val bytes =
            TestProtoWriter()
                .message(1, TestProtoWriter().varint(1, 1))
                .bytes(1, bytesOf(0xFF, 0xFF, 0xFF))
                .message(1, TestProtoWriter().varint(1, 3))
                .build()
        val nested = parse(bytes).messages(1).toList()
        assertEquals(3, nested.size)
        assertEquals(1L, nested[0]?.varint(1))
        assertNull(nested[1])
        assertEquals(3L, nested[2]?.varint(1))
    }

    @Test
    fun rejectsTruncatedDataAndUnsupportedWireTypes() {
        assertFailsWith<ProtoFormatException> { parse(bytesOf(0x0A, 0x05, 0x01)) }
        assertFailsWith<ProtoFormatException> { parse(bytesOf(0x08)) }
        // 0x7B is field 15, wire type 3 (a group), which Backup never uses.
        assertFailsWith<ProtoFormatException> { parse(bytesOf(0x7B, 0x00)) }
        // Field number 0 is not valid.
        assertFailsWith<ProtoFormatException> { parse(bytesOf(0x00, 0x01)) }
    }

    @Test
    fun readsFixed64AndFixed32ButOnlyAFloatIsAFloat() {
        val message = parse(TestProtoWriter().double(1, 2.5).float(2, 1.5f).build())
        assertTrue(message.has(1))
        assertNull(message.float(1), "a fixed64 is not a float")
        assertEquals(1.5, message.float(2))
        assertEquals(0L, message.varint(2), "a fixed32 is not a varint")
    }

    @Test
    fun aVarintOfTheWrongTypeIsSkippedForTheLastOneOfTheRightType() {
        val message = parse(TestProtoWriter().varint(1, 4).string(1, "text").build())
        assertEquals(4L, message.varint(1))
        assertEquals("text", message.string(1))
    }

    @Test
    fun invalidUtf8IsReplacedNotRefused() {
        val message = parse(TestProtoWriter().bytes(1, bytesOf(0x61, 0xFF, 0x62)).build())
        val text = assertNotNull(message.string(1))
        assertEquals('a', text.first())
        assertEquals('b', text.last())
    }
}
