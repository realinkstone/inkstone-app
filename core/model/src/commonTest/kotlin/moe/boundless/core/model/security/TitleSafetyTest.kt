package moe.boundless.core.model.security

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SourceContentRating
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TitleSafetyTest {
    @Test
    fun `a declared rating ranks safe mature restricted and unknown or missing is safe`() {
        assertEquals(TitleSafety.Safe, TitleSafety.ofDeclared(null))
        assertEquals(TitleSafety.Safe, TitleSafety.ofDeclared(ContentRating.Unknown))
        assertEquals(TitleSafety.Mature, TitleSafety.ofDeclared(ContentRating.Mature))
        assertEquals(TitleSafety.Restricted, TitleSafety.ofDeclared(ContentRating.Restricted))
    }

    @Test
    fun `the strictest input wins`() {
        assertEquals(TitleSafety.Mature, effectiveTitleSafety(declared = ContentRating.Mature))
        assertEquals(
            TitleSafety.Restricted,
            effectiveTitleSafety(declared = ContentRating.Mature, sourceRating = SourceContentRating.Restricted),
        )
        assertEquals(TitleSafety.Mature, effectiveTitleSafety(genreFlagged = true))
        assertEquals(TitleSafety.Restricted, effectiveTitleSafety(declared = ContentRating.Mature, titleOverride = TitleSafety.Restricted))
    }

    @Test
    fun `an override can only raise safety`() {
        assertEquals(TitleSafety.Restricted, effectiveTitleSafety(declared = ContentRating.Restricted, titleOverride = TitleSafety.Safe))
    }

    @Test
    fun `a hide level hides what its words say`() {
        assertFalse(SafetyHideLevel.Off.hides(TitleSafety.Restricted))
        assertTrue(SafetyHideLevel.Restricted.hides(TitleSafety.Restricted))
        assertFalse(SafetyHideLevel.Restricted.hides(TitleSafety.Mature))
        assertTrue(SafetyHideLevel.MatureAndRestricted.hides(TitleSafety.Mature))
        assertTrue(SafetyHideLevel.MatureAndRestricted.hides(TitleSafety.Restricted))
        assertFalse(SafetyHideLevel.MatureAndRestricted.hides(TitleSafety.Safe))
    }

    @Test
    fun `stored names read back and an unknown one falls back`() {
        for (safety in TitleSafety.entries) assertEquals(safety, TitleSafety.of(safety.storedName))
        assertEquals(TitleSafety.Safe, TitleSafety.of("nonsense"))
        assertEquals(SafetyHideLevel.Off, SafetyHideLevel.of(null))
        assertEquals(SafetyHideLevel.MatureAndRestricted, SafetyHideLevel.of("matureAndRestricted"))
        assertNull(SafetySurface.ofStoredName("nope"))
    }

    @Test
    fun `the unrestricted rank is worded as Unrestricted`() {
        assertEquals("Unrestricted", TitleSafety.Restricted.label)
    }
}
