package moe.boundless.data.sources.descramble

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

/**
 * Algorithm 2 of layer one against `_decodeEncodedBytes` of lib/sources/image_descrambler.dart: which of the four
 * keystreams wins. The expected arrays are what that function returned for the same input when it was run.
 */
class EncodedBytesAlgorithmTwoTest {
    private val plain = unsignedBytes(*IntArray(40) { (it * 7 + 3) and 0xFF })

    private fun decode(
        seed: Long,
        length: Long,
        algo: String?,
        data: ByteArray = plain,
    ): ByteArray = decodeEncodedBytes(data, seed, length, algo)

    @Test
    fun `algorithm 2 without a signature keeps the first candidate like Dart`() {
        val cases =
            listOf(
                Triple(
                    12345L,
                    40L,
                    intsOf(
                        "121 165 177 242 204 68 181 12 67 14 247 143 21",
                        "57 110 144 46 8 203 10 96 215 81 201 126 151",
                        "32 129 231 13 188 155 174 200 84 254 45 21 192",
                        "147",
                    ),
                ),
                Triple(
                    12345L,
                    20L,
                    intsOf(
                        "121 165 177 242 204 68 181 12 67 14 247 143 21",
                        "57 110 144 46 8 203 10 143 150 157 164 171 178",
                        "185 192 199 206 213 220 227 234 241 248 255 6 13",
                        "20",
                    ),
                ),
                Triple(
                    12345L,
                    100L,
                    intsOf(
                        "121 165 177 242 204 68 181 12 67 14 247 143 21",
                        "57 110 144 46 8 203 10 96 215 81 201 126 151",
                        "32 129 231 13 188 155 174 200 84 254 45 21 192",
                        "147",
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
                        "121 165 177 242 204 38 45 52 59 66 73 80 87",
                        "94 101 108 115 122 129 136 143 150 157 164 171 178",
                        "185 192 199 206 213 220 227 234 241 248 255 6 13",
                        "20",
                    ),
                ),
                Triple(
                    987654321L,
                    40L,
                    intsOf(
                        "246 167 39 19 112 81 90 194 189 58 207 104 42",
                        "32 146 184 88 238 234 192 160 37 169 14 29 140",
                        "176 61 237 57 106 166 17 67 140 189 238 198 153",
                        "102",
                    ),
                ),
                Triple(
                    987654321L,
                    20L,
                    intsOf(
                        "246 167 39 19 112 81 90 194 189 58 207 104 42",
                        "32 146 184 88 238 234 192 143 150 157 164 171 178",
                        "185 192 199 206 213 220 227 234 241 248 255 6 13",
                        "20",
                    ),
                ),
                Triple(
                    987654321L,
                    5L,
                    intsOf(
                        "246 167 39 19 112 38 45 52 59 66 73 80 87",
                        "94 101 108 115 122 129 136 143 150 157 164 171 178",
                        "185 192 199 206 213 220 227 234 241 248 255 6 13",
                        "20",
                    ),
                ),
            )
        for ((seed, length, expected) in cases) {
            assertContentEquals(unsignedBytes(*expected), decode(seed, length, "2"), "seed $seed length $length")
            assertContentEquals(
                Keystream.XorshiftOddLow.xor(plain, seed, length),
                decode(seed, length, "2"),
                "first candidate seed $seed length $length",
            )
        }
    }

