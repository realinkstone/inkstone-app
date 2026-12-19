package moe.boundless.data.sources.descramble

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotSame

/**
 * Layer one against `_decodeEncodedBytes` of lib/sources/image_descrambler.dart, apart from algorithm 2 which has its own
 * test. The expected arrays are what that function returned for the same input when it was run.
 */
class EncodedBytesTest {
    private val plain = unsignedBytes(*IntArray(40) { (it * 7 + 3) and 0xFF })

    private val zeros16 = ByteArray(16)

    private fun decode(
        seed: Long,
        length: Long,
        algo: String?,
        data: ByteArray = plain,
    ): ByteArray = decodeEncodedBytes(data, seed, length, algo)

    @Test
    fun `lcg keystreams match the Dart generator`() {
        val expected =
            mapOf(
                1L to intsOf("73 203 147 64 131 195 64 148 207 130 9 243 189", "47 70 137"),
                12345L to intsOf("41 0 121 159 175 21 111 132 132 205 19 149 182", "158 175 77"),
                2147483647L to intsOf("201 160 208 233 17 239 157 45 56 75 109 166 236", "156 20 119"),
                -1L to intsOf("73 32 80 105 145 111 29 173 184 203 237 38 108", "28 148 247"),
                4294967297L to intsOf("73 203 147 64 131 195 64 148 207 130 9 243 189", "47 70 137"),
                9007199254740993L to intsOf("73 203 147 64 131 195 64 148 207 130 9 243 189", "47 70 137"),
                305419896L to intsOf("193 58 98 20 177 248 152 16 106 44 211 150 166", "89 221 99"),
                0L to intsOf("73 246 113 212 10 25 174 161 195 166 123 141 21", "166 109 192"),
            )
        for ((seed, keys) in expected) {
            assertContentEquals(unsignedBytes(*keys), Keystream.Lcg.xor(zeros16, seed, 16), "seed $seed")
        }
    }

    @Test
    fun `xorshift keystreams match the Dart generator`() {
        val expected =
            listOf(
                Triple(1L, Keystream.XorshiftOddLow, intsOf("33 1 197 79 209 208 26 178 37 116 203 55 138", "174 245 177")),
                Triple(1L, Keystream.XorshiftRawLow, intsOf("33 1 197 79 209 208 26 178 37 116 203 55 138", "174 245 177")),
                Triple(1L, Keystream.XorshiftOddHigh, intsOf("0 4 157 18 142 44 37 25 119 173 158 89 180", "4 5 201")),
                Triple(2L, Keystream.XorshiftOddLow, intsOf("99 3 71 73 203 243 67 4 15 79 1 10 131", "138 203 79")),
                Triple(2L, Keystream.XorshiftRawLow, intsOf("66 2 130 6 26 35 89 182 42 59 202 61 9", "36 62 254")),
                Triple(2L, Keystream.XorshiftOddHigh, intsOf("0 12 180 113 109 28 205 74 63 255 215 166 169", "184 6 67")),
                Triple(12345L, Keystream.XorshiftOddLow, intsOf("122 175 160 234 211 98 152 56 120 76 190 223 66", "103 11 252")),
                Triple(12345L, Keystream.XorshiftRawLow, intsOf("122 175 160 234 211 98 152 56 120 76 190 223 66", "103 11 252")),
                Triple(12345L, Keystream.XorshiftOddHigh, intsOf("198 101 167 116 42 195 255 219 140 130 44 29 76", "8 171 77")),
                Triple(2463534242L, Keystream.XorshiftOddLow, intsOf("66 123 101 49 48 58 232 143 226 77 166 58 44", "214 227 49")),
                Triple(2463534242L, Keystream.XorshiftRawLow, intsOf("99 122 160 126 225 234 242 61 199 57 109 13 166", "120 22 128")),
                Triple(2463534242L, Keystream.XorshiftOddHigh, intsOf("43 144 230 101 92 58 117 48 91 51 218 226 24", "224 113 93")),
                Triple(-1L, Keystream.XorshiftOddLow, intsOf("31 255 67 218 145 236 176 251 242 15 239 252 52", "168 226 133")),
                Triple(-1L, Keystream.XorshiftRawLow, intsOf("31 255 67 218 145 236 176 251 242 15 239 252 52", "168 226 133")),
                Triple(-1L, Keystream.XorshiftOddHigh, intsOf("0 252 116 241 122 152 101 16 178 101 228 223 112", "182 154 30")),
                Triple(4294967301L, Keystream.XorshiftOddLow, intsOf("165 5 193 67 229 183 227 225 133 49 55 217 161", "218 123 203")),
                Triple(4294967301L, Keystream.XorshiftRawLow, intsOf("165 5 193 67 229 183 227 225 133 49 55 217 161", "218 123 203")),
                Triple(4294967301L, Keystream.XorshiftOddHigh, intsOf("0 20 206 213 73 77 231 124 22 70 172 218 112", "54 99 91")),
            )
        for ((seed, keystream, keys) in expected) {
            assertContentEquals(unsignedBytes(*keys), keystream.xor(zeros16, seed, 16), "seed $seed $keystream")
        }
    }

