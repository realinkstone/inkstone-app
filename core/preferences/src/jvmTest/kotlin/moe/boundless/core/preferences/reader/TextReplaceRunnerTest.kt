package moe.boundless.core.preferences.reader

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.DefaultDispatcherProvider
import moe.boundless.core.model.reader.replace.TextReplaceRule
import moe.boundless.core.preferences.MemoryPreferencesStore
import moe.boundless.core.preferences.backup.RetainedBlobs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock

class TextReplaceRunnerTest {
    private val rules = DataStoreTextReplaceRules(MemoryPreferencesStore(), RetainedBlobs.inMemory())
    private val runner = TextReplaceRunner(rules, DefaultDispatcherProvider, Clock.System)

    private fun add(rule: TextReplaceRule) = runBlocking { rules.update { it.add(rule, now = 1)!! } }

    @Test
    fun `no rules leave the text alone`() =
        runBlocking {
            assertEquals("same", runner.content("same", "src", "m"))
        }

    @Test
    fun `a regex and a plain rule both run`() =
        runBlocking {
            add(TextReplaceRule("1", """Chapter (\d+)""", "Ch. $1"))
            add(TextReplaceRule("2", " ad", "", isRegex = false))

            assertEquals("Ch. 3 end", runner.content("Chapter 3 ad end", "src", "m"))
        }

    @Test
    fun `a title only sees the rules that apply to titles`() =
        runBlocking {
            add(TextReplaceRule("1", "X", "content"))
            add(TextReplaceRule("2", "X", "title", applyToContent = false, applyToTitle = true))

            assertEquals("content", runner.content("X", "src", "m"))
            assertEquals("title", runner.title("X", "src", "m"))
        }

    @Test
    fun `a title the rules would blank keeps its name`() =
        runBlocking {
            add(TextReplaceRule("1", "Chapter", "", applyToContent = false, applyToTitle = true))

            assertEquals("Chapter", runner.title("Chapter", "src", "m"))
        }

    @Test
    fun `a pattern that runs too long leaves the text and is flagged to be skipped`() =
        runBlocking {
            val text = "a".repeat(400_000)
            add(TextReplaceRule("slow", "a*b"))

            assertEquals(text, runner.content(text, "src", "m"))

            assertTrue(
                rules.document
                    .first()
                    .ruleById("slow")!!
                    .failing,
            )
            assertEquals(text, runner.content(text, "src", "m"))
        }

    @Test
    fun `the editor preview shows one rule on a sample`() =
        runBlocking {
            val result = runner.preview("Visit sketchy.example now", TextReplaceRule("p", "sketchy\\.example", "[site]"))

            assertEquals("Visit [site] now", result.text)
        }
}
