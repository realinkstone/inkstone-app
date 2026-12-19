package moe.boundless.kmp.ui.panel

import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.GlassRecipe
import moe.boundless.core.model.design.ShadowSpec
import moe.boundless.core.model.design.SurfaceTokens
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The geometry of the cached shadow mask, and the one rule that keeps the card shadow to large surfaces. */
class ShadowPlanTest {
    private val card = SurfaceTokens.Dark.cardShadow

    private fun plan(
        spec: ShadowSpec,
        widthDp: Float,
        heightDp: Float,
        cornerDp: Float = 8f,
        density: Float = 2f,
    ): ShadowPlan? = ShadowPlan.of(spec, widthDp * density, heightDp * density, cornerDp * density, density)

    @Test
    fun `the card shadow rectangle is the card shrunk by 16 and moved down 10`() {
        val plan = assertNotNull(plan(card, 360f, 240f))
        val reach = 78f // three sigmas of a blur of 26 at density 2
        assertEquals(-46f, plan.left, 0.01f)
        assertEquals(-26f, plan.top, 0.01f)
        assertEquals(reach * plan.scale, plan.rectLeft, 0.01f)
        assertEquals(reach * plan.scale, plan.rectTop, 0.01f)
        assertEquals((656f + reach) * plan.scale, plan.rectRight, 0.01f)
        assertEquals((416f + reach) * plan.scale, plan.rectBottom, 0.01f)
    }

    @Test
    fun `the mask is small and scales to the blur`() {
        val plan = assertNotNull(plan(card, 360f, 240f))
        assertEquals(PanelSurfaces.MASK_SIGMA_PX, plan.sigma, 0.001f)
        assertTrue(plan.bitmapWidth < 300 && plan.bitmapHeight < 300, "${plan.bitmapWidth} by ${plan.bitmapHeight}")
        assertEquals(plan.bitmapWidth.toFloat(), plan.width * plan.scale, 0.01f)
        assertEquals(plan.bitmapHeight.toFloat(), plan.height * plan.scale, 0.01f)
    }

    @Test
    fun `the corner follows the spread`() {
        val plan = assertNotNull(plan(card, 360f, 240f, cornerDp = 32f))
        // 64 px corner less the 32 px spread, in mask pixels
        assertEquals(32f * plan.scale, plan.corner, 0.01f)
        val flat = assertNotNull(plan(card, 360f, 240f, cornerDp = 8f))
        assertEquals(0f, flat.corner, 0.001f)
    }

    @Test
    fun `a small surface has no card shadow`() {
        assertNull(plan(card, 30f, 30f, density = 1f))
        assertNull(plan(card, 32f, 200f, density = 1f))
        assertNotNull(plan(card, 40f, 40f, density = 1f))
        assertNotNull(plan(card, 60f, 60f, density = 2f), "60 dp is 120 px and the spread takes 64, so 56 px is left")
    }

    @Test
    fun `a huge mask is skipped`() {
        assertNull(plan(card, 50_000f, 50_000f, density = 1f))
    }

    @Test
    fun `a tint shadow without spread reaches past the control`() {
        val spec = GlassRecipe.selectionShadow(AccentPalettes.boundless)
        val plan = assertNotNull(plan(spec, 100f, 48f, cornerDp = 17f, density = 3f))
        assertEquals(0f, spec.spread.toFloat())
        val reach = ceil(3.0 * 18.0).toFloat()
        assertEquals(-reach, plan.left, 0.01f)
        assertEquals(9f - reach, plan.top, 0.01f)
        assertEquals(51f * plan.scale, plan.corner, 0.01f)
    }

    @Test
    fun `no blur keeps the full scale`() {
        val sharp = ShadowSpec(color = 0xFF000000.toInt(), dx = 0.0, dy = 2.0, blur = 0.0, spread = 0.0)
        val plan = assertNotNull(plan(sharp, 100f, 50f, density = 1f))
        assertEquals(1f, plan.scale)
        assertEquals(0f, plan.sigma)
    }
}
