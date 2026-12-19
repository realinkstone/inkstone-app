package moe.boundless.desktop.ui.textreplace

import moe.boundless.core.model.reader.replace.TextReplaceRule
import moe.boundless.feature.settings.textreplace.ReplaceSource
import moe.boundless.feature.settings.textreplace.TextReplaceGroup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReplaceRulesTest {
    private fun rule(
        id: String,
        order: Int,
        group: String = "",
        pattern: String = "x$id",
        replacement: String = "",
    ) = TextReplaceRule(id = id, pattern = pattern, replacement = replacement, group = group, order = order)

    @Test
    fun `a row quotes a pattern as one short line`() {
        assertEquals("a\\nb\\tc", ReplaceRules.quote("a\nb\tc"))
        assertEquals("a\\nb", ReplaceRules.quote("a\r\nb"))
        val long = "x".repeat(200)
        val quoted = ReplaceRules.quote(long)
        assertEquals(48, quoted.length)
        assertTrue(quoted.endsWith("…"))
    }

    @Test
    fun `a rule is named by its name else by its pattern`() {
        assertEquals("Ads", ReplaceRules.labelOf(rule("1", 0).copy(name = " Ads ")))
        assertEquals("x1", ReplaceRules.labelOf(rule("1", 0)))
    }

    @Test
    fun `the summary says the change then how and where it applies`() {
        assertEquals("Removes \"x1\"\nText", ReplaceRules.summaryOf(rule("1", 0)))
        val both = rule("2", 0, replacement = "y").copy(applyToTitle = true, isRegex = false, includeSources = listOf("a"))
        assertEquals("Replaces \"x2\" with \"y\"\nText and Titles, Plain text, Chosen sources only", ReplaceRules.summaryOf(both))
        val failing = rule("3", 0).copy(failing = true, excludeSources = listOf("a"))
        assertEquals(
            "Removes \"x3\"\nSkipped because it ran too long. Edit it or switch it on to try again., Some sources excluded",
            ReplaceRules.summaryOf(failing),
        )
        assertEquals("Removes \"x4\"", ReplaceRules.summaryOf(rule("4", 0).copy(applyToContent = false)))
    }

    @Test
    fun `the row of the Novels page counts the rules that are on`() {
        assertEquals("Find and replace text in novels as you read.", ReplaceRules.rowSummary(0, 0))
        assertEquals("1 of 1 rule is on.", ReplaceRules.rowSummary(1, 1))
        assertEquals("2 of 5 rules are on.", ReplaceRules.rowSummary(2, 5))
    }

    @Test
    fun `sources are named by name when one and by count when many`() {
        val sources = listOf(ReplaceSource("a", "Alpha"), ReplaceSource("b", "Beta"))
        assertEquals("None chosen", ReplaceRules.sourcesLabel(emptyList(), sources))
        assertEquals("Alpha", ReplaceRules.sourcesLabel(listOf("a"), sources))
        assertEquals("gone", ReplaceRules.sourcesLabel(listOf("gone"), sources))
        assertEquals("2 sources", ReplaceRules.sourcesLabel(listOf("a", "b"), sources))
    }

    @Test
    fun `a source that is no longer installed stays in the picker so it can be taken out`() {
        val sources = listOf(ReplaceSource("a", "Alpha"), ReplaceSource("b", "Beta"))
        val choices = ReplaceRules.pickerChoices(sources, listOf("b", "gone"))
        assertEquals(listOf("a", "b", "gone"), choices.map { it.id })
        assertEquals(listOf("a", "gone"), ReplaceRules.inOrder(choices, setOf("gone", "a")))
        assertEquals(listOf("b"), ReplaceRules.filtered(choices, " BET ").map { it.id })
        assertEquals(3, ReplaceRules.filtered(choices, "  ").size)
    }

    @Test
    fun `the editor says nothing about an empty pattern and refuses one that cannot run`() {
        assertNull(ReplaceRules.patternProblem("", true, ""))
        assertNull(ReplaceRules.patternProblem("ad", true, ""))
        assertTrue(ReplaceRules.patternProblem("(", true, "")!!.startsWith("Not a valid pattern"))
        assertNull(ReplaceRules.patternProblem("(", false, ""))
        assertTrue(ReplaceRules.patternProblem("a*", true, "")!!.contains("matches empty text"))
    }

    @Test
    fun `a rule needs a place to apply and cannot be saved while it runs too long`() {
        assertEquals("Turn on Apply to Text or Apply to Titles.", ReplaceRules.otherProblem(false, false, false))
        assertEquals("This pattern takes too long to run. Simplify it.", ReplaceRules.otherProblem(true, false, true))
        assertNull(ReplaceRules.otherProblem(true, false, false))
        assertTrue(ReplaceRules.canSave("ad", true, "", true, false, false))
        assertFalse(ReplaceRules.canSave("", true, "", true, false, false))
        assertFalse(ReplaceRules.canSave("ad", true, "", false, false, false))
        assertFalse(ReplaceRules.canSave("ad", true, "", true, false, true))
    }

    @Test
    fun `the run order is by number across the groups`() {
        val groups =
            listOf(
                TextReplaceGroup("a", listOf(rule("1", 0, "a"), rule("3", 2, "a"))),
                TextReplaceGroup("b", listOf(rule("2", 1, "b"))),
            )
        assertEquals(listOf("1", "2", "3"), ReplaceRules.runOrder(groups).map { it.id })
    }

    @Test
    fun `a rule moves past its neighbour in the group and across the rules of other groups between them`() {
        val one = rule("1", 0, "a")
        val two = rule("2", 1, "b")
        val three = rule("3", 2, "a")
        val order = listOf(one, two, three)
        val groupA = listOf(one, three)
        assertEquals(2, ReplaceRules.steps(order, groupA, "3", earlier = true))
        assertEquals(2, ReplaceRules.steps(order, groupA, "1", earlier = false))
        assertEquals(0, ReplaceRules.steps(order, groupA, "1", earlier = true))
        assertEquals(0, ReplaceRules.steps(order, groupA, "3", earlier = false))
        assertEquals(0, ReplaceRules.steps(order, groupA, "missing", earlier = false))
        assertEquals(1, ReplaceRules.steps(order, order, "2", earlier = true))
    }

    @Test
    fun `a group is found by one of its rules and hidden rules leave no empty group behind`() {
        val groups =
            listOf(
                TextReplaceGroup("a", listOf(rule("1", 0, "a"), rule("3", 2, "a"))),
                TextReplaceGroup("b", listOf(rule("2", 1, "b"))),
            )
        assertEquals(listOf("1", "3"), ReplaceRules.groupOf(groups, "3").map { it.id })
        assertTrue(ReplaceRules.groupOf(groups, "zzz").isEmpty())
        val shown = ReplaceRules.without(groups, setOf("2", "3"))
        assertEquals(listOf("a"), shown.map { it.name })
        assertEquals(listOf("1"), shown.single().rules.map { it.id })
        assertEquals(groups, ReplaceRules.without(groups, emptySet()))
    }

    @Test
    fun `the unnamed group is called Rules and an export gets its extension`() {
        assertEquals("Rules", ReplaceRules.groupName(""))
        assertEquals("Ads", ReplaceRules.groupName("Ads"))
        assertEquals("rules.json", ReplaceRules.withExtension("rules"))
        assertEquals("rules.txt", ReplaceRules.withExtension("rules.txt"))
    }
}
