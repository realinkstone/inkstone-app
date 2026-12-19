package moe.boundless.data.comments

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpoilerRulesTest {
    private val thread =
        listOf(
            comment("early", chapter = 3.0),
            comment("early-reply", parentId = "early", chapter = 20.0),
            comment("now", chapter = 10.0),
            comment("late", chapter = 25.0),
            comment("late-reply", parentId = "late"),
            comment("whole-title"),
        )

    private fun compute(
        mode: VisibilityMode,
        progress: Double,
        open: Double? = null,
        protection: Boolean = true,
    ) = SpoilerRules.compute(thread, mode, progress, open, protection)

    @Test
    fun `this chapter needs an open chapter and otherwise shows all`() {
        assertEquals(VisibilityMode.All, SpoilerRules.effectiveMode(VisibilityMode.ThisChapter, openChapter = null))
        assertEquals(VisibilityMode.ThisChapter, SpoilerRules.effectiveMode(VisibilityMode.ThisChapter, openChapter = 4.0))
        assertEquals(
            listOf(VisibilityMode.UpToProgress, VisibilityMode.All),
            SpoilerRules.availableModes(openChapter = null),
        )
        assertEquals(VisibilityMode.ThisChapter, SpoilerRules.availableModes(openChapter = 4.0).first())
    }

    @Test
    fun `this chapter shows only the roots of that chapter and their replies follow`() {
        val result = compute(VisibilityMode.ThisChapter, progress = 10.0, open = 3.0)

        assertEquals(listOf("early", "early-reply"), result.filter(thread).map { it.id })
    }

    @Test
    fun `up to progress hides what is past the progress and keeps unnumbered comments`() {
        val result = compute(VisibilityMode.UpToProgress, progress = 10.0)

        assertEquals(listOf("early", "early-reply", "now", "whole-title"), result.filter(thread).map { it.id })
        assertEquals(2, result.hiddenCount)
    }

    @Test
    fun `all shows everything and blurs what is past the progress replies under a blurred root too`() {
        val result = compute(VisibilityMode.All, progress = 10.0)

        assertEquals(thread.map { it.id }, result.filter(thread).map { it.id })
        assertFalse(result.of("early").blurred)
        assertTrue(result.of("early-reply").blurred)
        assertEquals("Ch. 20", result.of("early-reply").blurChapterLabel)
        assertTrue(result.of("late").blurred)
        assertTrue(result.of("late-reply").blurred)
        assertEquals("Ch. 25", result.of("late-reply").blurChapterLabel)
        assertFalse(result.of("whole-title").blurred)
    }

    @Test
    fun `switching protection off blurs nothing`() {
        val result = compute(VisibilityMode.All, progress = 0.0, protection = false)

        assertTrue(thread.none { result.of(it.id).blurred })
    }

    @Test
    fun `a deleted comment past the progress is not blurred it is not counted`() {
        val gone = listOf(comment("late", chapter = 25.0, status = "deleted"))

        val result = SpoilerRules.compute(gone, VisibilityMode.All, progress = 1.0, openChapter = null)

        assertFalse(result.of("late").blurred)
        assertEquals(0, result.visibleCount)
    }

    @Test
    fun `no progress is said so and a comment past it names its chapter`() {
        assertTrue(SpoilerRules.hasNoProgress(0.0))
        assertFalse(SpoilerRules.hasNoProgress(1.0))
        assertEquals("Ch. 12", SpoilerRules.spoilerChapter(comment("a", chapter = 12.0), progress = 11.0))
        assertNull(SpoilerRules.spoilerChapter(comment("a", chapter = 12.0), progress = 12.0))
        assertNull(SpoilerRules.spoilerChapter(comment("a"), progress = 0.0))
    }

    @Test
    fun `stored mode names round trip and an unknown one is all`() {
        assertEquals(VisibilityMode.UpToProgress, VisibilityMode.parse("upToProgress"))
        assertEquals(VisibilityMode.All, VisibilityMode.parse("nonsense"))
        assertEquals(VisibilityMode.All, VisibilityMode.parse(null))
    }
}
