package moe.boundless.data.testing

import okio.Buffer
import okio.ByteString.Companion.encodeUtf8

/**
 * Writes a protobuf message the way Mihon's kotlinx.serialization does, to build `.tachibk` fixtures in tests. The reader
 * under test is written against the format, not against this writer. Every call returns the writer, so fields chain.
 */
public class ProtoWriter {
    private val out = Buffer()

    /** A varint field. A negative [value] takes the ten byte form of an int64. */
    public fun varint(
        field: Int,
        value: Long,
    ): ProtoWriter {
        tag(field, VARINT)
        varintValue(value)
        return this
    }

    /** A varint field from an [Int]. */
    public fun varint(
        field: Int,
        value: Int,
    ): ProtoWriter = varint(field, value.toLong())

    /** A bool field, 1 or 0. */
    public fun boolean(
        field: Int,
        value: Boolean,
    ): ProtoWriter = varint(field, if (value) 1L else 0L)

    /** A length delimited field holding [value] as it is. */
    public fun bytes(
        field: Int,
        value: ByteArray,
    ): ProtoWriter {
        tag(field, LENGTH_DELIMITED)
        varintValue(value.size.toLong())
        out.write(value)
        return this
    }

    /** A string field, UTF-8. */
    public fun string(
        field: Int,
        value: String,
    ): ProtoWriter = bytes(field, value.encodeUtf8().toByteArray())

    /** A nested message field. */
    public fun message(
        field: Int,
        inner: ProtoWriter,
    ): ProtoWriter = bytes(field, inner.build())

    /** A float field: four bytes, little endian. */
    public fun float(
        field: Int,
        value: Float,
    ): ProtoWriter {
        tag(field, FIXED32)
        out.writeIntLe(value.toRawBits())
        return this
    }

    /** A double field: eight bytes, little endian. */
    public fun double(
        field: Int,
        value: Double,
    ): ProtoWriter {
        tag(field, FIXED64)
        out.writeLongLe(value.toRawBits())
        return this
    }

    /** A repeated varint field in its packed form: one length delimited blob of varints. */
    public fun packedVarints(
        field: Int,
        values: List<Long>,
    ): ProtoWriter {
        val inner = ProtoWriter()
        for (value in values) inner.varintValue(value)
        return bytes(field, inner.build())
    }

    /** The bytes written so far. */
    public fun build(): ByteArray = out.snapshot().toByteArray()

    private fun tag(
        field: Int,
        wireType: Int,
    ) {
        varintValue(((field.toLong() shl TAG_SHIFT) or wireType.toLong()))
    }

    private fun varintValue(value: Long) {
        var rest = value
        while ((rest and PAYLOAD_MASK.inv()) != 0L) {
            out.writeByte(((rest and PAYLOAD_MASK) or CONTINUATION_MASK).toInt())
            rest = rest ushr PAYLOAD_BITS
        }
        out.writeByte(rest.toInt())
    }

    private companion object {
        const val VARINT = 0
        const val FIXED64 = 1
        const val LENGTH_DELIMITED = 2
        const val FIXED32 = 5
        const val TAG_SHIFT = 3
        const val PAYLOAD_BITS = 7
        const val PAYLOAD_MASK = 0x7FL
        const val CONTINUATION_MASK = 0x80L
    }
}
