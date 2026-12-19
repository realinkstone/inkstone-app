package moe.boundless.data.backup.importers.proto

import okio.Buffer
import okio.ByteString

/**
 * One protobuf message split into its fields, just enough to read a Mihon backup without a schema. A nested message stays
 * raw bytes until [messages] asks for it, so a message type the importer never reads costs nothing and cannot fail the
 * file. Scalars follow protobuf's rule that the last value on the wire wins; repeated fields keep every value in order.
 *
 * Only the message in hand is held. The top level of a file is read with [ProtoReader] instead, one field at a time.
 */
internal class ProtoMessage private constructor(
    private val size: Int,
    private val numbers: IntArray,
    private val wires: IntArray,
    private val scalars: LongArray,
    private val blobs: Array<ByteString?>,
) {
    /** Whether [field] appears at all, whatever its wire type. */
    fun has(field: Int): Boolean = indexOfFirst(field) >= 0

    /** How many values [field] carries, or 0 when it is absent. */
    fun count(field: Int): Int {
        var found = 0
        for (i in 0 until size) if (numbers[i] == field) found++
        return found
    }

    /**
     * The varint at [field] (an int32, int64, bool or enum), or [fallback] when it is absent. Protobuf leaves a field out
     * when it holds its default, so the caller states what that default is.
     */
    fun varint(
        field: Int,
        fallback: Long = 0L,
    ): Long {
        val at = lastIndexOf(field, ProtoReader.VARINT)
        return if (at < 0) fallback else scalars[at]
    }

    /** A bool field. [fallback] is what an absent field means, which is not always false: Mihon's `favorite` is true. */
    fun boolean(
        field: Int,
        fallback: Boolean = false,
    ): Boolean = varint(field, if (fallback) 1L else 0L) != 0L

    /** The string at [field] (invalid UTF-8 is replaced, not refused), or null when it is absent or empty. */
    fun string(field: Int): String? {
        val at = lastIndexOf(field, ProtoReader.LENGTH_DELIMITED)
        if (at < 0) return null
        return blobs[at]?.utf8()?.takeIf { it.isNotEmpty() }
    }

    /** Every string at [field], in wire order, without the empty ones. */
    fun strings(field: Int): List<String> {
        val out = ArrayList<String>()
        for (i in 0 until size) {
            if (numbers[i] != field || wires[i] != ProtoReader.LENGTH_DELIMITED) continue
            val text = blobs[i]?.utf8() ?: continue
            if (text.isNotEmpty()) out.add(text)
        }
        return out
    }

    /** The float at [field] as a double, or null when it is absent. */
    fun float(field: Int): Double? {
        val at = lastIndexOf(field, ProtoReader.FIXED32)
        return if (at < 0) null else Float.fromBits(scalars[at].toInt()).toDouble()
    }

    /**
     * Every int in a repeated varint field, whether the writer packed them into one length delimited blob or sent them one
     * by one. A packed blob that is not a run of varints throws [ProtoFormatException].
     */
    fun varints(field: Int): List<Long> {
        val out = ArrayList<Long>()
        for (i in 0 until size) {
            if (numbers[i] != field) continue
            when (wires[i]) {
                ProtoReader.VARINT -> out.add(scalars[i])
                ProtoReader.LENGTH_DELIMITED -> blobs[i]?.let { unpack(it, out) }
            }
        }
        return out
    }

    /**
     * Every nested message at [field], in wire order, each parsed when the sequence reaches it. A value that is not itself a
     * well formed message yields null, so a caller can count it as unreadable and still read the rest.
     */
    fun messages(field: Int): Sequence<ProtoMessage?> =
        sequence {
            for (i in 0 until size) {
                if (numbers[i] != field || wires[i] != ProtoReader.LENGTH_DELIMITED) continue
                yield(blobs[i]?.let { parseOrNull(it) })
            }
        }

    private fun indexOfFirst(field: Int): Int {
        for (i in 0 until size) if (numbers[i] == field) return i
        return -1
    }

    private fun lastIndexOf(
        field: Int,
        wire: Int,
    ): Int {
        for (i in size - 1 downTo 0) if (numbers[i] == field && wires[i] == wire) return i
        return -1
    }

    private fun unpack(
        blob: ByteString,
        into: MutableList<Long>,
    ) {
        val reader = ProtoReader(Buffer().write(blob))
        while (!reader.atEnd()) into.add(reader.varint())
    }

    /** Parsing a message from its bytes. */
    companion object {
        private const val FIRST_CAPACITY = 8

        /** Splits [bytes] into fields. Throws [ProtoFormatException] when they are not a well formed message. */
        fun parse(bytes: ByteString): ProtoMessage {
            val reader = ProtoReader(Buffer().write(bytes))
            var size = 0
            var numbers = IntArray(FIRST_CAPACITY)
            var wires = IntArray(FIRST_CAPACITY)
            var scalars = LongArray(FIRST_CAPACITY)
            var blobs = arrayOfNulls<ByteString>(FIRST_CAPACITY)
            while (reader.next()) {
                if (size == numbers.size) {
                    val grown = size * 2
                    numbers = numbers.copyOf(grown)
                    wires = wires.copyOf(grown)
                    scalars = scalars.copyOf(grown)
                    blobs = blobs.copyOf(grown)
                }
                numbers[size] = reader.field
                wires[size] = reader.wireType
                when (reader.wireType) {
                    ProtoReader.VARINT -> scalars[size] = reader.varint()
                    ProtoReader.FIXED64 -> scalars[size] = reader.fixed64()
                    ProtoReader.FIXED32 -> scalars[size] = reader.fixed32().toLong()
                    else -> blobs[size] = reader.bytes()
                }
                size++
            }
            return ProtoMessage(size, numbers, wires, scalars, blobs)
        }

        /** [parse], or null for bytes that are not a well formed message. */
        fun parseOrNull(bytes: ByteString): ProtoMessage? =
            try {
                parse(bytes)
            } catch (e: ProtoFormatException) {
                null
            }
    }
}
