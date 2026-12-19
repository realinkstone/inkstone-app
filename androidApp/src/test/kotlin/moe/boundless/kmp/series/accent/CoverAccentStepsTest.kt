package moe.boundless.kmp.series.accent

import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.Argb
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The quiet switch from the app's accent to a cover's accent, and the rules of the page accent. */
class CoverAccentStepsTest {
    private val global = AccentPalettes.boundless.tint
    private val seed = Argb.argb(255, 200, 60, 40)

    @Test
    fun `the switch takes 200 ms`() {
        assertEquals(200, CoverAccentSteps.SWITCH_MILLIS)
    }

    @Test
    fun `no progress is no step and full progress is the last one`() {
        assertEquals(0f, CoverAccentSteps.quantize(0f))
        assertEquals(0f, CoverAccentSteps.quantize(-0.3f))
        assertEquals(0f, CoverAccentSteps.quantize(Float.NaN))
        assertEquals(1f, CoverAccentSteps.quantize(1f))
        assertEquals(1f, CoverAccentSteps.quantize(2f))
    }

    @Test
    fun `progress snaps up to a few levels so equal frames share one palette`() {
        val levels = (1..99).map { CoverAccentSteps.quantize(it / 100f) }.toSet()
        assertEquals(CoverAccentSteps.STEPS, levels.size)
        assertTrue(levels.all { it > 0f && it <= 1f })
    }

    @Test
    fun `before the switch begins the page keeps the apps accent`() {
        assertNull(CoverAccentSteps.paletteAt(global, seed, 0f, "cover:x"))
    }

    @Test
    fun `the switch ends on exactly the covers palette`() {
        assertEquals(AccentPalettes.fromSeed(seed, "cover:x"), CoverAccentSteps.paletteAt(global, seed, 1f, "cover:x"))
    }

    @Test
    fun `halfway is a palette between the two tints`() {
        val half = CoverAccentSteps.paletteAt(global, seed, 0.5f, "cover:x")!!
        assertNotEquals(AccentPalettes.fromSeed(seed, "cover:x").tint, half.tint)
        assertNotEquals(global, half.tint)
        assertEquals("cover:x", half.id)
    }

    @Test
    fun `a cover palette id starts with the prefix the page recognizes`() {
        assertEquals("cover:img1|a|https://x/y|p", CoverAccentSteps.idOf("img1|a|https://x/y|p"))
        assertTrue(CoverAccentSteps.idOf("k").startsWith(CoverAccentSteps.ID_PREFIX))
    }

    @Test
    fun `the page look takes the covers accent and keeps everything else`() {
        val look = moe.boundless.core.model.design.ResolvedLook.Default
        val cover = AccentPalettes.fromSeed(seed, "cover:x")
        val page = CoverAccents.lookWith(look, cover)
        assertEquals(cover, page.accent)
        assertEquals(look.surface, page.surface)
        assertEquals(look.tier, page.tier)
        assertEquals(look.dark, page.dark)
    }

    @Test
    fun `a hidden cover lends no color`() {
        assertEquals(false, CoverAccents.mayLend(coverHidden = true))
        assertEquals(true, CoverAccents.mayLend(coverHidden = false))
    }
}
