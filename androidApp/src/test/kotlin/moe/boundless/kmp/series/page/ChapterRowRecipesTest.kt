package moe.boundless.kmp.series.page

import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.ResumeAction
import moe.boundless.kmp.R
import kotlin.test.Test
import kotlin.test.assertEquals

/** The chapter row of the Flutter series screen (`_ChapterRow`) and the slot of the Continue button. */
class ChapterRowRecipesTest {
    @Test
    fun `a Normal row is a card padded 12 and 12 by 9 when compact`() {
        assertEquals(listOf(12, 12, 12, 12), ChapterRowRecipes.paddingDp(liquidGlass = false, compact = false))
        assertEquals(listOf(12, 9, 12, 9), ChapterRowRecipes.paddingDp(liquidGlass = false, compact = true))
    }

    @Test
    fun `a Liquid Glass row is padded 16 13 10 13`() {
        assertEquals(listOf(16, 13, 10, 13), ChapterRowRecipes.paddingDp(liquidGlass = true, compact = false))
        assertEquals(listOf(16, 10, 10, 10), ChapterRowRecipes.paddingDp(liquidGlass = true, compact = true))
    }

    @Test
    fun `a read row dims its content to 55 percent`() {
        assertEquals(0.55f, ChapterRowRecipes.contentAlpha(isRead = true, isResume = false))
        assertEquals(1f, ChapterRowRecipes.contentAlpha(isRead = false, isResume = false))
    }

    @Test
    fun `the row Continue opens is never dimmed`() {
        assertEquals(1f, ChapterRowRecipes.contentAlpha(isRead = true, isResume = true))
    }

    @Test
    fun `the number takes a 36 box in Normal and a 52 numeral in Liquid Glass that shrinks past four characters`() {
        assertEquals(36, ChapterRowRecipes.NUMBER_BOX_DP)
        assertEquals(52, ChapterRowRecipes.NUMERAL_WIDTH_DP)
        assertEquals(12f, ChapterRowRecipes.numberSp(liquidGlass = false, characters = 6))
        assertEquals(21f, ChapterRowRecipes.numberSp(liquidGlass = true, characters = 4))
        assertEquals(15f, ChapterRowRecipes.numberSp(liquidGlass = true, characters = 5))
    }

    @Test
    fun `the row numbers`() {
        assertEquals(8, ChapterRowRecipes.ROW_GAP_DP)
        assertEquals(16, ChapterRowRecipes.ICON_DP)
        assertEquals(1.5f, ChapterRowRecipes.RESUME_RIM_DP)
        assertEquals(17f, HeaderRecipes.TITLE_SP)
    }

    @Test
    fun `the button says Start reading before the reader has begun`() {
        val copy = ResumeAction("c1", "Chapter 1", isContinue = false).buttonCopy()
        assertEquals(R.string.series_start_title, copy.titleRes)
        assertEquals(null, copy.percent)
        assertEquals("Chapter 1", copy.subtitle)
    }

    @Test
    fun `the button says Continue after it`() {
        val copy = ResumeAction("c5", "Chapter 5", isContinue = true).buttonCopy()
        assertEquals(R.string.series_continue_title, copy.titleRes)
        assertEquals(null, copy.percent)
    }

    @Test
    fun `the button quotes the saved percent when the reader stopped partway`() {
        val copy = ResumeAction("c5", "Chapter 5", isContinue = true, progressFraction = 0.45).buttonCopy()
        assertEquals(R.string.series_continue_title_percent, copy.titleRes)
        assertEquals(45, copy.percent)
        assertEquals("Chapter 5", copy.subtitle)
    }

    @Test
    fun `the slot holds the button when there is a chapter to open`() {
        val resume = ResumeAction("c5", "Chapter 5", isContinue = true)
        assertEquals(ResumeSlot.Ready(resume), resumeSlot(resume, ChapterListState()))
    }

    @Test
    fun `the slot waits while the first chapters load`() {
        assertEquals(ResumeSlot.Loading, resumeSlot(null, ChapterListState(isLoading = true)))
    }

    @Test
    fun `the slot is empty for a title with no chapters`() {
        assertEquals(ResumeSlot.None, resumeSlot(null, ChapterListState(total = 0)))
    }

    @Test
    fun `a refresh over held rows does not bring the waiting button back`() {
        val rows = listOf(previewRow("1"))
        assertEquals(ResumeSlot.None, resumeSlot(null, ChapterListState(rows = rows, total = 1, isLoading = true)))
    }

    @Test
    fun `the details have two items when the slot holds something`() {
        assertEquals(1, infoItemCount(ResumeSlot.None))
        assertEquals(2, infoItemCount(ResumeSlot.Loading))
        assertEquals(2, infoItemCount(ResumeSlot.Ready(ResumeAction("c1", "Chapter 1", isContinue = false))))
    }

    @Test
    fun `the slot count agrees with the count by resume action`() {
        val resume = ResumeAction("c1", "Chapter 1", isContinue = false)
        assertEquals(infoItemCount(resume), infoItemCount(resumeSlot(resume, ChapterListState())))
        assertEquals(infoItemCount(null), infoItemCount(resumeSlot(null, ChapterListState())))
    }
}
