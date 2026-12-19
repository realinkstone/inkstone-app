package moe.boundless.data.sources.descramble

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/** Pinned to the orders `_buildOrder` of lib/sources/image_descrambler.dart printed, 25 tiles each. */
class TileOrderTest {
    private class Case(
        val seed: Long,
        val xorshift: Boolean,
        val order: IntArray,
    )

    private val cases =
        listOf(
            Case(1L, false, intsOf("8 4 14 23 10 17 0 21 6 13 2 5 9", "16 1 22 20 3 18 11 12 19 7 24 15")),
            Case(1L, true, intsOf("18 23 11 9 19 10 17 21 4 14 3 12 6", "16 22 8 13 20 7 24 1 0 2 5 15")),
            Case(2L, false, intsOf("11 0 1 18 23 8 16 5 9 2 21 12 19", "10 4 6 3 20 14 17 15 22 7 24 13")),
            Case(2L, true, intsOf("17 3 11 14 1 21 13 24 2 16 20 23 0", "6 9 15 12 10 18 7 22 4 5 8 19")),
            Case(3L, false, intsOf("12 17 1 14 10 23 2 5 7 6 4 8 0", "21 20 16 22 3 9 18 13 19 11 24 15")),
            Case(3L, true, intsOf("17 3 11 14 1 21 13 24 2 16 20 23 0", "6 9 15 12 10 18 7 22 4 5 8 19")),
            Case(12345L, false, intsOf("2 1 0 7 4 9 5 10 6 18 22 21 3", "17 12 20 14 11 24 23 13 19 16 15 8")),
            Case(12345L, true, intsOf("8 3 7 11 5 24 14 22 17 12 21 13 15", "2 1 23 0 20 10 9 18 19 4 16 6")),
            Case(58414L, false, intsOf("23 2 20 1 19 8 10 16 15 0 4 24 11", "18 21 6 22 14 9 12 13 3 17 7 5")),
            Case(58414L, true, intsOf("13 15 17 11 0 12 16 5 6 20 10 9 3", "4 22 7 18 24 2 23 1 21 14 8 19")),
            Case(117532L, false, intsOf("22 0 10 24 21 8 15 6 9 18 20 16 5", "4 23 14 7 11 3 17 12 13 1 19 2")),
            Case(117532L, true, intsOf("19 22 18 10 15 12 8 4 2 20 17 7 14", "9 0 21 23 5 11 24 3 13 16 6 1")),
            Case(2147483647L, false, intsOf("2 18 6 16 3 5 10 17 4 23 0 7 9", "1 8 11 13 12 15 14 22 24 20 19 21")),
            Case(2147483647L, true, intsOf("21 11 18 2 8 10 19 4 6 13 24 7 9", "0 5 17 16 20 14 23 12 15 3 22 1")),
            Case(4294967295L, false, intsOf("8 23 2 1 18 12 0 5 10 17 6 9 16", "7 22 14 3 19 4 11 15 20 13 24 21")),
            Case(4294967295L, true, intsOf("0 6 22 16 21 17 2 10 24 4 5 20 18", "11 3 15 1 9 13 14 8 12 7 23 19")),
            Case(-5L, false, intsOf("0 22 2 13 8 20 3 5 18 11 12 21 9", "23 14 4 1 15 16 10 7 6 19 24 17")),
            Case(-5L, true, intsOf("2 1 21 19 11 22 3 16 0 5 15 23 12", "10 8 24 17 18 7 20 9 13 4 6 14")),
            Case(5000000000L, false, intsOf("5 12 18 10 21 1 19 8 9 3 23 0 6", "16 20 14 7 13 17 11 4 24 15 22 2")),
            Case(5000000000L, true, intsOf("20 15 10 14 5 12 18 24 21 4 7 16 6", "1 0 3 11 2 9 22 23 17 19 13 8")),
            Case(987663519L, false, intsOf("4 15 0 13 16 19 6 24 22 21 14 10 1", "20 7 11 2 23 17 9 12 8 3 18 5")),
            Case(987663519L, true, intsOf("9 2 4 20 14 10 5 23 8 12 16 18 6", "15 19 13 22 0 11 17 24 1 7 21 3")),
            Case(116757L, false, intsOf("22 20 1 24 8 13 10 15 0 9 6 11 2", "3 5 7 16 21 12 14 18 17 4 23 19")),
            Case(116757L, true, intsOf("0 15 17 16 3 2 4 10 7 1 5 8 19", "18 13 12 22 9 21 23 6 11 20 14 24")),
        )

    @Test
    fun `tile orders match the Dart shuffle`() {
        for (case in cases) {
            val label = "seed ${case.seed} xorshift ${case.xorshift}"
            assertContentEquals(case.order, buildTileOrder(case.seed, TILE_COUNT, case.xorshift), label)
        }
    }

    @Test
    fun `tiny orders match the Dart shuffle`() {
        assertContentEquals(intArrayOf(0), buildTileOrder(5, 1, false))
        assertContentEquals(intArrayOf(1, 0), buildTileOrder(5, 2, false))
        assertContentEquals(intArrayOf(0, 1), buildTileOrder(6, 2, true))
    }

    @Test
    fun `no tiles give an empty order`() {
        assertEquals(0, buildTileOrder(5, 0, false).size)
    }

    @Test
    fun `every order is a permutation of the tiles`() {
        for (seed in -50L..250L) {
            for (xorshift in listOf(false, true)) {
                val order = buildTileOrder(seed, TILE_COUNT, xorshift)
                assertEquals((0 until TILE_COUNT).toList(), order.sorted(), "seed $seed xorshift $xorshift")
            }
        }
    }

    @Test
    fun `an even xorshift seed shuffles like the odd seed above it`() {
        assertContentEquals(buildTileOrder(3, TILE_COUNT, true), buildTileOrder(2, TILE_COUNT, true))
        assertContentEquals(buildTileOrder(13, TILE_COUNT, true), buildTileOrder(12, TILE_COUNT, true))
    }

    @Test
    fun `an lcg order tells neighbouring seeds apart but ignores bits above 32`() {
        val first = buildTileOrder(2, TILE_COUNT, false)
        val second = buildTileOrder(3, TILE_COUNT, false)
        assertEquals(false, first.contentEquals(second))
        assertContentEquals(first, buildTileOrder(2L + (1L shl 32), TILE_COUNT, false))
    }
}
