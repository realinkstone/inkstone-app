package moe.boundless.data.sources.descramble

private const val DECIMAL = 10
private const val HEXADECIMAL = 16
private const val HEX_LETTERS_START = 10
private const val SIGN_MAGNITUDE_LIMIT = 9223372036854775808UL

/**
 * Whether Dart's `String.trim` and `int.tryParse` treat [char] as blank: the Unicode white space plus the byte order
 * mark. Kotlin's own definition differs at the edges (it includes the C0 separators and leaves out the byte order mark),
 * and a header value that parsed in the Flutter app must parse here.
 */
internal fun isDartWhitespace(char: Char): Boolean =
    when (char) {
        in '\u0009'..'\u000D', ' ', '\u0085', '\u00A0', '\u1680', in '\u2000'..'\u200A' -> true
        '\u2028', '\u2029', '\u202F', '\u205F', '\u3000', '\uFEFF' -> true
        else -> false
    }

/** [this] without the blanks Dart's `trim` removes. */
internal fun String.trimDart(): String = trim(::isDartWhitespace)

/**
 * Dart's `int.tryParse` on a 64 bit integer: blanks around the text are ignored, then an optional sign, then decimal
 * digits or `0x` and hexadecimal digits. A decimal that does not fit a signed 64 bit value is refused, and so is a negative
 * hexadecimal below it, while a positive hexadecimal up to 64 bits wraps (`0xFFFFFFFFFFFFFFFF` is -1).
 */
internal fun parseDartInt(text: String): Long? {
    val body = text.trimDart()
    var index = 0
    var negative = false
    if (body.isNotEmpty() && (body[0] == '-' || body[0] == '+')) {
        negative = body[0] == '-'
        index = 1
    }
    val hex = body.startsWith("0x", index, ignoreCase = true)
    if (hex) index += 2
    if (index >= body.length) return null
    val radix = if (hex) HEXADECIMAL else DECIMAL
    var magnitude = 0UL
    for (position in index until body.length) {
        val digit = digitValue(body[position], radix)?.toULong() ?: return null
        if (magnitude > (ULong.MAX_VALUE - digit) / radix.toULong()) return null
        magnitude = magnitude * radix.toULong() + digit
    }
    val limit =
        when {
            negative -> SIGN_MAGNITUDE_LIMIT
            hex -> ULong.MAX_VALUE
            else -> Long.MAX_VALUE.toULong()
        }
    if (magnitude > limit) return null
    val value = magnitude.toLong()
    return if (negative) -value else value
}

private fun digitValue(
    char: Char,
    radix: Int,
): Int? {
    val value =
        when (char) {
            in '0'..'9' -> char - '0'
            in 'a'..'f' -> char - 'a' + HEX_LETTERS_START
            in 'A'..'F' -> char - 'A' + HEX_LETTERS_START
            else -> return null
        }
    return if (value < radix) value else null
}
