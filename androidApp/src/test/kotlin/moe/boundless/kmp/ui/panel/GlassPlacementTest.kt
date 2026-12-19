package moe.boundless.kmp.ui.panel

import androidx.compose.ui.Modifier
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PanelShapes
import moe.boundless.kmp.ui.theme.PreviewLooks
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Glass never holds glass: where a surface sits decides whether it draws as glass or as content on it. */
class GlassPlacementTest {
    private val flat = PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Dark)
    private val glass = PreviewLooks.of(ChromeFinish.Glass, AppearanceMode.Dark)

    @Test
    fun `normal is flat wherever it sits`() {
        assertEquals(SurfaceMaterial.Flat, GlassPlacements.material(flat, GlassPlacement.None))
        assertEquals(SurfaceMaterial.Flat, GlassPlacements.material(flat, GlassPlacement.Surface))
    }

    @Test
    fun `liquid glass over the page is glass`() {
        assertEquals(SurfaceMaterial.Glass, GlassPlacements.material(glass, GlassPlacement.None))
    }

    @Test
    fun `liquid glass on a glass surface is etched`() {
        assertEquals(SurfaceMaterial.Etched, GlassPlacements.material(glass, GlassPlacement.Surface))
    }

    @Test
    fun `every look and placement has exactly one material`() {
        val looks = ChromeFinish.entries.flatMap { f -> AppearanceMode.entries.map { m -> PreviewLooks.of(f, m) } }
        for (look in looks) {
            for (placement in GlassPlacement.entries) {
                val material = GlassPlacements.material(look, placement)
                val expected =
                    when {
                        !look.isGlass -> SurfaceMaterial.Flat
                        placement == GlassPlacement.Surface -> SurfaceMaterial.Etched
                        else -> SurfaceMaterial.Glass
                    }
                assertEquals(expected, material)
            }
        }
    }

    @Test
    fun `a shape lookup returns the shape of each radius`() {
        for (liquidGlass in listOf(false, true)) {
            val shapes = PanelShapes(liquidGlass)
            assertEquals(shapes.pill, shapes.of(PanelRadius.Pill))
            assertEquals(shapes.button, shapes.of(PanelRadius.Button))
            assertEquals(shapes.tile, shapes.of(PanelRadius.Tile))
            assertEquals(shapes.card, shapes.of(PanelRadius.Card))
            assertEquals(shapes.big, shapes.of(PanelRadius.Big))
        }
    }

    @Test
    fun `equal specs make equal modifiers so the cache survives a recomposition`() {
        val spec = SurfaceRecipes.card(flat)
        assertEquals(Modifier.panelSurface(spec), Modifier.panelSurface(spec.copy()))
        assertNotEquals(Modifier.panelSurface(spec), Modifier.panelSurface(spec.copy(radiusDp = 9f)))
    }

    @Test
    fun `the top line starts where the corner arc leaves room for it`() {
        assertEquals(0f, PanelSurfaces.lineInset(0f, 1.5f))
        assertEquals(0f, PanelSurfaces.lineInset(8f, 9f), "past the arc")
        val inset = PanelSurfaces.lineInset(16f, 2.5f)
        assertTrue(abs(inset - 7.41f) < 0.01f, "$inset")
        assertTrue(PanelSurfaces.lineInset(16f, 1.5f) > PanelSurfaces.lineInset(16f, 4f), "nearer the edge the arc is further in")
    }
}
