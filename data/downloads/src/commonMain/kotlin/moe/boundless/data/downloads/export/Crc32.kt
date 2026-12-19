package moe.boundless.data.downloads.export

/** The CRC-32 a zip entry carries (polynomial 0xEDB88320). */
internal object Crc32 {
    private val table =
        IntArray(TABLE_SIZE) { n ->
            var c = n
            repeat(BITS) { c = if (c and 1 != 0) POLYNOMIAL xor (c ushr 1) else c ushr 1 }
            c
        }

    /** [crc] continued over [length] bytes of [bytes] from [offset]. Start from 0. */
    fun update(
        crc: Int,
        bytes: ByteArray,
        offset: Int = 0,
        length: Int = bytes.size,
    ): Int {
        var c = crc.inv()
        for (i in offset until offset + length) c = table[(c xor bytes[i].toInt()) and 0xFF] xor (c ushr 8)
        return c.inv()
    }

    private const val TABLE_SIZE = 256
    private const val BITS = 8
    private const val POLYNOMIAL = -306674912 // 0xEDB88320
}
