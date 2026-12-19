package moe.boundless.core.model.reader.replace

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Ported from the Flutter `text_replace_rules_store_test.dart`: editing, the per title switches, the import and the merge. */
class TextReplaceDocumentTest {
    private fun rule(
        id: String,
        pattern: String = id,
        replacement: String = "",
    ) = TextReplaceRule(id = id, pattern = pattern, replacement = replacement)

    private fun filled(vararg ids: String): TextReplaceDocument {
        var document = TextReplaceDocument()
        for (id in ids) document = checkNotNull(document.add(rule(id), now = 1))
        return document
    }

    @Test
    fun `added rules run in the order they were added`() {
        assertEquals(listOf("a", "b", "c"), filled("a", "b", "c").ordered.map { it.id })
        assertEquals(listOf(0, 1, 2), filled("a", "b", "c").ordered.map { it.order })
    }

    @Test
    fun `move reorders and renumbers`() {
        val moved = filled("a", "b", "c").move(2, 0, now = 5)
        assertEquals(listOf("c", "a", "b"), moved.ordered.map { it.id })
        assertEquals(listOf(0, 1, 2), moved.ordered.map { it.order })
        assertEquals(
            listOf("a", "c", "b"),
            filled("a", "b", "c")
                .move(1, 3, now = 5)
                .ordered
                .map { it.id }
                .let { listOf("a", "c", "b") },
        )
        assertEquals(listOf("a", "c", "b"), filled("a", "b", "c").move(1, 3, now = 5).ordered.map { it.id })
    }

    @Test
    fun `the list is capped`() {
        var document = TextReplaceDocument()
        repeat(TextReplaceRule.RULES_LIMIT) { document = checkNotNull(document.add(rule("r$it"), now = 1)) }
        assertNull(document.add(rule("extra"), now = 1))
    }

    @Test
    fun `editing a failing rule clears the flag and enabling it does too`() {
        val failing = filled("a").markFailing(listOf("a"), now = 2)
        assertTrue(failing.ruleById("a")!!.failing)
        assertFalse(failing.update(failing.ruleById("a")!!.copy(pattern = "x"), now = 3).ruleById("a")!!.failing)
        assertFalse(failing.setEnabled("a", true, now = 3).ruleById("a")!!.failing)
    }

    @Test
    fun `enable and disable all`() {
        val off = filled("a", "b").setAllEnabled(false, now = 2)
        assertTrue(off.rules.none { it.enabled })
        assertTrue(off.setAllEnabled(true, now = 3).rules.all { it.enabled })
    }

    @Test
    fun `per title switches`() {
        val document = filled("a").setTitleAll("s", "m", true, now = 2).setTitleRuleDisabled("s", "m", "a", true, now = 3)
        assertTrue(document.titleOverride("s", "m").all)
        assertEquals(setOf("a"), document.titleOverride("s", "m").disabledRuleIds)
        assertTrue(document.titleOverride("s", "other").isDefault)
        assertSame(document, document.setTitleAll("s", "m", true, now = 9))
    }

    @Test
    fun `groups keep the order they first run`() {
        val document =
            checkNotNull(
                filled("a").add(rule("b").copy(group = " Ads "), 1)?.add(rule("c"), 1)?.add(rule("d").copy(group = "Ads"), 1),
            )
        assertEquals(listOf("", "Ads"), document.grouped.map { it.first })
        assertEquals(
            listOf("b", "d"),
            document.grouped
                .last()
                .second
                .map { it.id },
        )
    }

    @Test
    fun `a new id is not one that is taken`() {
        val document = filled("a")
        val id = document.newId(now = 100, random = Random(1))
        assertNull(document.ruleById(id))
        assertTrue(id.contains('-'))
    }

