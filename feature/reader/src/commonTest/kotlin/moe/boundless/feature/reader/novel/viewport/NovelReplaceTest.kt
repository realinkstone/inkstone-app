package moe.boundless.feature.reader.novel.viewport

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.reader.replace.TextReplaceDocument
import moe.boundless.core.model.reader.replace.TextReplaceRule
import moe.boundless.core.preferences.reader.TextReplaceRules
import moe.boundless.core.preferences.reader.TextReplaceRunner
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderFixture
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.replace.ReaderReplace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The text replacement rules in the novel reader: as the text loads, and while the chapter is open. */
class NovelReplaceTest {
    private class FakeRules(
        initial: TextReplaceDocument = TextReplaceDocument(),
    ) : TextReplaceRules {
        private val state = MutableStateFlow(initial)
        override val document: Flow<TextReplaceDocument> = state

        override suspend fun update(change: (TextReplaceDocument) -> TextReplaceDocument) {
            state.value = change(state.value)
        }

        fun set(change: (TextReplaceDocument) -> TextReplaceDocument) {
            state.value = change(state.value)
        }
    }

    private fun rule(
        id: String,
        pattern: String,
        replacement: String = "",
        title: Boolean = false,
        content: Boolean = true,
        include: List<String> = emptyList(),
    ) = TextReplaceRule(
        id = id,
        pattern = pattern,
        replacement = replacement,
        applyToTitle = title,
        applyToContent = content,
        includeSources = include,
    )

    private fun documentOf(vararg rules: TextReplaceRule): TextReplaceDocument =
        rules.fold(TextReplaceDocument()) { document, rule -> checkNotNull(document.add(rule, now = 1)) }

    private fun ReaderFixture.install(rules: FakeRules) {
        val runner = TextReplaceRunner(rules, TestDispatcherProvider(dispatcher), clock)
        replace = ReaderReplace(rules, runner, clock)
    }

    @Test
    fun `no rules leave the paragraphs as the source wrote them`() {
        val rules = FakeRules()
        runNovelTest(configure = { install(rules) }) {
            start()

            assertEquals(storyParagraphs(), paragraphs)
            assertEquals(false, state.replace.rules.isNotEmpty())
            assertTrue(state.replace.available)
        }
    }

    @Test
    fun `a rule is applied to the text as the chapter loads`() {
        val rules = FakeRules(documentOf(rule("1", "word3", "TERM")))
        runNovelTest(configure = { install(rules) }) {
            start()

            assertEquals(storyParagraphs().map { it.replace("word3", "TERM") }, paragraphs)
        }
    }

    @Test
    fun `a rule sees the line breaks the source wrote`() {
        val rules = FakeRules(documentOf(rule("1", "^Visit sketchy\\.example\\n")))
        runNovelTest(paragraphs = listOf("Intro\nVisit sketchy.example\nmore", "Second"), configure = { install(rules) }) {
            start()

            assertEquals(listOf("Intro more", "Second"), paragraphs)
        }
    }

    @Test
    fun `the next chapter is processed too`() {
        val rules = FakeRules(documentOf(rule("1", "word3", "TERM")))
        runNovelTest(configure = { install(rules) }) {
            start()
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals("c3", chapterId)
            assertEquals(storyParagraphs().map { it.replace("word3", "TERM") }, paragraphs)
        }
    }

    @Test
    fun `a chapter the rules leave nothing of reads as empty`() {
        val rules = FakeRules(documentOf(rule("1", "[\\s\\S]+")))
        runNovelTest(configure = { install(rules) }) {
            start()

            assertIs<ReaderBody.Empty>(state.body)
        }
    }

    @Test
    fun `a rule added while reading lays the chapter out again at the same place`() {
        val rules = FakeRules()
        runNovelTest(configure = { install(rules) }) {
            start()
            scrolled(fraction = 0.5)

            rules.set { checkNotNull(it.add(rule("1", "word3", "TERM"), now = 5)) }
            settle()

            assertEquals(storyParagraphs().map { it.replace("word3", "TERM") }, paragraphs)
            val landing = assertNotNull(text.landing)
            assertEquals(0.5, landing.fraction!!, 0.001)
            assertEquals(chapterId, landing.chapterId)
        }
    }

    @Test
    fun `switching the rules off for the title reads it as the source wrote it`() {
        val rules = FakeRules(documentOf(rule("1", "word3", "TERM")))
        runNovelTest(configure = { install(rules) }) {
            start()
            scrolled(fraction = 0.2)

            send(ReaderEvent.SetReplaceAll(on = false))
            settle()

            assertEquals(storyParagraphs(), paragraphs)
            assertTrue(state.replace.allOff)

            send(ReaderEvent.SetReplaceAll(on = true))
            settle()

            assertEquals(storyParagraphs().map { it.replace("word3", "TERM") }, paragraphs)
        }
    }

    @Test
    fun `one rule switched off for the title keeps the others`() {
        val rules = FakeRules(documentOf(rule("a", "word3", "THREE"), rule("b", "word4", "FOUR")))
        runNovelTest(configure = { install(rules) }) {
            start()

            send(ReaderEvent.SetReplaceRule("a", on = false))
            settle()

            assertEquals(storyParagraphs().map { it.replace("word4", "FOUR") }, paragraphs)
            assertEquals(listOf(false, true), state.replace.rules.map { it.on })
        }
    }

    @Test
    fun `the sheet lists the rules that apply to the source of the title`() {
        val rules =
            FakeRules(documentOf(rule("mine", "x", "y", include = listOf(SRC)), rule("other", "x", "y", include = listOf("elsewhere"))))
        runNovelTest(configure = { install(rules) }) {
            start()

            assertEquals(listOf("mine"), state.replace.rules.map { it.id })
        }
    }

    @Test
    fun `a rule for names changes the name the reader shows`() {
        val rules = FakeRules(documentOf(rule("1", "Chapter", "Ch.", title = true, content = false)))
        runNovelTest(configure = { install(rules) }) {
            start()

            assertEquals("Ch. 2", state.chapter?.label)
            assertEquals(storyParagraphs(), paragraphs)

            rules.set { it.setEnabled("1", false, now = 9) }
            settle()

            assertEquals("Chapter 2", state.chapter?.label)
        }
    }

    @Test
    fun `Manage Rules asks for the Text Replacement page`() {
        runNovelTest(configure = { install(FakeRules()) }) {
            start()

            send(ReaderEvent.OpenTextReplace)

            assertEquals(ReaderDestination.TextReplace, state.navRequest?.destination)
        }
    }

    @Test
    fun `a graph without the rules reads the text as it is`() {
        runNovelTest {
            start()

            assertEquals(storyParagraphs(), paragraphs)
            assertEquals(false, state.replace.available)
        }
    }
}
