package moe.boundless.kmp.ui.panel

import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.kmp.ui.theme.PreviewLooks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FloatingCapsulesTest {
    @Test
    fun `the capsule has a solid base under its glass, so the page never reads through it`() {
        for (finish in ChromeFinish.entries) {
            val look = PreviewLooks.of(finish, AppearanceMode.Dark)
            val spec = FloatingCapsules.spec(look, heightDp = 64f)
            assertEquals(look.surface.surfaceSolid, spec.fill, "fill in $finish")
            assertNotNull(spec.shadow, "shadow in $finish")
        }
    }

    @Test
    fun `the capsule and the lens are true capsules in every finish, so the lens runs concentric`() {
        for (finish in ChromeFinish.entries) {
            val look = PreviewLooks.of(finish, AppearanceMode.Dark)
            assertEquals(32f, FloatingCapsules.spec(look, heightDp = 64f).radiusDp, "capsule in $finish")
            assertEquals(26f, FloatingCapsules.lens(look, heightDp = 52f).radiusDp, "lens in $finish")
        }
    }

    @Test
    fun `the lens is the accent gradient in Normal, with no shadow of its own`() {
        val look = PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Dark)
        val spec = FloatingCapsules.lens(look, heightDp = 52f)
        assertEquals(look.accent.accent.size, spec.fillGradient.size)
        assertNull(spec.shadow)
    }

    @Test
    fun `the lens is the selection glass in Liquid Glass, a pill of half its height with a shadow and a rim`() {
        val look = PreviewLooks.of(ChromeFinish.Glass, AppearanceMode.Dark)
        val spec = FloatingCapsules.lens(look, heightDp = 52f)
        assertEquals(26f, spec.radiusDp)
        assertNotNull(spec.shadow)
        assertTrue(spec.fillGradient.isNotEmpty())
        assertEquals(PanelSurfaces.SELECTION_RIM_DP, spec.hairlineDp)
    }

    @Test
    fun `the ink on a glass lens is the more legible of white and the dark ink on its middle, whatever the accent`() {
        for (palette in AccentPalettes.all) {
            val look = PreviewLooks.of(ChromeFinish.Glass, AppearanceMode.Dark, palette.id)
            val ink = FloatingCapsules.lensInk(look)
            val middle = Argb.lerp(look.accent.tint, look.accent.accent.last(), 0.5)
            val other = if (ink == Argb.WHITE) AccentPalettes.darkInk else Argb.WHITE
            assertTrue(Argb.contrast(middle, ink) >= Argb.contrast(middle, other), "ink of ${palette.id}")
        }
    }

    @Test
    fun `the ink on the Normal lens is the accent's own on accent`() {
        val look = PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Dark)
        assertEquals(look.accent.onAccent, FloatingCapsules.lensInk(look))
    }
}
