package moe.boundless.data.backup.importers.proto

import okio.Buffer
import okio.ByteString.Companion.encodeUtf8

/**
 * The same builder as `ProtoWriter` in :data:testing, for the tests in this source set, which cannot see that module (its
 * dependency is declared for jvmTest only). Writes a message the way Mihon's kotlinx.serialization does; the reader under
 * test is written against the format, not against this writer.
 */
internal class TestProtoWriter {
    private val out = Buffer()

    fun varint(
        field: Int,
        value: Long,
    ): TestProtoWriter {
        tag(field, 0)
        varintValue(value)
        return this
    }

    fun varint(
        field: Int,
        value: Int,
    ): TestProtoWriter = varint(field, value.toLong())

    fun boolean(
        field: Int,
        value: Boolean,
    ): TestProtoWriter = varint(field, if (value) 1L else 0L)

    fun bytes(
        field: Int,
        value: ByteArray,
    ): TestProtoWriter {
        tag(field, 2)
        varintValue(value.size.toLong())
        out.write(value)
        return this
    }

    fun string(
        field: Int,
        value: String,
    ): TestProtoWriter = bytes(field, value.encodeUtf8().toByteArray())

    fun message(
        field: Int,
        inner: TestProtoWriter,
    ): TestProtoWriter = bytes(field, inner.build())

    fun float(
        field: Int,
        value: Float,
    ): TestProtoWriter {
        tag(field, 5)
        out.writeIntLe(value.toRawBits())
        return this
    }

    fun double(
        field: Int,
        value: Double,
    ): TestProtoWriter {
        tag(field, 1)
        out.writeLongLe(value.toRawBits())
        return this
    }

    fun packedVarints(
        field: Int,
        values: List<Long>,
    ): TestProtoWriter {
        val inner = TestProtoWriter()
        for (value in values) inner.varintValue(value)
        return bytes(field, inner.build())
    }

    fun build(): ByteArray = out.snapshot().toByteArray()

    private fun tag(
        field: Int,
        wireType: Int,
    ) = varintValue((field.toLong() shl 3) or wireType.toLong())

    private fun varintValue(value: Long) {
        var rest = value
        while ((rest and 0x7FL.inv()) != 0L) {
            out.writeByte(((rest and 0x7FL) or 0x80L).toInt())
            rest = rest ushr 7
        }
        out.writeByte(rest.toInt())
    }
}
