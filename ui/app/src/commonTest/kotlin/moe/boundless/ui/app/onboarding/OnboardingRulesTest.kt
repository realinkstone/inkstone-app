package moe.boundless.ui.app.onboarding

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OnboardingRulesTest {
    @Test
    fun `the icon page is only offered where the icon can change`() {
        assertEquals(
            listOf(OnboardingStep.Welcome, OnboardingStep.Accent, OnboardingStep.Icon, OnboardingStep.Finish),
            OnboardingRules.steps(offersIcons = true, offersSidebar = false),
        )
        assertEquals(
            listOf(OnboardingStep.Welcome, OnboardingStep.Accent, OnboardingStep.Finish),
            OnboardingRules.steps(offersIcons = false, offersSidebar = false),
        )
        assertEquals(OnboardingStep.entries, OnboardingRules.steps(offersIcons = true, offersSidebar = true))
    }

    @Test
    fun `next stops on the last page`() {
        assertEquals(1, OnboardingRules.next(0, 5))
        assertEquals(4, OnboardingRules.next(3, 5))
        assertNull(OnboardingRules.next(4, 5))
    }

    @Test
    fun `skip is offered on every page but the last`() {
        assertTrue(OnboardingRules.skipOffered(0, 5))
        assertTrue(OnboardingRules.skipOffered(3, 5))
        assertFalse(OnboardingRules.skipOffered(4, 5))
    }

    @Test
    fun `the counter pads to two digits`() {
        assertEquals("01 / 05", OnboardingRules.counter(0, 5))
        assertEquals("10 / 12", OnboardingRules.counter(9, 12))
    }

    @Test
    fun `tags are unique across pages and the page tags`() {
        val tags =
            OnboardingStep.entries.map(OnboardingTags::page) +
                listOf(OnboardingTags.ROOT, OnboardingTags.SKIP, OnboardingTags.CONTINUE, OnboardingTags.PROGRESS)
        assertEquals(tags.size, tags.toSet().size)
    }
}
