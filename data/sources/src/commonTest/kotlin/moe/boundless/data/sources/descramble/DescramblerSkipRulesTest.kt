package moe.boundless.data.sources.descramble

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame

/**
 * Every skip rule of `descrambleImageBytes` in lib/sources/image_descrambler.dart, run on 40 bytes that are not an image.
 * The expected bytes and messages are what the Dart function returned or threw for the same headers, so a layer that is
 * skipped hands the bytes on and a layer two that is asked for fails on the first decode. The codec is a fake that decodes
 * nothing it did not write.
 */
class DescramblerSkipRulesTest {
    private val plain = unsignedBytes(*IntArray(40) { (it * 7 + 3) and 0xFF })

    private val decoded1 =
        unsignedBytes(
            *intsOf(
                "42 10 104 135 176 51 66 176 191 143 90 197 225",
                "192 202 33 133 76 212 82 129 20 206 126 214 246",
                "94 74 220 164 10 0 169 13 87 58 235 217 228",
                "164",
            ),
        )

    private val decoded2 =
        unsignedBytes(
            *intsOf(
                "121 165 177 242 204 68 181 12 67 14 247 143 21",
                "57 110 144 46 8 203 10 96 215 81 201 126 151",
                "32 129 231 13 188 155 174 200 84 254 45 21 192",
                "147",
            ),
        )

    private val decoded3 =
        unsignedBytes(
            *intsOf(
                "106 230 120 17 123 59 195 138 57 194 170 212 36",
                "243 78 95 243 5 22 216 119 231 143 7 159 32",
                "60 195 219 140 20 39 18 33 123 73 72 138 131",
                "36",
            ),
        )

    private val decoded4 =
        unsignedBytes(
            *intsOf(
                "42 10 104 135 176 51 66 176 59 66 73 80 87",
                "94 101 108 115 122 129 136 143 150 157 164 171 178",
                "185 192 199 206 213 220 227 234 241 248 255 6 13",
                "20",
            ),
        )

    private sealed interface Expect {
        class Bytes(
            val bytes: ByteArray,
            val same: Boolean,
        ) : Expect

        class Failure(
            val message: String,
        ) : Expect
    }

    private class Case(
        val name: String,
        val headers: Map<String, String>,
        val expect: Expect,
    )