    @Test
    fun `algorithm 2 picks the candidate that leaves a signature`() {
        val cases =
            listOf(
                Pick(
                    "jpeg lowOdd",
                    12345L,
                    intsOf("133 119 95 10 211 114 210 126 49 10 190 222 67", "101 8 248 88 116 77 138"),
                    intsOf("255 216 255 224 0 16 74 70 73 70 0 1 1", "2 3 4 5 6 7 8"),
                ),
                Pick(
                    "jpeg highOdd",
                    12345L,
                    intsOf("57 189 88 148 42 211 181 157 197 196 44 28 77", "10 168 73 3 199 25 197"),
                    intsOf("255 216 255 224 0 16 74 70 73 70 0 1 1", "2 3 4 5 6 7 8"),
                ),
                Pick(
                    "jpeg lcg",
                    12345L,
                    intsOf("214 216 134 127 175 5 37 194 205 139 19 148 183", "156 172 73 243 48 82 210"),
                    intsOf("255 216 255 224 0 16 74 70 73 70 0 1 1", "2 3 4 5 6 7 8"),
                ),
                Pick(
                    "jpeg lowOdd",
                    2463534242L,
                    intsOf("189 163 154 209 48 42 162 201 171 11 166 59 45", "212 224 53 8 28 172 182"),
                    intsOf("255 216 255 224 0 16 74 70 73 70 0 1 1", "2 3 4 5 6 7 8"),
                ),
                Pick(
                    "jpeg lowRaw",
                    2463534242L,
                    intsOf("156 162 95 158 225 250 184 123 142 127 109 12 167", "122 21 132 0 20 61 175"),
                    intsOf("255 216 255 224 0 16 74 70 73 70 0 1 1", "2 3 4 5 6 7 8"),
                ),
                Pick(
                    "jpeg highOdd",
                    2463534242L,
                    intsOf("212 72 25 133 92 42 63 118 18 117 218 227 25", "226 114 89 101 163 200 36"),
                    intsOf("255 216 255 224 0 16 74 70 73 70 0 1 1", "2 3 4 5 6 7 8"),
                ),
                Pick(
                    "jpeg lcg",
                    2463534242L,
                    intsOf("148 252 98 167 8 90 228 86 48 73 158 15 25", "88 49 162 223 142 85 69"),
                    intsOf("255 216 255 224 0 16 74 70 73 70 0 1 1", "2 3 4 5 6 7 8"),
                ),
                Pick(
                    "png lowOdd",
                    12345L,
                    intsOf("243 255 238 173 222 104 130 50 120 76 190 210 75", "110 2 245 84 123"),
                    intsOf("137 80 78 71 13 10 26 10 0 0 0 13 9", "9 9 9 9 9"),
                ),
                Pick(
                    "png highOdd",
                    12345L,
                    intsOf("79 53 233 51 39 201 229 209 140 130 44 16 69", "1 162 68 15 200"),
                    intsOf("137 80 78 71 13 10 26 10 0 0 0 13 9", "9 9 9 9 9"),
                ),
                Pick(
                    "png lcg",
                    12345L,
                    intsOf("160 80 55 216 162 31 117 142 132 205 19 152 191", "151 166 68 255 63"),
                    intsOf("137 80 78 71 13 10 26 10 0 0 0 13 9", "9 9 9 9 9"),
                ),
                Pick(
                    "png lowOdd",
                    2463534242L,
                    intsOf("203 43 43 118 61 48 242 133 226 77 166 55 37", "223 234 56 4 19"),
                    intsOf("137 80 78 71 13 10 26 10 0 0 0 13 9", "9 9 9 9 9"),
                ),
                Pick(
                    "png lowRaw",
                    2463534242L,
                    intsOf("234 42 238 57 236 224 232 55 199 57 109 0 175", "113 31 137 12 27"),
                    intsOf("137 80 78 71 13 10 26 10 0 0 0 13 9", "9 9 9 9 9"),
                ),
                Pick(
                    "png highOdd",
                    2463534242L,
                    intsOf("162 192 168 34 81 48 111 58 91 51 218 239 17", "233 120 84 105 172"),
                    intsOf("137 80 78 71 13 10 26 10 0 0 0 13 9", "9 9 9 9 9"),
                ),
                Pick(
                    "png lcg",
                    2463534242L,
                    intsOf("226 116 211 0 5 64 180 26 121 15 158 3 17", "83 59 175 211 129"),
                    intsOf("137 80 78 71 13 10 26 10 0 0 0 13 9", "9 9 9 9 9"),
                ),
                Pick(
                    "webp lowOdd",
                    12345L,
                    intsOf("40 230 230 172 210 96 155 60 47 9 252 143 75", "110 2 245"),
                    intsOf("82 73 70 70 1 2 3 4 87 69 66 80 9", "9 9 9"),
                ),
                Pick(
                    "webp highOdd",
                    12345L,
                    intsOf("148 44 225 50 43 193 252 223 219 199 110 77 69", "1 162 68"),
                    intsOf("82 73 70 70 1 2 3 4 87 69 66 80 9", "9 9 9"),
                ),
                Pick(
                    "webp lcg",
                    12345L,
                    intsOf("123 73 63 217 174 23 108 128 211 136 81 197 191", "151 166 68"),
                    intsOf("82 73 70 70 1 2 3 4 87 69 66 80 9", "9 9 9"),
                ),
                Pick(
                    "webp lowOdd",
                    2463534242L,
                    intsOf("16 50 35 119 49 56 235 139 181 8 228 106 37", "223 234 56"),
                    intsOf("82 73 70 70 1 2 3 4 87 69 66 80 9", "9 9 9"),
                ),
                Pick(
                    "webp lowRaw",
                    2463534242L,
                    intsOf("49 51 230 56 224 232 241 57 144 124 47 93 175", "113 31 137"),
                    intsOf("82 73 70 70 1 2 3 4 87 69 66 80 9", "9 9 9"),
                ),
                Pick(
                    "webp highOdd",
                    2463534242L,
                    intsOf("121 217 160 35 93 56 118 52 12 118 152 178 17", "233 120 84"),
                    intsOf("82 73 70 70 1 2 3 4 87 69 66 80 9", "9 9 9"),
                ),
                Pick(
                    "webp lcg",
                    2463534242L,
                    intsOf("57 109 219 1 9 72 173 20 46 74 220 94 17", "83 59 175"),
                    intsOf("82 73 70 70 1 2 3 4 87 69 66 80 9", "9 9 9"),
                ),
            )
        for (case in cases) {
            val decoded = decode(case.seed, 1000, "2", unsignedBytes(*case.cipher))
            assertContentEquals(unsignedBytes(*case.plain), decoded, case.label)
            assertTrue(hasImageSignature(decoded), case.label)
        }
    }

