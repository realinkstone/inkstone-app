package moe.boundless.data.sources.descramble

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DescrambleRecipeTest {
    private fun source(text: String): JsonObject = Json.parseToJsonElement(text) as JsonObject

    private fun recipe(text: String) = DescrambleRecipe.fromSource(source(text))

    @Test
    fun `a permutation of every tile is a recipe`() {
        val r = recipe("""{"tiles":{"cols":2,"rows":2,"order":[3,2,1,0]}}""")
        assertNotNull(r)
        assertEquals(2, r.cols)
        assertContentEquals(intArrayOf(3, 2, 1, 0), r.order)
    }

    @Test
    fun `an order that repeats a tile or leaves one out is refused`() {
        assertNull(recipe("""{"tiles":{"cols":2,"rows":2,"order":[0,0,1,2]}}"""))
        assertNull(recipe("""{"tiles":{"cols":2,"rows":2,"order":[0,1,2]}}"""))
        assertNull(recipe("""{"tiles":{"cols":2,"rows":2,"order":[0,1,2,4]}}"""))
    }

    @Test
    fun `too many tiles and a key that is too long and a lone crop side are refused`() {
        val big = (0 until 1025).joinToString(",")
        assertNull(recipe("""{"tiles":{"cols":1025,"rows":1,"order":[$big]}}"""))
        val key =
            kotlin.io.encoding.Base64
                .encode(ByteArray(2000) { 1 })
        assertNull(recipe("""{"xor":{"key":"$key"}}"""))
        assertNull(recipe("""{"tiles":{"cols":1,"rows":1,"order":[0],"crop":{"width":10}}}"""))
        assertNull(recipe("""{}"""))
    }

    @Test
    fun `a recipe survives its own text`() {
        val r = recipe("""{"xor":{"key":"AQID"},"tiles":{"cols":2,"rows":1,"order":[1,0],"crop":{"width":8,"height":4}}}""")!!
        val again = DescrambleRecipe.parse(r.encode())!!
        assertContentEquals(r.xorKey, again.xorKey)
        assertContentEquals(r.order, again.order)
        assertEquals(8, again.cropWidth)
        assertEquals(4, again.cropHeight)
    }

    @Test
    fun `the xor runs first with a repeating key`() {
        val r = recipe("""{"xor":{"key":"AQI="}}""")!!
        val out = RecipeDescrambler.apply(byteArrayOf(10, 20, 30, 40), r, NoCodec)
        assertTrue(out is Outcome.Success)
        assertContentEquals(byteArrayOf(11, 22, 31, 42), out.value)
    }

    @Test
    fun `tile d of the result is tile order d of the source and the leftover strip stays`() {
        // 5 wide, 4 tall, 2 by 2 tiles of 2 by 2 pixels; the 5th column is the leftover strip.
        val pixels = IntArray(20) { it }
        val out = RecipeDescrambler.permuteTiles(Raster(5, 4, pixels), 2, 2, intArrayOf(1, 0, 3, 2))!!
        // Row 0 of the result: tile 1's row 0 (pixels 2,3), tile 0's row 0 (0,1), then the leftover pixel 4 unchanged.
        assertContentEquals(intArrayOf(2, 3, 0, 1, 4), out.pixels.copyOfRange(0, 5))
        assertContentEquals(intArrayOf(7, 8, 5, 6, 9), out.pixels.copyOfRange(5, 10))
        // Row 2 comes from the bottom tiles swapped: tile 3 (pixels 12,13) then tile 2 (10,11).
        assertContentEquals(intArrayOf(12, 13, 10, 11, 14), out.pixels.copyOfRange(10, 15))
    }

    @Test
    fun `a crop cuts from the top left and a picture smaller than it is refused`() {
        val raster = Raster(4, 3, IntArray(12) { it })
        assertContentEquals(intArrayOf(0, 1, 4, 5), RecipeDescrambler.crop(raster, 2, 2)!!.pixels)
        assertNull(RecipeDescrambler.crop(raster, 5, 2))
    }

    private object NoCodec : RasterCodec {
        override fun decode(bytes: ByteArray): Raster? = null

        override fun encodeJpeg(
            raster: Raster,
            quality: Int,
        ): ByteArray? = null
    }

    @Test
    fun `flips and a crop to the tile grid are read`() {
        val r = recipe("""{"tiles":{"cols":2,"rows":1,"order":[1,0],"flips":[0,3],"crop":true}}""")!!
        assertContentEquals(intArrayOf(0, 3), r.flips)
        assertTrue(r.cropToTiles)
        assertNull(r.cropWidth)
    }

    @Test
    fun `crop false and no crop leave the strips in place`() {
        assertEquals(false, recipe("""{"tiles":{"cols":1,"rows":1,"order":[0],"crop":false}}""")!!.cropToTiles)
        assertEquals(false, recipe("""{"tiles":{"cols":1,"rows":1,"order":[0]}}""")!!.cropToTiles)
    }

    @Test
    fun `flips of the wrong length or range or type are refused`() {
        assertNull(recipe("""{"tiles":{"cols":2,"rows":1,"order":[1,0],"flips":[0]}}"""))
        assertNull(recipe("""{"tiles":{"cols":2,"rows":1,"order":[1,0],"flips":[0,4]}}"""))
        assertNull(recipe("""{"tiles":{"cols":2,"rows":1,"order":[1,0],"flips":[0,-1]}}"""))
        assertNull(recipe("""{"tiles":{"cols":2,"rows":1,"order":[1,0],"flips":["a","b"]}}"""))
        assertNull(recipe("""{"tiles":{"cols":2,"rows":1,"order":[1,0],"flips":3}}"""))
    }

    @Test
    fun `a crop of the tile grid and a crop of a size together are refused and so is a crop of another type`() {
        assertNull(recipe("""{"tiles":{"cols":1,"rows":1,"order":[0],"crop":"yes"}}"""))
        assertNull(recipe("""{"tiles":{"cols":1,"rows":1,"order":[0],"crop":3}}"""))
    }

    @Test
    fun `flips and the grid crop survive the recipe's text`() {
        val r = recipe("""{"tiles":{"cols":2,"rows":2,"order":[3,2,1,0],"flips":[0,1,2,3],"crop":true}}""")!!
        val again = DescrambleRecipe.parse(r.encode())!!
        assertContentEquals(intArrayOf(0, 1, 2, 3), again.flips)
        assertTrue(again.cropToTiles)
    }

    private fun raster(
        width: Int,
        height: Int,
    ) = Raster(width, height, IntArray(width * height) { it })

    @Test
    fun `a tile is mirrored as its flip says as it is drawn`() {
        // One row of two 2 by 2 tiles: pixel values are their index.
        val source = raster(4, 2)
        val out = RecipeDescrambler.permuteTiles(source, 2, 1, intArrayOf(0, 1), intArrayOf(1, 2))!!
        // Tile 0 mirrored left to right: rows [0,1],[4,5] become [1,0],[5,4]. Tile 1 mirrored top to bottom swaps its two rows.
        assertContentEquals(intArrayOf(1, 0, 6, 7, 5, 4, 2, 3), out.pixels)
    }

    @Test
    fun `both mirrors turn a tile half way round`() {
        val out = RecipeDescrambler.permuteTiles(raster(2, 2), 1, 1, intArrayOf(0), intArrayOf(3))!!
        assertContentEquals(intArrayOf(3, 2, 1, 0), out.pixels)
    }

    @Test
    fun `the grid crop drops the strips and without it they stay`() {
        // 5 by 3 picture, 2 by 1 tiles of 2 by 3: a strip one pixel wide is left on the right.
        val source = raster(5, 3)
        val kept = RecipeDescrambler.permuteTiles(source, 2, 1, intArrayOf(1, 0))!!
        assertEquals(5, kept.width)
        assertContentEquals(intArrayOf(2, 3, 0, 1, 4, 7, 8, 5, 6, 9, 12, 13, 10, 11, 14), kept.pixels)
        val cut = RecipeDescrambler.permuteTiles(source, 2, 1, intArrayOf(1, 0), cropToTiles = true)!!
        assertEquals(4, cut.width)
        assertEquals(3, cut.height)
        assertContentEquals(intArrayOf(2, 3, 0, 1, 7, 8, 5, 6, 12, 13, 10, 11), cut.pixels)
    }
}