    private val cases =
        listOf(
            Case("none", emptyMap(), Expect.Bytes(plain, same = true)),
            Case("unrelated header", mapOf("content-type" to "image/jpeg"), Expect.Bytes(plain, same = true)),
            Case("enc ok", mapOf("x-enc-seed" to "12345", "x-enc-len" to "40"), Expect.Bytes(decoded1, same = false)),
            Case("enc upper case names", mapOf("X-Enc-Seed" to "12345", "X-ENC-LEN" to "40"), Expect.Bytes(decoded1, same = false)),
            Case(
                "enc algo2 no sig",
                mapOf("x-enc-seed" to "12345", "x-enc-len" to "40", "x-enc-algo" to "2"),
                Expect.Bytes(decoded2, same = false),
            ),
            Case("enc seed zero", mapOf("x-enc-seed" to "0", "x-enc-len" to "40"), Expect.Bytes(plain, same = true)),
            Case("enc seed missing", mapOf("x-enc-len" to "40"), Expect.Bytes(plain, same = true)),
            Case("enc len missing", mapOf("x-enc-seed" to "12345"), Expect.Bytes(plain, same = true)),
            Case("enc seed text", mapOf("x-enc-seed" to "abc", "x-enc-len" to "40"), Expect.Bytes(plain, same = true)),
            Case("enc len text", mapOf("x-enc-seed" to "12345", "x-enc-len" to "abc"), Expect.Bytes(plain, same = true)),
            Case("enc seed plus", mapOf("x-enc-seed" to "+12345", "x-enc-len" to "40"), Expect.Bytes(decoded1, same = false)),
            Case("enc seed hex", mapOf("x-enc-seed" to "0x3039", "x-enc-len" to "40"), Expect.Bytes(decoded1, same = false)),
            Case("enc seed padded", mapOf("x-enc-seed" to " 12345 ", "x-enc-len" to " 40 "), Expect.Bytes(decoded1, same = false)),
            Case("enc seed too big", mapOf("x-enc-seed" to "9223372036854775808", "x-enc-len" to "40"), Expect.Bytes(plain, same = true)),
            Case("enc seed negative", mapOf("x-enc-seed" to "-12345", "x-enc-len" to "40"), Expect.Bytes(decoded3, same = false)),
            Case("enc len negative", mapOf("x-enc-seed" to "12345", "x-enc-len" to "-1"), Expect.Bytes(plain, same = false)),
            Case("enc len zero", mapOf("x-enc-seed" to "12345", "x-enc-len" to "0"), Expect.Bytes(plain, same = false)),
            Case("enc len short", mapOf("x-enc-seed" to "12345", "x-enc-len" to "8"), Expect.Bytes(decoded4, same = false)),
            Case("scramble grid only", mapOf("x-scramble-grid" to "5x5"), Expect.Bytes(plain, same = true)),
            Case("scramble no grid", mapOf("x-scramble-seed" to "5"), Expect.Bytes(plain, same = true)),
            Case("scramble grid 4x4", mapOf("x-scramble-grid" to "4x4", "x-scramble-seed" to "5"), Expect.Bytes(plain, same = true)),
            Case("scramble grid upper", mapOf("x-scramble-grid" to "5X5", "x-scramble-seed" to "5"), Expect.Bytes(plain, same = true)),
            Case("scramble grid padded", mapOf("x-scramble-grid" to " 5x5", "x-scramble-seed" to "5"), Expect.Bytes(plain, same = true)),
            Case("scramble seed zero", mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "0"), Expect.Bytes(plain, same = true)),
            Case("scramble seed text", mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "abc"), Expect.Bytes(plain, same = true)),
            Case("scramble seed hex zero", mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "0x0"), Expect.Bytes(plain, same = true)),
            Case(
                "scramble seed padded zero",
                mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to " 0 "),
                Expect.Bytes(plain, same = true),
            ),
            Case(
                "scramble algo 4",
                mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "5", "x-scramble-algo" to "4"),
                Expect.Bytes(plain, same = true),
            ),
            Case(
                "scramble algo empty",
                mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "5", "x-scramble-algo" to ""),
                Expect.Bytes(plain, same = true),
            ),
            Case(
                "scramble algo 1 decode fails",
                mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "5", "x-scramble-algo" to "1"),
                Expect.Failure("Failed to decode image for tile descrambling"),
            ),
            Case(
                "scramble algo 2 decode fails",
                mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "5", "x-scramble-algo" to "2"),
                Expect.Failure("Failed to decode image for tile descrambling"),
            ),
            Case(
                "scramble algo 3 decode fails",
                mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "5", "x-scramble-algo" to "3"),
                Expect.Failure("Failed to decode image for tile descrambling"),
            ),
            Case(
                "scramble no algo decode fails",
                mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "5"),
                Expect.Failure("Failed to decode image for tile descrambling"),
            ),
            Case(
                "scramble seed negative decode fails",
                mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "-7"),
                Expect.Failure("Failed to decode image for tile descrambling"),
            ),
            Case(
                "enc then scramble fails",
                mapOf(
                    "x-enc-seed" to "12345",
                    "x-enc-len" to "40",
                    "x-scramble-grid" to "5x5",
                    "x-scramble-seed" to "5",
                ),
                Expect.Failure("Failed to decode image for tile descrambling"),
            ),
            Case(
                "enc then scramble skipped",
                mapOf(
                    "x-enc-seed" to "12345",
                    "x-enc-len" to "40",
                    "x-scramble-grid" to "4x4",
                    "x-scramble-seed" to "5",
                ),
                Expect.Bytes(decoded1, same = false),
            ),
            Case(
                "duplicate case keys",
                mapOf("x-enc-seed" to "12345", "X-Enc-Seed" to "0", "x-enc-len" to "40"),
                Expect.Bytes(plain, same = true),
            ),
        )

    @Test
    fun `every header combination gives what the Dart function gave`() =
        runTest {
            for (case in cases) {
                val descrambler = DefaultImageDescrambler(FakeRasterCodec(), DescrambleTestDispatchers)
                val result = descrambler.descramble(plain, case.headers)
                when (val expect = case.expect) {
                    is Expect.Bytes -> {
                        val success = assertIs<Outcome.Success<ByteArray>>(result, case.name)
                        assertContentEquals(expect.bytes, success.value, case.name)
                        if (expect.same) assertSame(plain, success.value, case.name) else assertNotSame(plain, success.value, case.name)
                    }

                    is Expect.Failure -> {
                        val failure = assertIs<Outcome.Failure>(result, case.name)
                        assertEquals(expect.message, failure.error.message, case.name)
                        assertIs<AppError.Parse>(failure.error, case.name)
                    }
                }
            }
        }

    @Test
    fun `a skipped layer two never touches the codec`() =
        runTest {
            val codec = FakeRasterCodec()
            val descrambler = DefaultImageDescrambler(codec, DescrambleTestDispatchers)
            for (case in cases.filter { it.expect is Expect.Bytes }) descrambler.descramble(plain, case.headers)
            assertEquals(0, codec.decodedBytes.size)
            assertEquals(0, codec.qualities.size)
        }

    @Test
    fun `a layer one result is what the codec is asked to decode`() =
        runTest {
            val codec = FakeRasterCodec()
            val descrambler = DefaultImageDescrambler(codec, DescrambleTestDispatchers)
            val headers = mapOf("x-enc-seed" to "12345", "x-enc-len" to "40", "x-scramble-grid" to "5x5", "x-scramble-seed" to "5")
            descrambler.descramble(plain, headers)
            assertEquals(1, codec.decodedBytes.size)
            assertContentEquals(decoded1, codec.decodedBytes.single())
        }
}
