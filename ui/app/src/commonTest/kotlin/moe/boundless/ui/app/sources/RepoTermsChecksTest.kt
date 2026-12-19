package moe.boundless.ui.app.sources

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RepoTermsChecksTest {
    @Test
    fun `adding needs every statement ticked`() {
        var mask = 0
        assertFalse(RepoTermsChecks.allTicked(mask, 3))
        for (index in 0..1) mask = RepoTermsChecks.toggled(mask, index)
        assertFalse(RepoTermsChecks.allTicked(mask, 3))
        mask = RepoTermsChecks.toggled(mask, 2)
        assertTrue(RepoTermsChecks.allTicked(mask, 3))
    }

    @Test
    fun `a second tap unticks`() {
        val ticked = RepoTermsChecks.toggled(0, 1)
        assertTrue(RepoTermsChecks.isTicked(ticked, 1))
        assertFalse(RepoTermsChecks.isTicked(ticked, 0))
        assertEquals(0, RepoTermsChecks.toggled(ticked, 1))
    }

    @Test
    fun `the ticked statements are counted`() {
        var mask = 0
        assertEquals(0, RepoTermsChecks.tickedCount(mask, 3))
        mask = RepoTermsChecks.toggled(RepoTermsChecks.toggled(mask, 0), 2)
        assertEquals(2, RepoTermsChecks.tickedCount(mask, 3))
        assertEquals(1, RepoTermsChecks.tickedCount(mask, 2), "only the first two statements are counted")
    }

    @Test
    fun `with no statements nothing can be added`() {
        assertFalse(RepoTermsChecks.allTicked(0, 0))
    }
}
