package moe.boundless.data.library.backup.library

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.libraryKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The verdict a record of the file gets, without a database. */
class TitleRulesTest {
    private val remap = mapOf("f1" to "one", "f2" to "two")

    private fun rules(
        saved: MutableSet<String> = mutableSetOf(),
        shelvesOf: (SeriesRef) -> Set<String> = { emptySet() },
    ) = TitleRules(remap, saved, shelvesOf)

    @Test
    fun `a missing title is added with its shelves remapped`() {
        val verdict = rules().judge(entry("a", shelves = setOf("f1", "unknown")))

        assertEquals(TitleVerdict.Add(setOf("one")), verdict)
    }

    @Test
    fun `a title that is here gains the shelves it lacks`() {
        val rules = rules(mutableSetOf("ext:a")) { setOf("one") }

        assertEquals(TitleVerdict.Gain(setOf("two")), rules.judge(entry("a", shelves = setOf("f1", "f2"))))
    }

    @Test
    fun `a title that is here and lacks nothing is kept`() {
        val rules = rules(mutableSetOf("ext:a")) { setOf("one", "two") }

        assertEquals(TitleVerdict.Keep, rules.judge(entry("a", shelves = setOf("f1"))))
        assertEquals(TitleVerdict.Keep, rules.judge(entry("a")))
    }

    @Test
    fun `a title with no id is unreadable and is not claimed`() {
        val saved = mutableSetOf<String>()

        assertEquals(TitleVerdict.Unreadable, rules(saved).judge(entry("")))
        assertEquals(TitleVerdict.Unreadable, rules(saved).judge(entry("a", source = "")))
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `judging a title claims it so the next one with its key is present`() {
        val saved = mutableSetOf<String>()
        val rules = rules(saved)

        assertEquals(TitleVerdict.Add(emptySet()), rules.judge(entry("a")))
        assertEquals(setOf(libraryKey(SeriesRef("ext", "a"))), saved)
        assertEquals(TitleVerdict.Keep, rules.judge(entry("a")))
    }
}
