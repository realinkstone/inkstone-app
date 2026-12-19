package moe.boundless.data.sources.descramble

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The scheme of a scrambling site (Nexus Scanlation): a 403 by 301 picture cut into 4 by 3 tiles of 100 by 100, each drawn from another
 * place and some mirrored, with 3 and 1 pixels left over. The fixture was made by the Extensions session with its own reference decoder
 * (0 differing pixels against both expected pictures), so the geometry here is exact, and the JPEG that ends the real path is compared
 * with a tolerance.
 */
class NexusFixtureTest {
    private val codec = JvmRasterCodec()

    private fun resource(name: String): ByteArray = checkNotNull(javaClass.getResourceAsStream("/descramble/nexus/$name")).readBytes()

    private fun decoded(name: String): Raster = assertNotNull(codec.decode(resource(name)))

    private val recipe: DescrambleRecipe =
        assertNotNull(
            DescrambleRecipe.fromSource(
                Json
                    .parseToJsonElement(resource("recipe.json").decodeToString())
                    .jsonObject["descramble"] as JsonObject,
            ),
        )

    private fun rgb(raster: Raster) = IntArray(raster.pixels.size) { raster.pixels[it] and 0xFFFFFF }

    @Test
    fun `the recipe of the fixture is read in full`() {
        assertEquals(4, recipe.cols)
        assertEquals(3, recipe.rows)
        assertTrue(recipe.cropToTiles)
        assertEquals(12, recipe.flips?.size)
    }

    @Test
    fun `with the grid crop the result is the 400 by 300 picture exactly`() {
        val scrambled = decoded("scrambled.png")
        val out = assertNotNull(RecipeDescrambler.permuteTiles(scrambled, recipe.cols, recipe.rows, recipe.order!!, recipe.flips, true))
        val expected = decoded("expected-crop.png")

        assertEquals(400, out.width)
        assertEquals(300, out.height)
        assertEquals(expected.width, out.width)
        assertEquals(rgb(expected).toList(), rgb(out).toList())
    }

    @Test
    fun `without the crop the strips are copied and the result is the 403 by 301 picture exactly`() {
        val scrambled = decoded("scrambled.png")
        val out = assertNotNull(RecipeDescrambler.permuteTiles(scrambled, recipe.cols, recipe.rows, recipe.order!!, recipe.flips, false))
        val expected = decoded("expected-full.png")

        assertEquals(403, out.width)
        assertEquals(301, out.height)
        assertEquals(rgb(expected).toList(), rgb(out).toList())
    }

    @Test
    fun `the whole path through the bytes ends as a JPEG close to the expected picture`() {
        val result = RecipeDescrambler.apply(resource("scrambled.png"), recipe, codec)

        assertTrue(result is Outcome.Success)
        val out = assertNotNull(codec.decode(result.value))
        val expected = decoded("expected-crop.png")
        assertEquals(expected.width, out.width)
        assertEquals(expected.height, out.height)
        var total = 0L
        for (i in expected.pixels.indices) {
            for (shift in intArrayOf(0, 8, 16)) {
                total += kotlin.math.abs(((expected.pixels[i] shr shift) and 0xFF) - ((out.pixels[i] shr shift) and 0xFF))
            }
        }
        val mean = total.toDouble() / (expected.pixels.size * 3)
        // Lossy compression blurs the hard edges of the fixture's flat colors; a tile in another place would be off by dozens a pixel.
        assertTrue(mean < 8.0, "the mean difference of a channel was $mean")
        // The middle of every tile is flat color, so there it stays within a few levels.
        for (tile in 0 until 12) {
            val x = (tile % 4) * 100 + 50
            val y = (tile / 4) * 100 + 50
            for (shift in intArrayOf(0, 8, 16)) {
                val delta =
                    kotlin.math.abs(((expected.pixels[y * 400 + x] shr shift) and 0xFF) - ((out.pixels[y * 400 + x] shr shift) and 0xFF))
                assertTrue(delta < 40, "tile $tile differs by $delta")
            }
        }
    }
}
