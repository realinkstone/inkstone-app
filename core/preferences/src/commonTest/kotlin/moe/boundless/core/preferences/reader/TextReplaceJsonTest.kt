package moe.boundless.core.preferences.reader

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import moe.boundless.core.model.reader.replace.TextReplaceDocument
import moe.boundless.core.model.reader.replace.TextReplaceRule
import moe.boundless.core.model.reader.replace.TitleReplaceOverride
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ported from the Flutter store and rule JSON tests. */
class TextReplaceJsonTest {
    private fun parse(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    @Test
    fun `a rule missing the optional keys loads with defaults`() {
        val rule = TextReplaceJson.decode(parse("""{"rules":[{"id":"a","pattern":"p"}]}""")).rules.single()
        assertTrue(rule.isRegex)
        assertTrue(rule.applyToContent)
        assertEquals(false, rule.applyToTitle)
        assertTrue(rule.enabled)
        assertEquals(false, rule.failing)
        assertEquals(emptyList(), rule.includeSources)
        assertEquals(0L, rule.updatedAt)
    }

    @Test
    fun `a rule without an id or a pattern is dropped and ids stay unique`() {
        val document =
            TextReplaceJson.decode(
                parse("""{"rules":[{"pattern":"p"},{"id":"a"},"nope",{"id":"b","pattern":"x"},{"id":"b","pattern":"y"}]}"""),
            )
        assertEquals(listOf("b"), document.rules.map { it.id })
        assertEquals("x", document.rules.single().pattern)
    }

    @Test
    fun `rules and title switches survive a round trip`() {
        val document =
            TextReplaceDocument(
                rules =
                    listOf(
                        TextReplaceRule(
                            id = "a",
                            pattern = "p",
                            replacement = "r",
                            name = "N",
                            group = "G",
                            isRegex = false,
                            applyToTitle = true,
                            enabled = false,
                            order = 3,
                            includeSources = listOf("x"),
                            excludeSources = listOf("y"),
                            failing = true,
                            updatedAt = 1_766_000_000_000,
                        ),
                    ),
                removed = mapOf("gone" to 5L),
                titles = mapOf("s|m" to TitleReplaceOverride(all = true, disabledRuleIds = setOf("a", "b"), updatedAt = 9)),
            )
        assertEquals(document, TextReplaceJson.decode(TextReplaceJson.encodeText(document)))
    }

    @Test
    fun `the Flutter shape is kept`() {
        val encoded =
            TextReplaceJson.encode(
                TextReplaceDocument(
                    listOf(TextReplaceRule("a", "p", updatedAt = 4)),
                    titles =
                        mapOf("s|m" to TitleReplaceOverride(all = true)),
                ),
            )
        assertEquals(setOf("rules", "titleOff"), encoded.keys)
        assertEquals(
            true,
            encoded
                .getValue("titleOff")
                .jsonObject
                .getValue("s|m")
                .jsonObject
                .containsKey("disabledRuleIds"),
        )
    }

    @Test
    fun `unknown keys and bad entries are ignored and a corrupt top level reads as empty`() {
        val document =
            TextReplaceJson.decode(
                """{"rules":[{"id":"a","pattern":"p","extra":1}],"removed":{"x":"nope","y":3},"titleOff":{"k":5,"s|m":{"all":true}},"more":[1]}""",
            )
        assertEquals(1, document.rules.size)
        assertEquals(mapOf("y" to 3L), document.removed)
        assertEquals(setOf("s|m"), document.titles.keys)
        assertEquals(TextReplaceDocument(), TextReplaceJson.decode("[1,2]"))
        assertEquals(TextReplaceDocument(), TextReplaceJson.decode("not json"))
        assertEquals(TextReplaceDocument(), TextReplaceJson.decode(null as String?))
    }

    @Test
    fun `an export imports back and refuses what is not an export`() {
        val document = TextReplaceDocument(listOf(TextReplaceRule("a", "p", "r", order = 1), TextReplaceRule("b", "q", order = 0)))
        val parsed = assertNotNull(TextReplaceJson.parseExport(TextReplaceJson.export(document)))
        assertEquals(listOf("b", "a"), parsed.rules.map { it.id })
        assertEquals(0, parsed.rejected)
        assertNull(TextReplaceJson.parseExport("""{"format":"other","rules":[]}"""))
        assertNull(TextReplaceJson.parseExport("[]"))
        assertNull(TextReplaceJson.parseExport("x".repeat(TextReplaceJson.MAX_IMPORT_BYTES + 1)))
    }

    @Test
    fun `rules that fail validation are counted and left out of an import`() {
        val file =
            """{"format":"boundless-text-replace-rules","version":1,"rules":[""" +
                """{"id":"ok","pattern":"x"},{"id":"bad","pattern":"(x"},{"id":"empty","pattern":"x*"},{"pattern":"noid"}]}"""
        val parsed = assertNotNull(TextReplaceJson.parseExport(file))
        assertEquals(listOf("ok"), parsed.rules.map { it.id })
        assertEquals(3, parsed.rejected)
    }
}