    @Test
    fun `data under twelve bytes cannot show a signature so the first candidate is kept`() {
        val jpeg = intArrayOf(255, 216, 255, 224, 0, 16, 74, 70, 73, 70, 0)
        val lowOddCipher = intArrayOf(133, 119, 95, 10, 211, 114, 210, 126, 49, 10, 190)
        assertContentEquals(unsignedBytes(*jpeg), decode(12345, 1000, "2", unsignedBytes(*lowOddCipher)))
        val lcgCipher = intArrayOf(214, 216, 134, 127, 175, 5, 37, 194, 205, 139, 19)
        assertContentEquals(
            unsignedBytes(172, 119, 38, 149, 124, 103, 189, 250, 181, 199, 173),
            decode(12345, 1000, "2", unsignedBytes(*lcgCipher)),
        )
    }

    @Test
    fun `candidates are tried in the order Dart tries them`() {
        // Even seed: XorshiftOddLow and XorshiftRawLow differ, so the signature decides which one wins.
        val seed = 2463534242L
        val plainJpeg = unsignedBytes(255, 216, 255, 224, 0, 16, 74, 70, 73, 70, 0, 1, 1, 2, 3, 4, 5, 6, 7, 8)
        for (keystream in Keystream.entries) {
            val cipher = keystream.xor(plainJpeg, seed, 1000)
            assertContentEquals(plainJpeg, decode(seed, 1000, "2", cipher), "$keystream")
        }
    }

    @Test
    fun `the prefix shortcut gives what decoding every candidate in full gives`() {
        val random = Random(20261016)
        repeat(300) { round ->
            val size = random.nextInt(0, 80)
            val seed = random.nextLong()
            val length = random.nextLong(-5, 120)
            val data = random.nextBytes(size)
            if (size >= 12 && round % 2 == 0) {
                val signature = unsignedBytes(255, 216, 255, 224, 0, 16, 74, 70, 73, 70, 0, 1)
                signature.copyInto(data)
                val cipher = Keystream.entries[round / 2 % Keystream.entries.size].xor(data, seed, length)
                assertContentEquals(naive(cipher, seed, length), decode(seed, length, "2", cipher), "signed round $round")
            }
            assertContentEquals(naive(data, seed, length), decode(seed, length, "2", data), "round $round")
        }
    }

    private fun naive(
        data: ByteArray,
        seed: Long,
        length: Long,
    ): ByteArray {
        val candidates = Keystream.entries.map { it.xor(data, seed, length) }
        return candidates.firstOrNull { hasImageSignature(it) } ?: candidates.first()
    }

    private class Pick(
        val label: String,
        val seed: Long,
        val cipher: IntArray,
        val plain: IntArray,
    )
}
