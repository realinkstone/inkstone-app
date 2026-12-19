package moe.boundless.core.model.reader.replace

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.AbstractLongTimeSource
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.DurationUnit

/** Ported from the Flutter `text_replace_engine_test.dart`. */
class TextReplaceEngineTest {
    private fun rule(
        id: String,
        pattern: String,
        replacement: String = "",
        isRegex: Boolean = true,
        content: Boolean = true,
        title: Boolean = false,
        enabled: Boolean = true,
        order: Int = 0,
        include: List<String> = emptyList(),
        exclude: List<String> = emptyList(),
    ) = TextReplaceRule(
        id = id,
        pattern = pattern,
        replacement = replacement,
        isRegex = isRegex,
        applyToContent = content,
        applyToTitle = title,
        enabled = enabled,
        order = order,
        includeSources = include,
        excludeSources = exclude,
    )

    private fun apply(
        text: String,
        rules: List<TextReplaceRule>,
        source: String = "src",
        manga: String = "m1",
        isTitle: Boolean = false,
        overrides: Map<String, TitleReplaceOverride> = emptyMap(),
    ): TextReplaceResult = TextReplaceEngine.apply(text, TextReplaceEngine.select(rules, source, manga, isTitle, overrides))

    @Test
    fun `a literal rule replaces every occurrence and ignores regex syntax`() {
        assertEquals("Z Z axb", apply("a.b a.b axb", listOf(rule("1", "a.b", "Z", isRegex = false))).text)
    }

    @Test
    fun `a regex rule matches by pattern`() {
        assertEquals("Z Z Z", apply("a.b a.b axb", listOf(rule("1", "a.b", "Z"))).text)
    }

    @Test
    fun `capture groups expand in the replacement`() {
        assertEquals("Start #12", apply("Chapter 12: Start", listOf(rule("1", """Chapter (\d+): (\w+)""", "\$2 #\$1"))).text)
    }

    @Test
    fun `a dollar escape and a missing group stay literal`() {
        assertEquals("\$1 \$5 x", apply("x", listOf(rule("1", "x", "\$\$1 \$5 \${0}"))).text)
    }

    @Test
    fun `a literal rule does not expand dollar signs`() {
        assertEquals("\$1", apply("x", listOf(rule("1", "x", "\$1", isRegex = false))).text)
    }

    @Test
    fun `caret and dollar match at line boundaries`() {
        assertEquals("keep\nkeep too\n", apply("keep\nVisit our site\nkeep too\n", listOf(rule("1", "^Visit our site\\n"))).text)
    }

    @Test
    fun `a rule that spans lines works on the whole text`() {
        assertEquals("a\n\nd", apply("a\n\nb\nc\n\nd", listOf(rule("1", "b\\nc\\n\\n"))).text)
    }

    @Test
    fun `rules run in order and not by list position`() {
        val rules = listOf(rule("b", "B", "C", order = 2), rule("a", "A", "B", order = 1))
        assertEquals("C", apply("A", rules).text)
        val reversed = listOf(rule("b", "B", "C", order = 1), rule("a", "A", "B", order = 2))
        assertEquals("B", apply("A", reversed).text)
    }

    @Test
    fun `a disabled rule does nothing`() {
        assertEquals("A", apply("A", listOf(rule("1", "A", "B", enabled = false))).text)
    }

    @Test
    fun `a failing rule is skipped`() {
        assertEquals("A", apply("A", listOf(rule("1", "A", "B").copy(failing = true))).text)
    }

    @Test
    fun `content and title flags pick what a rule touches`() {
        val rules = listOf(rule("c", "X", "content"), rule("t", "X", "title", content = false, title = true))
        assertEquals("content", apply("X", rules).text)
        assertEquals("title", apply("X", rules, isTitle = true).text)
    }

    @Test
    fun `included sources limit a rule`() {
        val rules = listOf(rule("1", "X", "Y", include = listOf("only")))
        assertEquals("Y", apply("X", rules, source = "only").text)
        assertEquals("X", apply("X", rules, source = "other").text)
    }

    @Test
    fun `excluded sources opt a rule out`() {
        val rules = listOf(rule("1", "X", "Y", exclude = listOf("skip")))
        assertEquals("X", apply("X", rules, source = "skip").text)
        assertEquals("Y", apply("X", rules, source = "other").text)
    }

    @Test
    fun `a title with every rule off is left alone`() {
        val rules = listOf(rule("1", "X", "Y"))
        val overrides = mapOf(titleReplaceKey("src", "m1") to TitleReplaceOverride(all = true))
        assertEquals("X", apply("X", rules, overrides = overrides).text)
        assertEquals("Y", apply("X", rules, manga = "other", overrides = overrides).text)
    }

