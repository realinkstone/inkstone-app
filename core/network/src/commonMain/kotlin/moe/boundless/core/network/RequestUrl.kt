package moe.boundless.core.network

private const val HEX = "0123456789ABCDEF"
private const val SUB_DELIMITERS = "!$&'()*+,;="
private const val ASCII_LIMIT = 0x80
private const val BYTE_MASK = 0xFF
private const val NIBBLE_MASK = 0x0F
private const val NIBBLE_BITS = 4
private const val ESCAPE_LENGTH = 3

/**
 * The address as `Uri.parse` wrote it in the Flutter client, so every engine sends the same bytes: the fragment is
 * dropped (a server never sees it) and what a path or query may not hold is percent encoded: a space, a bracket, a bar,
 * a non ASCII character as its UTF-8 bytes, a `%` that does not start an escape. An escape already there is kept, so
 * `%2B` stays `%2B` and a `+` stays a `+`. The scheme and authority are left alone, the caller has checked them.
 */
internal fun encodeRequestUrl(url: String): String {
    val withoutFragment = url.substringBefore('#')
    val schemeEnd = withoutFragment.indexOf("://")
    val authorityStart = if (schemeEnd >= 0) schemeEnd + 3 else 0
    val authorityEnd =
        withoutFragment
            .indexOfAny(charArrayOf('/', '?'), authorityStart)
            .let { if (it < 0) withoutFragment.length else it }
    val rest = withoutFragment.substring(authorityEnd)
    if (rest.all { isPlain(it) }) return withoutFragment
    return withoutFragment.substring(0, authorityEnd) + encodeComponent(rest)
}

private fun isPlain(char: Char): Boolean =
    char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char in "-._~:@/?" || char in SUB_DELIMITERS

private fun encodeComponent(text: String): String {
    val bytes = text.encodeToByteArray()
    val out = StringBuilder(bytes.size + bytes.size / 2)
    var index = 0
    while (index < bytes.size) {
        val value = bytes[index].toInt() and BYTE_MASK
        val char = value.toChar()
        if (char == '%' && startsEscape(bytes, index)) {
            out.append('%').append(bytes[index + 1].toInt().toChar()).append(bytes[index + 2].toInt().toChar())
            index += ESCAPE_LENGTH
            continue
        }
        if (value < ASCII_LIMIT && isPlain(char)) {
            out.append(char)
        } else {
            out.append('%').append(HEX[value shr NIBBLE_BITS]).append(HEX[value and NIBBLE_MASK])
        }
        index += 1
    }
    return out.toString()
}

private fun startsEscape(
    bytes: ByteArray,
    index: Int,
): Boolean = index + 2 < bytes.size && isHex(bytes[index + 1]) && isHex(bytes[index + 2])

private fun isHex(byte: Byte): Boolean = byte.toInt().toChar().let { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
