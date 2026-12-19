package moe.boundless.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class SourceChapterTest {
    private fun chapter(name: String) =
        SourceChapter(id = "c", name = name, number = 0.0, timeEpochMillis = null, scanlator = null, volume = null)

    @Test
    fun `a blank chapter name reads as its place in order`() {
        assertEquals("Chapter 1", chapter("  ").labelAt(0))
    }

    @Test
    fun `a named chapter keeps its name`() {
        assertEquals("Prologue", chapter("Prologue").labelAt(4))
    }
}
