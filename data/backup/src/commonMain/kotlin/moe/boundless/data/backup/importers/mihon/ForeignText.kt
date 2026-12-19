package moe.boundless.data.backup.importers.mihon

import kotlin.math.roundToLong

/** The small text rules a foreign converter applies to what it reads: titles, covers, chapter numbers and key parts. */
internal object ForeignText {
    /** The most UTF-8 bytes one key part may take; the sync tables key a row on text columns under unique indexes. */
    const val MAX_KEY_PART_BYTES: Int = 900

    private const val MIN_DOUBLED_LENGTH = 4
    private const val MIN_DOUBLED_HALF = 6
    private const val THOUSANDTHS = 1000.0
    private const val MAX_UTF8_BYTES_PER_UNIT = 3
    private const val FNV_OFFSET: ULong = 0xcbf29ce484222325uL
    private const val FNV_PRIME: Long = 0x100000001b3L
    private const val HIGH_SURROGATE_FIRST = '\uD800'
    private const val HIGH_SURROGATE_LAST = '\uDBFF'
    private const val LOW_SURROGATE_FIRST = '\uDC00'
    private const val LOW_SURROGATE_LAST = '\uDFFF'
    private const val HALF_BITS = 32
    private const val HALF_MASK = 0xffffffffL
    private const val HEX = 16
    private const val HEX_WIDTH = 8

    /** [url] when it is an absolute http(s) URL a cover can load from, else null. */
    fun coverUrlOrNull(url: String?): String? {
        val trimmed = url?.trim() ?: return null
        return trimmed.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    }

    /**
     * [title] trimmed, with a title some sources write twice back to back ("Name" followed by "Name") folded back to one. A
     * half under 6 characters with no space is a real name ("NoNo", "Haha") and is left alone.
     */
    fun cleanTitle(title: String): String {
        val trimmed = title.trim()
        if (trimmed.length >= MIN_DOUBLED_LENGTH && trimmed.length % 2 == 0) {
            val half = trimmed.length / 2
            if (trimmed.substring(0, half) == trimmed.substring(half)) {
                val folded = trimmed.substring(0, half).trim()
                if (half >= MIN_DOUBLED_HALF || folded.contains(' ')) return folded
            }
        }
        return trimmed
    }

    /** A chapter number rounded to the thousandths a source can mean, so a float32 12.1 reads as 12.1 and not 12.100000381. */
    fun cleanChapterNumber(number: Double): Double = (number * THOUSANDTHS).roundToLong() / THOUSANDTHS

    /**
     * A manga or chapter id of another app as a placeholder keeps it: as it is when the cloud tables can store it, else a
     * stable stand-in. A placeholder's ids are compared and never opened, so the stand-in costs nothing.
     */
    fun keyPart(raw: String): String = if (isStorable(raw)) raw else standIn(raw)

    /** Whether [value] can be one part of a cloud key: not empty, no NUL, no lone surrogate, at most 900 bytes. */
    fun isStorable(value: String): Boolean {
        if (value.isEmpty() || value.contains('\u0000') || hasLoneSurrogate(value)) return false
        return value.length * MAX_UTF8_BYTES_PER_UNIT <= MAX_KEY_PART_BYTES || value.encodeToByteArray().size <= MAX_KEY_PART_BYTES
    }

    /** `h-` and 16 hex digits of an FNV-1a hash of [text]'s UTF-16 units, the same on every device. */
    fun standIn(text: String): String {
        var hash = FNV_OFFSET.toLong()
        for (unit in text) {
            hash = hash xor unit.code.toLong()
            hash *= FNV_PRIME
        }
        return "h-${half(hash ushr HALF_BITS)}${half(hash)}"
    }

    private fun half(bits: Long): String = (bits and HALF_MASK).toString(HEX).padStart(HEX_WIDTH, '0')

    private fun hasLoneSurrogate(value: String): Boolean {
        var i = 0
        while (i < value.length) {
            val unit = value[i]
            if (unit in HIGH_SURROGATE_FIRST..HIGH_SURROGATE_LAST) {
                if (i + 1 < value.length && value[i + 1] in LOW_SURROGATE_FIRST..LOW_SURROGATE_LAST) {
                    i += 2
                    continue
                }
                return true
            }
            if (unit in LOW_SURROGATE_FIRST..LOW_SURROGATE_LAST) return true
            i++
        }
        return false
    }
}
