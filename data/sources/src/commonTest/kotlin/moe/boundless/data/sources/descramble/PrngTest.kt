package moe.boundless.data.sources.descramble

import kotlin.test.Test
import kotlin.test.assertEquals

/** Pinned to values printed by running `_nextXorshiftState` and the keystream loops of lib/sources/image_descrambler.dart. */
class PrngTest {
    @Test
    fun `xorshift states match the Dart generator`() {
        val expected =
            mapOf(
                1L to intsOf("270369 67634689 -1647531835 307599695 -1896278063 745495504 632435482 435756210"),
                2463534242L to intsOf("723471715 -1797600390 2064144800 2008045182 -762662687 374114282 1350636274 691148861"),
                123456789L to intsOf("-1579999415 -2056153900 1250077441 -474866960 -1117447610 -610828464 -1143879506 -632459188"),
                4294967295L to intsOf("253983 -66585089 1958451267 -238253862 2049502865 -1733996308 1705115568 279806459"),
                2147483648L to intsOf("-2146942976 -1995930492 -1433321144 -709361004 1756881985 332285342 -1262425056 -2116835134"),
                -1L to intsOf("253983 -66585089 1958451267 -238253862 2049502865 -1733996308 1705115568 279806459"),
                4294967301L to intsOf("1351845 336141829 -822273599 -714806461 1234782181 1306475959 -413624093 2094324449"),
                54295L to intsOf("1254429590 -29139347 609755626 751520472 -140678640 20424863 1889690413 -1539541874"),
                0L to intsOf("0 0 0 0 0 0 0 0"),
            )
        for ((seed, states) in expected) {
            var state = seed.toInt()
            for ((step, value) in states.withIndex()) {
                state = nextXorshift(state)
                assertEquals(value, state, "seed $seed step $step")
            }
        }
    }

    @Test
    fun `a zero xorshift state never leaves zero`() {
        assertEquals(0, nextXorshift(0))
    }

    @Test
    fun `encoding keys match the Dart generator`() {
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
            var state = seed.toInt()
            for ((step, key) in keys.withIndex()) {
                state = nextEncodingLcg(state)
                assertEquals(key, state ushr 24, "seed $seed step $step")
            }
        }
    }

    @Test
    fun `seeds that differ only above 32 bits give one encoding stream`() {
        assertEquals(nextEncodingLcg(1L.toInt()), nextEncodingLcg(4294967297L.toInt()))
        assertEquals(nextEncodingLcg(1L.toInt()), nextEncodingLcg(9007199254740993L.toInt()))
    }

    @Test
    fun `shuffle steps wrap at 32 bits`() {
        assertEquals(1015568748, nextShuffleLcg(1))
        val wrapped = ((Int.MAX_VALUE.toLong() * 1664525L + 1013904223L) and 0xFFFFFFFFL).toInt()
        assertEquals(wrapped, nextShuffleLcg(Int.MAX_VALUE))
    }

    @Test
    fun `encoding steps wrap at 32 bits`() {
        assertEquals(1000005 + 1234567891, nextEncodingLcg(1))
        val wrapped = ((Int.MIN_VALUE.toLong() * 1000005L + 1234567891L) and 0xFFFFFFFFL).toInt()
        assertEquals(wrapped, nextEncodingLcg(Int.MIN_VALUE))
    }
}
