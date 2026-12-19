package moe.boundless.ui.app.browse

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TitleMenuRulesTest {
    @Test
    fun `a title offers to open play and play the first episode`() {
        assertEquals(
            listOf(TitleAction.Open, TitleAction.Play, TitleAction.PlayFirst),
            TitleMenuRules.linesOf(hidden = false, saved = false, canSave = false, canCopy = false),
        )
    }

    @Test
    fun `a host that can save offers to add a title and to remove a saved one`() {
        assertEquals(
            listOf(TitleAction.Open, TitleAction.Play, TitleAction.PlayFirst, TitleAction.Add),
            TitleMenuRules.linesOf(hidden = false, saved = false, canSave = true, canCopy = false),
        )
        assertEquals(
            listOf(TitleAction.Open, TitleAction.Play, TitleAction.PlayFirst, TitleAction.Remove),
            TitleMenuRules.linesOf(hidden = false, saved = true, canSave = true, canCopy = false),
        )
    }

    @Test
    fun `a hidden cover offers to be shown and nothing that plays or saves it`() {
        assertEquals(
            listOf(TitleAction.Reveal),
            TitleMenuRules.linesOf(hidden = true, saved = true, canSave = true, canCopy = false),
        )
    }

    @Test
    fun `copying the name ends the menu where the host can copy`() {
        assertEquals(
            listOf(TitleAction.Open, TitleAction.Play, TitleAction.PlayFirst, TitleAction.Copy),
            TitleMenuRules.linesOf(hidden = false, saved = false, canSave = false, canCopy = true),
        )
        assertEquals(
            listOf(TitleAction.Reveal, TitleAction.Copy),
            TitleMenuRules.linesOf(hidden = true, saved = false, canSave = true, canCopy = true),
        )
    }

    @Test
    fun `a plain touch is a click`() {
        val guard = LongPressGuard()
        guard.pressStarted()
        assertTrue(guard.allowsClick())
        assertTrue(guard.allowsClick())
    }

    @Test
    fun `the click that ends a long press is swallowed once`() {
        val guard = LongPressGuard()
        guard.pressStarted()
        guard.longPressed()
        assertFalse(guard.allowsClick())
        assertTrue(guard.allowsClick())
    }

    @Test
    fun `a new touch forgets an earlier long press`() {
        val guard = LongPressGuard()
        guard.pressStarted()
        guard.longPressed()
        guard.pressStarted()
        assertTrue(guard.allowsClick())
    }
}
