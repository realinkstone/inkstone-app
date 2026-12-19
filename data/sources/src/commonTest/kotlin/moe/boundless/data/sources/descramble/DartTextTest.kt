package moe.boundless.data.sources.descramble

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Dart's `int.tryParse` and `String.trim`, against what the Dart VM printed for the same text. */
class DartTextTest {
    private class Parse(
        val text: String,
        val value: Long?,
    )

    private val parses =
        listOf(
            Parse("123", 123L),
            Parse("+5", 5L),
            Parse("-5", -5L),
            Parse(" 5", 5L),
            Parse("5 ", 5L),
            Parse("\t5\n", 5L),
            Parse("0x1F", 31L),
            Parse("-0x1F", -31L),
            Parse("+0x1F", 31L),
            Parse("0X1f", 31L),
            Parse("0x", null),
            Parse("", null),
            Parse(" ", null),
            Parse("abc", null),
            Parse("1_000", null),
            Parse("9223372036854775807", 9223372036854775807L),
            Parse("9223372036854775808", null),
            Parse("-9223372036854775808", Long.MIN_VALUE),
            Parse("-9223372036854775809", null),
            Parse("0xFFFFFFFFFFFFFFFF", -1L),
            Parse("0x8000000000000000", Long.MIN_VALUE),
            Parse("0x10000000000000000", null),
            Parse("\u0663", null),
            Parse("1e3", null),
            Parse("12.5", null),
            Parse("\u00a05", 5L),
            Parse("\ufeff5", 5L),
            Parse("\u20285", 5L),
            Parse("\u18e05", null),
            Parse("00012", 12L),
            Parse("-0", 0L),
            Parse("+", null),
            Parse("-", null),
            Parse("\u002D\u002D5", null),
            Parse("0b11", null),
            Parse("0o7", null),
            Parse("\uff15", null),
            Parse("12 3", null),
            Parse("0x 1F", null),
            Parse("- 5", null),
            Parse("\u001c5", null),
        )

    @Test
    fun `integers parse like the Dart VM parses them`() {
        for (case in parses) {
            assertEquals(case.value, parseDartInt(case.text), "text ${case.text}")
        }
    }

    @Test
    fun `the largest and smallest 64 bit values parse and one beyond does not`() {
        assertEquals(Long.MAX_VALUE, parseDartInt("9223372036854775807"))
        assertEquals(Long.MIN_VALUE, parseDartInt("-9223372036854775808"))
        assertNull(parseDartInt("9223372036854775808"))
        assertNull(parseDartInt("-9223372036854775809"))
        assertNull(parseDartInt("99999999999999999999999999"))
    }

    @Test
    fun `hexadecimal wraps like an unsigned 64 bit value when positive`() {
        assertEquals(-1L, parseDartInt("0xFFFFFFFFFFFFFFFF"))
        assertEquals(Long.MIN_VALUE, parseDartInt("0x8000000000000000"))
        assertEquals(Long.MIN_VALUE, parseDartInt("-0x8000000000000000"))
        assertNull(parseDartInt("-0xFFFFFFFFFFFFFFFF"))
        assertNull(parseDartInt("0x10000000000000000"))
    }

    @Test
    fun `blank is exactly the set Dart trims`() {
        val dartBlank =
            setOf(0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0x85, 0xA0, 0x1680, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000, 0xFEFF) +
                (0x2000..0x200A)
        for (code in 0..0xFFFF) {
            assertEquals(code in dartBlank, isDartWhitespace(code.toChar()), "code $code")
        }
    }

    @Test
    fun `trim removes blanks on both sides and keeps the inside`() {
        assertEquals("a b", "\u00A0 a b\uFEFF\t".trimDart())
        assertEquals("", " \u3000".trimDart())
        assertEquals("\u001Ca\u001C", "\u001Ca\u001C".trimDart())
        assertEquals("a", "\uFEFF a \u200A".trimDart())
    }
}
