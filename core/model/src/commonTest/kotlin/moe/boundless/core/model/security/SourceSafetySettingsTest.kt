package moe.boundless.core.model.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourceSafetySettingsTest {
    @Test
    fun `every default is what the app did before`() {
        val fresh = SourceSafetySettings()
        for (surface in SafetySurface.entries) assertEquals(SafetyHideLevel.Off, fresh.levelFor(surface))
        assertEquals(IncognitoRule.Never, fresh.incognitoRule)
        assertEquals(TitleSafety.Mature, fresh.incognitoMinLevel)
        assertFalse(fresh.libraryHides(TitleSafety.Restricted))
        assertFalse(fresh.incognitoAppliesTo(TitleSafety.Restricted))
    }

    @Test
    fun `a surface hides by its own level`() {
        val settings = SourceSafetySettings().withLevel(SafetySurface.UpdatesFeed, SafetyHideLevel.MatureAndRestricted)
        assertTrue(settings.hides(SafetySurface.UpdatesFeed, TitleSafety.Mature))
        assertFalse(settings.hides(SafetySurface.HistoryAndContinue, TitleSafety.Mature))
    }

    @Test
    fun `hiding mature from the library hides unrestricted too but not the other way round`() {
        val mature = SourceSafetySettings(hideMatureFromLibrary = true)
        assertTrue(mature.libraryHides(TitleSafety.Mature))
        assertTrue(mature.libraryHides(TitleSafety.Restricted))
        val restricted = SourceSafetySettings(hideRestrictedFromLibrary = true)
        assertFalse(restricted.libraryHides(TitleSafety.Mature))
        assertTrue(restricted.libraryHides(TitleSafety.Restricted))
        assertFalse(mature.libraryHides(TitleSafety.Safe))
    }

    @Test
    fun `a source can be hidden and shown again`() {
        val hidden = SourceSafetySettings().withSourceHidden("asura", true)
        assertTrue(hidden.isSourceHidden("asura"))
        assertFalse(hidden.isSourceHidden("other"))
        assertFalse(hidden.withSourceHidden("asura", false).isSourceHidden("asura"))
    }

    @Test
    fun `the incognito rule applies from its minimum level up and never to a safe title`() {
        val ask = SourceSafetySettings(incognitoRule = IncognitoRule.Ask, incognitoMinLevel = TitleSafety.Mature)
        assertTrue(ask.incognitoAppliesTo(TitleSafety.Mature))
        assertTrue(ask.incognitoAppliesTo(TitleSafety.Restricted))
        assertFalse(ask.incognitoAppliesTo(TitleSafety.Safe))
        val restrictedOnly = ask.copy(incognitoMinLevel = TitleSafety.Restricted)
        assertFalse(restrictedOnly.incognitoAppliesTo(TitleSafety.Mature))
        assertTrue(restrictedOnly.incognitoAppliesTo(TitleSafety.Restricted))
    }

    @Test
    fun `the incognito decision follows the truth table`() {
        fun decide(
            rule: IncognitoRule,
            safety: TitleSafety,
            answer: Boolean? = null,
            min: TitleSafety = TitleSafety.Mature,
        ) = incognitoDecisionFor(rule, min, safety, answer)
        assertEquals(IncognitoOpenDecision.None, decide(IncognitoRule.Never, TitleSafety.Restricted))
        assertEquals(IncognitoOpenDecision.None, decide(IncognitoRule.Always, TitleSafety.Safe))
        assertEquals(IncognitoOpenDecision.None, decide(IncognitoRule.Always, TitleSafety.Mature, min = TitleSafety.Restricted))
        assertEquals(IncognitoOpenDecision.Lease, decide(IncognitoRule.Always, TitleSafety.Mature))
        assertEquals(IncognitoOpenDecision.Ask, decide(IncognitoRule.Ask, TitleSafety.Mature))
        assertEquals(IncognitoOpenDecision.Lease, decide(IncognitoRule.Ask, TitleSafety.Mature, answer = true))
        assertEquals(IncognitoOpenDecision.None, decide(IncognitoRule.Ask, TitleSafety.Mature, answer = false))
    }

    @Test
    fun `the lease reason names the rating or the choice`() {
        assertEquals("it is rated Mature", incognitoLeaseReason(TitleSafety.Mature, asked = false))
        assertEquals("it is rated Unrestricted", incognitoLeaseReason(TitleSafety.Restricted, asked = false))
        assertEquals("you chose to read it in incognito", incognitoLeaseReason(TitleSafety.Mature, asked = true))
    }

    @Test
    fun `the minimum level offers unrestricted only once unlocked or already chosen`() {
        assertEquals(listOf(TitleSafety.Mature), incognitoMinLevelOptions(unrestrictedUnlocked = false, current = TitleSafety.Mature))
        assertEquals(
            listOf(TitleSafety.Mature, TitleSafety.Restricted),
            incognitoMinLevelOptions(unrestrictedUnlocked = true, current = TitleSafety.Mature),
        )
        assertEquals(
            listOf(TitleSafety.Mature, TitleSafety.Restricted),
            incognitoMinLevelOptions(unrestrictedUnlocked = false, current = TitleSafety.Restricted),
        )
    }
}
