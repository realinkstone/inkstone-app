package moe.boundless.ui.mint

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MintArtTest {
    @Test
    fun `a wash from the bottom is clear above its reach and solid at the foot`() =
        assertEquals(
            listOf(0f to 0f, 0.5f to 0f, 0.75f to 1f, 1f to 1f),
            fadeStops(PageEdge.Bottom, reach = 0.5f, hold = 0.25f, strength = 1f),
        )

    @Test
    fun `a wash from the top is the same turned over`() =
        assertEquals(
            listOf(0f to 1f, 0.25f to 1f, 0.5f to 0f, 1f to 0f),
            fadeStops(PageEdge.Top, reach = 0.5f, hold = 0.25f, strength = 1f),
        )

    @Test
    fun `the sides wash as the ends do`() {
        assertEquals(fadeStops(PageEdge.Bottom, 0.5f, 0.25f, 0.5f), fadeStops(PageEdge.Right, 0.5f, 0.25f, 0.5f))
        assertEquals(fadeStops(PageEdge.Top, 0.5f, 0.25f, 0.5f), fadeStops(PageEdge.Left, 0.5f, 0.25f, 0.5f))
    }

    @Test
    fun `a hold past the reach is held to it`() =
        assertEquals(
            listOf(0f to 0f, 0.5f to 0f, 0.5f to 1f, 1f to 1f),
            fadeStops(PageEdge.Bottom, reach = 0.5f, hold = 0.9f, strength = 1f),
        )

    @Test
    fun `shares and strength are held to the range`() =
        assertEquals(
            listOf(0f to 1f, 0f to 1f, 1f to 0f, 1f to 0f),
            fadeStops(PageEdge.Top, reach = 2f, hold = -1f, strength = 3f),
        )

    @Test
    fun `no strength gives no wash`() = assertTrue(fadeStops(PageEdge.Bottom, 0.5f, 0.25f, 0f).all { it.second == 0f })

    @Test
    fun `the stops never run backwards`() {
        for (edge in PageEdge.entries) {
            for (reach in listOf(-1f, 0f, 0.3f, 1f, 4f)) {
                for (hold in listOf(-1f, 0f, 0.2f, 1f, 4f)) {
                    val places = fadeStops(edge, reach, hold, 1f).map { it.first }
                    assertEquals(places.sorted(), places, "$edge reach $reach hold $hold")
                }
            }
        }
    }
}
