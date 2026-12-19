package moe.boundless.kmp.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/** The radius table of design 3.4 and its mapping onto the M3 shape slots. */
class PanelShapesTest {
    @Test
    fun `normal radii are 3 4 6 8 and 10`() {
        assertEquals(listOf(3.0, 4.0, 6.0, 8.0, 10.0), PanelRadius.entries.map { it.radiusDp(liquidGlass = false) })
    }

    @Test
    fun `liquid glass radii are three times the radius plus 8`() {
        assertEquals(listOf(17.0, 20.0, 26.0, 32.0, 38.0), PanelRadius.entries.map { it.radiusDp(liquidGlass = true) })
    }

    @Test
    fun `the shapes are rounded corners of those radii`() {
        val normal = PanelShapes(liquidGlass = false)
        assertEquals(RoundedCornerShape(3.dp), normal.pill)
        assertEquals(RoundedCornerShape(4.dp), normal.button)
        assertEquals(RoundedCornerShape(6.dp), normal.tile)
        assertEquals(RoundedCornerShape(8.dp), normal.card)
        assertEquals(RoundedCornerShape(10.dp), normal.big)
        val glass = PanelShapes(liquidGlass = true)
        assertEquals(RoundedCornerShape(17.dp), glass.pill)
        assertEquals(RoundedCornerShape(20.dp), glass.button)
        assertEquals(RoundedCornerShape(26.dp), glass.tile)
        assertEquals(RoundedCornerShape(32.dp), glass.card)
        assertEquals(RoundedCornerShape(38.dp), glass.big)
    }

    @Test
    fun `extra small to extra large are pill button tile card and big`() {
        for (liquidGlass in listOf(false, true)) {
            val shapes = PanelShapes(liquidGlass)
            val material = shapes.material
            assertEquals(shapes.pill, material.extraSmall, "extra small, glass $liquidGlass")
            assertEquals(shapes.button, material.small, "small, glass $liquidGlass")
            assertEquals(shapes.tile, material.medium, "medium, glass $liquidGlass")
            assertEquals(shapes.card, material.large, "large, glass $liquidGlass")
            assertEquals(shapes.big, material.extraLarge, "extra large, glass $liquidGlass")
        }
    }

    @Test
    fun `a poster cover is the tile radius in normal and a fixed 16 in liquid glass`() {
        assertEquals(RoundedCornerShape(6.dp), PanelShapes(liquidGlass = false).cover)
        assertEquals(RoundedCornerShape(16.dp), PanelShapes(liquidGlass = true).cover)
    }
}
