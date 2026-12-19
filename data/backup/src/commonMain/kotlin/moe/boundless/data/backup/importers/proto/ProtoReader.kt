package moe.boundless.data.backup.importers.proto

import okio.BufferedSource
import okio.ByteString

/** Bytes that are not a well formed protobuf message. A file that is not a backup at all ends up here. */
internal class ProtoFormatException(
    message: String,
) : Exception(message)

/**
 * A streaming protobuf wire reader (backup 8.2): it walks the fields of one message in a [BufferedSource] without holding
 * the message. [next] moves to the next field header, then exactly one of [varint], [fixed32], [fixed64], [bytes],
 * [bytesWithin] or [skip] takes the value (a value left alone is skipped by the next [next]). The Mihon converter reads
 * the top level this way, one manga at a time, and parses each value it keeps with [ProtoMessage].
 *
 * Truncated data and bad tags throw [ProtoFormatException]. An [okio.IOException] from the source, such as damaged gzip
 * data, passes through unchanged, so a broken stream is told apart from bytes that are not protobuf.
 */
internal class ProtoReader(
    private val source: BufferedSource,
) {
    /** The number of the field [next] moved to. */
    var field: Int = 0
        private set

    /** The wire type of the field [next] moved to: 0 varint, 1 fixed64, 2 length delimited, 5 fixed32. */
    var wireType: Int = 0
        private set

    private var pending = false

    /** Whether the source holds no more bytes. */
    fun atEnd(): Boolean = source.exhausted()

    /** Moves to the next field and returns true, or returns false at the clean end of the message. */
    fun next(): Boolean {
        if (pending) skip()
        if (source.exhausted()) return false
        val tag = readVarint()
        val number = tag shr TAG_SHIFT
        if (number <= 0) throw ProtoFormatException(INVALID_FIELD)
        val wire = (tag and WIRE_MASK).toInt()
        if (wire != VARINT && wire != FIXED64 && wire != LENGTH_DELIMITED && wire != FIXED32) {
            throw ProtoFormatException(UNSUPPORTED_WIRE)
        }
        field = if (number > Int.MAX_VALUE) Int.MAX_VALUE else number.toInt()
        wireType = wire
        pending = true
        return true
    }

    /** The value of a varint field as an int64; an int32, a bool or an enum is the same bits. */
    fun varint(): Long {
        pending = false
        return readVarint()
    }

    /** The four bytes of a fixed32 field, little endian. */
    fun fixed32(): Int {
        pending = false
        need(FIXED32_BYTES)
        return source.readIntLe()
    }

    /** The eight bytes of a fixed64 field, little endian. */
    fun fixed64(): Long {
        pending = false
        need(FIXED64_BYTES)
        return source.readLongLe()
    }

    /** The value of a length delimited field. The length is checked against what is left, so a lie costs no memory. */
    fun bytes(): ByteString {
        pending = false
        val length = readLength()
        need(length)
        return source.readByteString(length)
    }

    /**
     * The value of a length delimited field, or null when it is longer than [maxBytes], in which case it has been skipped
     * without being held. A hostile length therefore cannot make a pass buffer the rest of the file.
     */
    fun bytesWithin(maxBytes: Long): ByteString? {
        pending = false
        val length = readLength()
        if (length > maxBytes) {
            skipBytes(length)
            return null
        }
        need(length)
        return source.readByteString(length)
    }

    /** Takes the value of the current field and drops it. */
    fun skip() {
        pending = false
        when (wireType) {
            VARINT -> readVarint()
            FIXED64 -> skipBytes(FIXED64_BYTES)
            FIXED32 -> skipBytes(FIXED32_BYTES)
            else -> skipBytes(readLength())
        }
    }

    private fun readLength(): Long {
        val length = readVarint()
        if (length < 0) throw ProtoFormatException(TRUNCATED)
        return length
    }

    // Past 63 bits there is nothing left to hold, which only a negative int64's tenth byte reaches, and only its low bit.
    private fun readVarint(): Long {
        var result = 0L
        var shift = 0
        while (true) {
            need(1)
            val byte = source.readByte().toInt()
            if (shift < Long.SIZE_BITS) result = result or ((byte and PAYLOAD_MASK).toLong() shl shift)
            if (byte and CONTINUATION == 0) return result
            shift += PAYLOAD_BITS
            if (shift >= MAX_VARINT_SHIFT) throw ProtoFormatException(NUMBER_TOO_LONG)
        }
    }

    private fun need(count: Long) {
        if (!source.request(count)) throw ProtoFormatException(TRUNCATED)
    }

    // Skips by what is buffered, so an enormous claimed length is never requested whole.
    private fun skipBytes(count: Long) {
        var left = count
        while (left > 0) {
            need(1)
            val step = minOf(left, source.buffer.size)
            source.skip(step)
            left -= step
        }
    }

    /** The wire types and the messages of this format. */
    companion object {
        const val VARINT: Int = 0
        const val FIXED64: Int = 1
        const val LENGTH_DELIMITED: Int = 2
        const val FIXED32: Int = 5

        private const val FIXED32_BYTES = 4L
        private const val FIXED64_BYTES = 8L
        private const val TAG_SHIFT = 3
        private const val WIRE_MASK = 7L
        private const val PAYLOAD_MASK = 0x7F
        private const val CONTINUATION = 0x80
        private const val PAYLOAD_BITS = 7
        private const val MAX_VARINT_SHIFT = 70

        const val TRUNCATED: String = "Truncated protobuf data."
        const val NUMBER_TOO_LONG: String = "Protobuf number is too long."
        const val INVALID_FIELD: String = "Protobuf field number is invalid."
        const val UNSUPPORTED_WIRE: String = "Protobuf wire type is not supported."
    }
}
