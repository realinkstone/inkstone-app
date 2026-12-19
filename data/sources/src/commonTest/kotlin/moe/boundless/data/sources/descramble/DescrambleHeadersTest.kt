package moe.boundless.data.sources.descramble

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a response's headers ask for, and every reason a layer is skipped instead. */
class DescrambleHeadersTest {
    private fun read(vararg headers: Pair<String, String>) = readDescrambleHeaders(mapOf(*headers))

    private val validScramble = arrayOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "5")

    @Test
    fun `no headers ask for nothing`() {
        val request = read()
        assertNull(request.encoding)
        assertNull(request.scramble)
    }

    @Test
    fun `unrelated headers ask for nothing`() {
        val request = read("content-type" to "image/jpeg", "content-length" to "12")
        assertNull(request.encoding)
        assertNull(request.scramble)
    }

    @Test
    fun `an encoding seed and length ask for layer one`() {
        val encoding = assertNotNull(read("x-enc-seed" to "12345", "x-enc-len" to "40").encoding)
        assertEquals(12345L, encoding.seed)
        assertEquals(40L, encoding.length)
        assertNull(encoding.algo)
    }

    @Test
    fun `the encoding algorithm is passed on as it is`() {
        for (algo in listOf("1", "2", "", " 2", "x")) {
            val encoding = assertNotNull(read("x-enc-seed" to "7", "x-enc-len" to "1", "x-enc-algo" to algo).encoding)
            assertEquals(algo, encoding.algo)
        }
    }

    @Test
    fun `header names ignore case`() {
        val request = read("X-Enc-Seed" to "7", "X-ENC-LEN" to "9", "X-Scramble-Grid" to "5x5", "x-SCRAMBLE-seed" to "5")
        assertNotNull(request.encoding)
        assertNotNull(request.scramble)
    }

    @Test
    fun `an encoding seed of zero skips layer one`() {
        for (seed in listOf("0", "-0", "+0", "0x0", " 0 ")) {
            assertNull(read("x-enc-seed" to seed, "x-enc-len" to "40").encoding, "seed $seed")
        }
    }

    @Test
    fun `an encoding seed or length that is missing or not an integer skips layer one`() {
        assertNull(read("x-enc-len" to "40").encoding)
        assertNull(read("x-enc-seed" to "7").encoding)
        assertNull(read("x-enc-seed" to "abc", "x-enc-len" to "40").encoding)
        assertNull(read("x-enc-seed" to "7", "x-enc-len" to "abc").encoding)
        assertNull(read("x-enc-seed" to "9223372036854775808", "x-enc-len" to "40").encoding)
        assertNull(read("x-enc-seed" to "1.5", "x-enc-len" to "40").encoding)
        assertNull(read("x-enc-seed" to "", "x-enc-len" to "40").encoding)
    }

    @Test
    fun `an encoding seed may be signed hexadecimal or padded`() {
        for (seed in listOf("+12345", "0x3039", " 12345 ", "0X3039", "012345")) {
            assertEquals(12345L, read("x-enc-seed" to seed, "x-enc-len" to "40").encoding?.seed, "seed $seed")
        }
        assertEquals(-12345L, read("x-enc-seed" to "-12345", "x-enc-len" to "40").encoding?.seed)
    }

    @Test
    fun `an encoding length of zero or less is kept`() {
        assertEquals(0L, read("x-enc-seed" to "7", "x-enc-len" to "0").encoding?.length)
        assertEquals(-1L, read("x-enc-seed" to "7", "x-enc-len" to "-1").encoding?.length)
    }

    @Test
    fun `a 5x5 grid with a seed asks for layer two`() {
        val scramble = assertNotNull(read(*validScramble).scramble)
        assertEquals(5L, scramble.seed)
        assertFalse(scramble.useXorshift)
    }

    @Test
    fun `a grid that is not exactly 5x5 skips layer two`() {
        for (grid in listOf("4x4", "5X5", " 5x5", "5x5 ", "5x", "", "5 x 5", "55")) {
            assertNull(read("x-scramble-grid" to grid, "x-scramble-seed" to "5").scramble, "grid '$grid'")
        }
        assertNull(read("x-scramble-seed" to "5").scramble)
        assertNull(read("x-scramble-grid" to "5x5").scramble)
    }

    @Test
    fun `a scramble seed that is zero missing or not an integer skips layer two`() {
        for (seed in listOf("0", "0x0", " 0 ", "-0", "abc", "", "1e3", "9223372036854775808")) {
            assertNull(read("x-scramble-grid" to "5x5", "x-scramble-seed" to seed).scramble, "seed '$seed'")
        }
    }

    @Test
    fun `only the algorithms 1 2 3 and none are recognized`() {
        for (algo in listOf("1", "2", "3")) {
            assertNotNull(read(*validScramble, "x-scramble-algo" to algo).scramble, "algo $algo")
        }
        for (algo in listOf("0", "4", "", " 1", "1 ", "01", "x")) {
            assertNull(read(*validScramble, "x-scramble-algo" to algo).scramble, "algo '$algo'")
        }
    }

    @Test
    fun `only algorithm 3 shuffles with xorshift`() {
        assertTrue(assertNotNull(read(*validScramble, "x-scramble-algo" to "3").scramble).useXorshift)
        for (algo in listOf("1", "2")) {
            assertFalse(assertNotNull(read(*validScramble, "x-scramble-algo" to algo).scramble).useXorshift)
        }
    }

    @Test
    fun `the hash is combined with the seed by xor`() {
        val first = read("x-scramble-grid" to "5x5", "x-scramble-seed" to "777", "x-scramble-hash" to "03632").scramble
        assertEquals(777L xor 58414L, first?.seed)
        val second = read("x-scramble-grid" to "5x5", "x-scramble-seed" to "777", "x-scramble-hash" to "02900").scramble
        assertEquals(777L xor 117532L, second?.seed)
    }

    @Test
    fun `the hash is trimmed and any other hash counts as zero`() {
        for (hash in listOf(" 03632 ", "\u00A003632\u00A0", "03632")) {
            assertEquals(
                777L xor 58414L,
                read("x-scramble-grid" to "5x5", "x-scramble-seed" to "777", "x-scramble-hash" to hash).scramble?.seed,
            )
        }
        for (hash in listOf("3632", "", "x", "12345", "03633", "\u001C03632", "\u180E03632")) {
            assertEquals(
                777L,
                read("x-scramble-grid" to "5x5", "x-scramble-seed" to "777", "x-scramble-hash" to hash).scramble?.seed,
                "hash '$hash'",
            )
        }
        assertEquals(777L, read("x-scramble-grid" to "5x5", "x-scramble-seed" to "777").scramble?.seed)
    }

    @Test
    fun `a seed equal to the hash shuffles from zero`() {
        val scramble = read("x-scramble-grid" to "5x5", "x-scramble-seed" to "58414", "x-scramble-hash" to "03632").scramble
        assertEquals(0L, scramble?.seed)
    }

    @Test
    fun `when two names differ only in case the later one wins`() {
        val request = read("x-enc-seed" to "12345", "X-Enc-Seed" to "0", "x-enc-len" to "40")
        assertNull(request.encoding)
        val flipped = read("x-enc-seed" to "0", "X-Enc-Seed" to "12345", "x-enc-len" to "40")
        assertEquals(12345L, flipped.encoding?.seed)
    }

    @Test
    fun `the two layers are read independently`() {
        val request = read("x-enc-seed" to "7", "x-enc-len" to "9", "x-scramble-grid" to "4x4", "x-scramble-seed" to "5")
        assertNotNull(request.encoding)
        assertNull(request.scramble)
    }
}