    @Test
    fun `a title can switch off single rules`() {
        val rules = listOf(rule("1", "X", "Y", order = 0), rule("2", "Y", "Z", order = 1))
        val overrides = mapOf(titleReplaceKey("src", "m1") to TitleReplaceOverride(disabledRuleIds = setOf("2")))
        assertEquals("Y", apply("X", rules, overrides = overrides).text)
        assertEquals("Z", apply("X", rules).text)
    }

    @Test
    fun `an invalid regex never throws and is reported`() {
        val out = apply("text", listOf(rule("bad", "(unclosed"), rule("ok", "text", "done")))
        assertEquals("done", out.text)
        assertEquals(listOf("bad"), out.invalidRuleIds)
    }

    @Test
    fun `a pattern that matches empty text is reported and not run`() {
        val out = apply("abc", listOf(rule("empty", "x*", "-")))
        assertEquals("abc", out.text)
        assertEquals(listOf("empty"), out.invalidRuleIds)
    }

    @Test
    fun `validation explains what cannot be saved`() {
        assertNotNull(TextReplaceEngine.validate("", isRegex = true))
        assertNotNull(TextReplaceEngine.validate("(x", isRegex = true))
        assertNotNull(TextReplaceEngine.validate("x*", isRegex = true))
        assertNotNull(TextReplaceEngine.validate("a".repeat(TextReplaceRule.PATTERN_LIMIT + 1), isRegex = false))
        assertNotNull(TextReplaceEngine.validate("x", isRegex = false, replacement = "r".repeat(TextReplaceRule.REPLACEMENT_LIMIT + 1)))
        assertNull(TextReplaceEngine.validate("(x", isRegex = false))
        assertNull(TextReplaceEngine.validate("a(b)c", isRegex = true))
    }

    // Stands still until it is started, then moves a millisecond each time it is read.
    private class LookClock : AbstractLongTimeSource(DurationUnit.MILLISECONDS) {
        var running = false
        private var now = 0L

        override fun read(): Long {
            if (running) now++
            return now
        }
    }

    @Test
    fun `a pattern that runs past the budget returns the original and is named`() {
        // The engine looks at the clock every 1,024 characters a pattern reads. This clock moves a millisecond per look once the
        // second rule starts, so its 50 milliseconds are gone after about 51,000 characters, and every regex engine reads at least
        // the whole text for a*b. A real clock cannot test this: the JVM tries every start (quadratic), but Kotlin/Native looks for
        // the b first and is done in one pass, so nothing ran out there and the test failed on every Apple runner.
        val text = "a".repeat(200_000)
        val clock = LookClock()
        val rules = listOf(rule("fine", "zzz", "y"), rule("slow", "a*b"))
        val result = TextReplaceEngine.apply(text, rules, 50.milliseconds, clock) { index -> clock.running = index == 1 }
        // A runner reports a failed assertion without its values unless the message carries them.
        val seen = "timed out ${result.timedOutRuleIds}, invalid ${result.invalidRuleIds}"
        assertTrue(result.text == text, "the text changed: $seen")
        assertContentEquals(listOf("slow"), result.timedOutRuleIds, seen)
    }

    @Test
    fun `a rule that finishes inside the budget changes the text and nothing is named`() {
        val clock = LookClock()
        val rules = listOf(rule("fine", "a+", "b"))
        val result = TextReplaceEngine.apply("aaa a", rules, 50.milliseconds, clock) { clock.running = true }
        assertEquals("b b", result.text)
        assertEquals(emptyList(), result.timedOutRuleIds)
    }

    @Test
    fun `a pass of ordinary rules gives the same result in a budgeted pass`() {
        val rules = listOf(rule("1", """Chapter (\d+)""", "Ch. \$1"), rule("2", "ad", "", isRegex = false))
        val result = TextReplaceEngine.apply("Chapter 3 ad end", rules)
        assertEquals("Ch. 3  end", result.text)
        assertEquals(emptyList(), result.timedOutRuleIds)
    }

    @Test
    fun `nothing selected returns the text`() {
        assertEquals("x", apply("x", listOf(rule("1", "x", enabled = false))).text)
    }

    @Test
    fun `a replacement can use a group by a longer number`() {
        assertEquals("b-a", apply("ab", listOf(rule("1", "(a)(b)", "\${2}-\${1}"))).text)
    }

    @Test
    fun `a zero width pattern still replaces where it matches`() {
        assertEquals("a|b", apply("ab", listOf(rule("1", "(?<=a)(?=b)", "|"))).text)
    }
}
