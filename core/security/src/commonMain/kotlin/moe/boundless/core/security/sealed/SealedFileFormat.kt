package moe.boundless.core.security.sealed

import okio.Buffer

/**
 * The bytes of the one secrets file: a map of key to sealed value. Keys are plain text because they are not secret;
 * every value is already sealed. Layout: `BSEC`, a version byte, the entry count, then per entry the key length, the key
 * as UTF-8, the blob length and the blob, all lengths as big endian ints.
 */
internal object SealedFileFormat {
    private const val MAGIC = "BSEC"
    private const val MAGIC_BYTES = 4L
    private const val VERSION = 1
    private const val HEADER_BYTES = MAGIC_BYTES + 1 + Int.SIZE_BYTES
    private const val MIN_ENTRY_BYTES = 2 * Int.SIZE_BYTES

    fun encode(entries: Map<String, ByteArray>): ByteArray {
        val out = Buffer()
        out.writeUtf8(MAGIC)
        out.writeByte(VERSION)
        out.writeInt(entries.size)
        for ((key, blob) in entries) {
            val keyBytes = key.encodeToByteArray()
            out.writeInt(keyBytes.size)
            out.write(keyBytes)
            out.writeInt(blob.size)
            out.write(blob)
        }
        return out.readByteArray()
    }

    /** The entries, or null when [bytes] are not a file this version wrote, whole. A length is checked before it is trusted. */
    fun decode(bytes: ByteArray): Map<String, ByteArray>? {
        val input = Buffer().write(bytes)
        if (input.size < HEADER_BYTES) return null
        if (input.readUtf8(MAGIC_BYTES) != MAGIC) return null
        if (input.readByte().toInt() != VERSION) return null
        val count = input.readInt()
        if (count < 0 || count > input.size / MIN_ENTRY_BYTES) return null
        val entries = LinkedHashMap<String, ByteArray>(count)
        repeat(count) {
            val key = input.readChunk()?.decodeToString() ?: return null
            val blob = input.readChunk() ?: return null
            entries[key] = blob
        }
        return if (input.exhausted()) entries else null
    }

    private fun Buffer.readChunk(): ByteArray? {
        if (size < Int.SIZE_BYTES) return null
        val length = readInt()
        if (length < 0 || length > size) return null
        return readByteArray(length.toLong())
    }
}
