package moe.boundless.data.sources.engine.host

private const val BYTE_MAX = 0xFF
private const val PADDING_MAX = 2
private const val GROUP = 4
private const val SEXTET_BITS = 6
private const val BYTE_BITS = 8
private const val LOWER_START = 26
private const val DIGIT_START = 52
private const val PLUS_VALUE = 62
private const val SLASH_VALUE = 63
private const val NOT_BASE64 = -1

/**
 * The bytes a source meant by the `base64` field of `App.descrambleImage`. Two conventions reach here: real base64, and
 * a byte string with one character per byte, which is what the `data` of an image response is. Text made only of the
 * base64 alphabet and up to two closing `=` that decodes is base64, anything else is read one byte per character. Null
 * when a character is above 255 and so cannot be a byte.
 *
 * Real image bytes nearly always contain a character outside the alphabet, which is what tells the two apart.
 */
internal fun imageBytesOf(text: String): ByteArray? {
    if (looksLikeBase64(text)) decodeBase64OrNull(text)?.let { return it }
    if (text.any { it.code > BYTE_MAX }) return null
    return ByteArray(text.length) { text[it].code.toByte() }
}

private fun looksLikeBase64(text: String): Boolean {
    val body = text.trimEnd('=')
    return text.length - body.length <= PADDING_MAX && body.all { sextetOf(it) != NOT_BASE64 }
}

/** Standard base64 with its padding, as Dart's decoder reads it: missing padding is a refusal, odd closing bits are not. */
private fun decodeBase64OrNull(text: String): ByteArray? {
    if (text.length % GROUP != 0) return null
    val body = text.trimEnd('=')
    val out = ByteArray(body.length * SEXTET_BITS / BYTE_BITS)
    var written = 0
    var accumulated = 0
    var bits = 0
    for (char in body) {
        accumulated = (accumulated shl SEXTET_BITS) or sextetOf(char)
        bits += SEXTET_BITS
        if (bits >= BYTE_BITS) {
            bits -= BYTE_BITS
            out[written++] = (accumulated shr bits).toByte()
            accumulated = accumulated and ((1 shl bits) - 1)
        }
    }
    return out
}

private fun sextetOf(char: Char): Int =
    when (char) {
        in 'A'..'Z' -> char - 'A'
        in 'a'..'z' -> char - 'a' + LOWER_START
        in '0'..'9' -> char - '0' + DIGIT_START
        '+' -> PLUS_VALUE
        '/' -> SLASH_VALUE
        else -> NOT_BASE64
    }