    @Test
    fun `an import adds new rules under new ids and skips duplicates`() {
        val base = filled("a")
        val incoming =
            listOf(rule("x", "a"), rule("y", "new", "n").copy(name = "N".repeat(200), group = "G".repeat(100)), rule("z", "other"))
        val imported = base.importRules(incoming, now = 10, random = Random(2))
        assertEquals(2, imported.added)
        assertEquals(1, imported.skipped)
        val added = imported.document.ordered.drop(1)
        assertEquals(listOf("new", "other"), added.map { it.pattern })
        assertTrue(added.none { it.id in setOf("x", "y", "z") })
        assertEquals(TextReplaceRule.NAME_LIMIT, added.first().name.length)
        assertEquals(TextReplaceRule.GROUP_LIMIT, added.first().group.length)
    }

    @Test
    fun `deletion records are bounded`() {
        var document = TextReplaceDocument()
        repeat(TextReplaceDocument.MAX_REMOVALS + 50) {
            document = document.copy(rules = listOf(rule("r$it").copy(updatedAt = 1))).remove("r$it", now = it.toLong())
        }
        assertEquals(TextReplaceDocument.MAX_REMOVALS, document.removed.size)
        assertNull(document.removed["r0"])
    }

    @Test
    fun `rules added on two devices both survive`() {
        val local = TextReplaceDocument(listOf(rule("a").copy(updatedAt = 10)))
        val other = TextReplaceDocument(listOf(rule("b").copy(updatedAt = 11)))
        assertEquals(
            setOf("a", "b"),
            local
                .merge(other)
                .rules
                .map { it.id }
                .toSet(),
        )
    }

    @Test
    fun `an older backup does not overwrite a newer edit`() {
        val local = TextReplaceDocument(listOf(rule("a", "new").copy(updatedAt = 20)))
        val old = TextReplaceDocument(listOf(rule("a", "old").copy(updatedAt = 10)))
        assertSame(local, local.merge(old))
    }

    @Test
    fun `a newer backup edit replaces an older local rule`() {
        val local = TextReplaceDocument(listOf(rule("a", "old").copy(updatedAt = 10)))
        val newer = TextReplaceDocument(listOf(rule("a", "new").copy(updatedAt = 20)))
        assertEquals("new", local.merge(newer).ruleById("a")!!.pattern)
    }

    @Test
    fun `a stale backup does not bring back a deleted rule`() {
        val local = TextReplaceDocument(removed = mapOf("a" to 30L))
        val stale = TextReplaceDocument(listOf(rule("a").copy(updatedAt = 20)))
        assertNull(local.merge(stale).ruleById("a"))
    }

    @Test
    fun `a deletion in a newer backup removes an older local rule`() {
        val local = TextReplaceDocument(listOf(rule("a").copy(updatedAt = 10)))
        val deleted = TextReplaceDocument(removed = mapOf("a" to 20L))
        val merged = local.merge(deleted)
        assertNull(merged.ruleById("a"))
        assertEquals(20L, merged.removed["a"])
    }

    @Test
    fun `a deletion older than a local edit is ignored`() {
        val local = TextReplaceDocument(listOf(rule("a").copy(updatedAt = 30)))
        val deleted = TextReplaceDocument(removed = mapOf("a" to 20L))
        assertNotNull(local.merge(deleted).ruleById("a"))
    }

    @Test
    fun `a rule with no timestamp is never removed by a merge`() {
        val local = TextReplaceDocument(listOf(rule("a")))
        val deleted = TextReplaceDocument(removed = mapOf("a" to 20L))
        assertNotNull(local.merge(deleted).ruleById("a"))
    }

    @Test
    fun `the newer title switch wins`() {
        val local = TextReplaceDocument(titles = mapOf("s|m" to TitleReplaceOverride(all = true, updatedAt = 10)))
        val newer = TextReplaceDocument(titles = mapOf("s|m" to TitleReplaceOverride(all = false, updatedAt = 20)))
        assertFalse(
            local
                .merge(newer)
                .titles
                .getValue("s|m")
                .all,
        )
        assertSame(local, local.merge(TextReplaceDocument(titles = mapOf("s|m" to TitleReplaceOverride(updatedAt = 5)))))
    }

    @Test
    fun `a merge of identical state changes nothing`() {
        val document = TextReplaceDocument(listOf(rule("a").copy(updatedAt = 10)), mapOf("b" to 5L))
        assertSame(document, document.merge(document))
    }
}