    @Test
    fun `the plain keystream is the default for any algorithm but 2`() {
        val expected = decode(12345, 40, null)
        for (algo in listOf("1", "3", "", "x", "02", " 2")) {
            assertContentEquals(expected, decode(12345, 40, algo), "algo $algo")
        }
    }

    @Test
    fun `lcg decoding matches the Dart function`() {
        val cases =
            listOf(
                Triple(
                    12345L,
                    40L,
                    intsOf(
                        "42 10 104 135 176 51 66 176 191 143 90 197 225",
                        "192 202 33 133 76 212 82 129 20 206 126 214 246",
                        "94 74 220 164 10 0 169 13 87 58 235 217 228",
                        "164",
                    ),
                ),
                Triple(
                    12345L,
                    20L,
                    intsOf(
                        "42 10 104 135 176 51 66 176 191 143 90 197 225",
                        "192 202 33 133 76 212 82 143 150 157 164 171 178",
                        "185 192 199 206 213 220 227 234 241 248 255 6 13",
                        "20",
                    ),
                ),
                Triple(
                    12345L,
                    100L,
                    intsOf(
                        "42 10 104 135 176 51 66 176 191 143 90 197 225",
                        "192 202 33 133 76 212 82 129 20 206 126 214 246",
                        "94 74 220 164 10 0 169 13 87 58 235 217 228",
                        "164",
                    ),
                ),
                Triple(
                    12345L,
                    0L,
                    intsOf(
                        "3 10 17 24 31 38 45 52 59 66 73 80 87",
                        "94 101 108 115 122 129 136 143 150 157 164 171 178",
                        "185 192 199 206 213 220 227 234 241 248 255 6 13",
                        "20",
                    ),
                ),
                Triple(
                    12345L,
                    -3L,
                    intsOf(
                        "3 10 17 24 31 38 45 52 59 66 73 80 87",
                        "94 101 108 115 122 129 136 143 150 157 164 171 178",
                        "185 192 199 206 213 220 227 234 241 248 255 6 13",
                        "20",
                    ),
                ),
                Triple(
                    12345L,
                    5L,
                    intsOf(
                        "42 10 104 135 176 38 45 52 59 66 73 80 87",
                        "94 101 108 115 122 129 136 143 150 157 164 171 178",
                        "185 192 199 206 213 220 227 234 241 248 255 6 13",
                        "20",
                    ),
                ),
                Triple(
                    987654321L,
                    40L,
                    intsOf(
                        "163 158 43 17 234 233 153 137 157 253 1 93 2",
                        "75 188 254 227 228 66 163 111 154 141 173 79 201",
                        "78 81 124 162 56 247 2 109 193 67 181 85 133",
                        "87",
                    ),
                ),
                Triple(
                    987654321L,
                    20L,
                    intsOf(
                        "163 158 43 17 234 233 153 137 157 253 1 93 2",
                        "75 188 254 227 228 66 163 143 150 157 164 171 178",
                        "185 192 199 206 213 220 227 234 241 248 255 6 13",
                        "20",
                    ),
                ),
                Triple(
                    987654321L,
                    5L,
                    intsOf(
                        "163 158 43 17 234 38 45 52 59 66 73 80 87",
                        "94 101 108 115 122 129 136 143 150 157 164 171 178",
                        "185 192 199 206 213 220 227 234 241 248 255 6 13",
                        "20",
                    ),
                ),
            )
        for ((seed, length, expected) in cases) {
            assertContentEquals(unsignedBytes(*expected), decode(seed, length, null), "seed $seed length $length")
        }
    }

