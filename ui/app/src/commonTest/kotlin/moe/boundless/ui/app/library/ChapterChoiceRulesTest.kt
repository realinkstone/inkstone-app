package moe.boundless.ui.app.library

import moe.boundless.core.model.library.ChapterChoice
import moe.boundless.core.model.library.ChapterChoices
import kotlin.test.Test
import kotlin.test.assertEquals

class ChapterChoiceRulesTest {
    private fun choices(
        count: Int,
        highlight: String?,
    ) = ChapterChoices(
        seriesTitle = "Series",
        savedLabel = "Ch. 5",
        ambiguous = false,
        choices = List(count) { ChapterChoice("c$it", "Episode $it") },
        highlightChapterId = highlight,
    )

    @Test
    fun `the list opens at the top with no closest match`() {
        assertEquals(0, ChapterChoiceRules.firstVisibleIndex(choices(40, highlight = null)))
    }

    @Test
    fun `the list opens a little above the closest match`() {
        assertEquals(18, ChapterChoiceRules.firstVisibleIndex(choices(40, highlight = "c20")))
    }

    @Test
    fun `a match near the top opens at the top`() {
        assertEquals(0, ChapterChoiceRules.firstVisibleIndex(choices(40, highlight = "c1")))
    }

    @Test
    fun `a match that is not in the list opens at the top`() {
        assertEquals(0, ChapterChoiceRules.firstVisibleIndex(choices(40, highlight = "missing")))
    }

    @Test
    fun `two chapters with the same id get different keys`() {
        assertEquals(false, ChapterChoiceRules.itemKey(0, "dup") == ChapterChoiceRules.itemKey(1, "dup"))
    }
}
