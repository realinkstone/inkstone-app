package moe.boundless.core.model.community

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LookRulesTest {
    @Test
    fun `plain edge and duo are free for everyone`() {
        listOf(LookFrame.Plain, LookFrame.Edge, LookFrame.Duo).forEach {
            assertEquals(FrameAccess.Free, LookRules.frameAccess(it, 0))
        }
    }

    @Test
    fun `aurora and sheen are locked until a supporter level`() {
        assertEquals(FrameAccess.Locked, LookRules.frameAccess(LookFrame.Aurora, 0))
        assertEquals(FrameAccess.Locked, LookRules.frameAccess(LookFrame.Sheen, 0))
        assertEquals(FrameAccess.Free, LookRules.frameAccess(LookFrame.Aurora, LookRules.SUPPORTER_LEVEL))
        assertEquals(FrameAccess.Free, LookRules.frameAccess(LookFrame.Sheen, 5))
    }

    @Test
    fun `the season metals are earned at every level`() {
        listOf(LookFrame.Gold, LookFrame.Silver, LookFrame.Bronze).forEach {
            assertEquals(FrameAccess.Earned, LookRules.frameAccess(it, 0))
            assertEquals(FrameAccess.Earned, LookRules.frameAccess(it, 9))
        }
    }

    @Test
    fun `dots waves and tag styles follow the founder level`() {
        assertEquals(FrameAccess.Free, LookRules.patternAccess(LookPattern.Lines, 0))
        assertEquals(FrameAccess.Locked, LookRules.patternAccess(LookPattern.Waves, 0))
        assertEquals(FrameAccess.Free, LookRules.patternAccess(LookPattern.Dots, 1))
        assertEquals(FrameAccess.Free, LookRules.tagStyleAccess(TagStyle.Plain, 0))
        assertEquals(FrameAccess.Locked, LookRules.tagStyleAccess(TagStyle.Solid, 0))
    }

    @Test
    fun `black on white and white on black are the strongest pairs`() {
        val white = LookRules.contrast(look(c0 = "#000000", c1 = "#000000"))
        assertEquals("#FFFFFF", white.pillHex)
        assertTrue(white.ratioC0 > 20.0)
        val black = LookRules.contrast(look(c0 = "#FFFFFF", c1 = "#FFFFFF"))
        assertEquals("#000000", black.pillHex)
        assertTrue(black.passes)
    }

    @Test
    fun `a dark and a light colour together fail the three to one check`() {
        val report = LookRules.contrast(look(c0 = "#101010", c1 = "#F0F0F0"))
        assertFalse(report.passes)
        val found = LookRules.issues(look(c0 = "#101010", c1 = "#F0F0F0"), 0)
        assertTrue(found.any { it is LookIssue.LowContrast })
    }

    @Test
    fun `a bad colour is named and never passes contrast`() {
        val found = LookRules.issues(look(c0 = "red"), 0)
        assertTrue(LookIssue.BadColour("c0") in found)
        assertEquals(0.0, LookRules.contrast(look(c0 = "red")).ratioC0)
    }

    @Test
    fun `a locked frame and a locked pattern are both reported`() {
        val found = LookRules.issues(look(frame = LookFrame.Aurora, pattern = LookPattern.Dots, tagStyle = TagStyle.Outline), 0)
        assertTrue(LookIssue.FrameLocked(LookFrame.Aurora) in found)
        assertTrue(LookIssue.PatternLocked(LookPattern.Dots) in found)
        assertTrue(LookIssue.TagStyleLocked(TagStyle.Outline) in found)
        assertEquals(emptyList(), LookRules.issues(look(frame = LookFrame.Aurora, pattern = LookPattern.Dots), 1))
    }

    @Test
    fun `a metal frame is refused unless the guild already wears it`() {
        val gold = look(frame = LookFrame.Gold)
        assertTrue(LookIssue.FrameEarned(LookFrame.Gold) in LookRules.issues(gold, 3))
        assertEquals(emptyList(), LookRules.issues(gold, 3, current = gold))
    }

    @Test
    fun `hex colours need a hash and six digits`() {
        assertTrue(LookRules.isHex("#aBc123"))
        assertFalse(LookRules.isHex("aBc123"))
        assertFalse(LookRules.isHex("#abc"))
        assertFalse(LookRules.isHex("#gggggg"))
    }

    @Test
    fun `frame specs follow the look`() {
        assertFalse(FrameSpec.of(look(frame = LookFrame.Plain)).visible)
        assertEquals(listOf("#223344", "#334455"), FrameSpec.of(look(frame = LookFrame.Duo)).ring)
        assertEquals(listOf("#D4AF37"), FrameSpec.of(look(frame = LookFrame.Gold)).ring)
        assertTrue(FrameSpec.of(look(frame = LookFrame.Sheen)).sweepMillis > 0)
        assertEquals(0, FrameSpec.of(look(frame = LookFrame.Edge)).sweepMillis)
    }
}