    @Test
    fun `only the first length bytes change`() {
        val decoded = decode(12345, 8, null)
        assertContentEquals(plain.copyOfRange(8, 40), decoded.copyOfRange(8, 40))
        assertEquals(false, plain.copyOfRange(0, 8).contentEquals(decoded.copyOfRange(0, 8)))
    }

    @Test
    fun `a length of zero or less changes nothing but still copies`() {
        val lengths = listOf(0L, -1L, -3L, Int.MIN_VALUE.toLong(), -2147483649L, -4294967291L, Long.MIN_VALUE)
        for (length in lengths) {
            val decoded = decode(12345, length, null)
            assertContentEquals(plain, decoded, "length $length")
            assertNotSame(plain, decoded)
        }
    }

    @Test
    fun `a length below the Int range is negative and changes nothing like in Dart`() {
        // Narrowing these to Int wraps them to 2147483647, 7 and 5 bytes, where Dart's loop never runs.
        for (length in listOf(-2147483649L, -4294967289L, -4294967291L)) {
            for (algo in listOf(null, "2")) {
                assertContentEquals(plain, decode(12345, length, algo), "length $length algo $algo")
                assertEquals(0, decode(12345, length, algo, ByteArray(0)).size, "empty length $length algo $algo")
            }
        }
    }

    @Test
    fun `lengths around the 32 bit boundaries count bytes as the Long they are`() {
        val full = Keystream.Lcg.xor(plain, 12345, Long.MAX_VALUE)
        val bases = listOf(-8589934592L, -4294967296L, -2147483648L, 0L, 2147483648L, 4294967296L, 8589934592L)
        for (base in bases) {
            for (offset in -2L..42L) {
                val length = base + offset
                val changed =
                    when {
                        length <= 0L -> 0
                        length >= plain.size -> plain.size
                        else -> length.toInt()
                    }
                val expected = full.copyOfRange(0, changed) + plain.copyOfRange(changed, plain.size)
                assertContentEquals(expected, decode(12345, length, null), "length $length")
            }
        }
    }

    @Test
    fun `a length above the size stops at the end`() {
        assertContentEquals(decode(12345, 40, null), decode(12345, 40_000_000_000L, null))
        assertContentEquals(decode(12345, 40, null), decode(12345, Long.MAX_VALUE, null))
    }

    @Test
    fun `the input is never changed`() {
        val copy = plain.copyOf()
        decode(12345, 40, null)
        decode(12345, 40, "2")
        assertContentEquals(copy, plain)
    }

    @Test
    fun `empty data decodes to empty data`() {
        assertEquals(0, decode(12345, 40, null, ByteArray(0)).size)
        assertEquals(0, decode(12345, 40, "2", ByteArray(0)).size)
    }

    @Test
    fun `decoding twice with the same seed gives the data back`() {
        // Algorithm 2 may pick another candidate the second time, so only the fixed keystream is its own inverse.
        for (algo in listOf(null, "1", "3")) {
            val once = decode(2463534242L, 40, algo)
            assertContentEquals(plain, decode(2463534242L, 40, algo, once), "algo $algo")
        }
    }
}
