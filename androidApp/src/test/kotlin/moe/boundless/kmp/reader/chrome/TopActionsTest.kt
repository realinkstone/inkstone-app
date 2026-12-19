package moe.boundless.kmp.reader.chrome

import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ReaderUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TopActionsTest {
    private fun ids(state: ReaderUiState): List<TopActionId> = TopActions.of(state).map { it.id }

    @Test
    fun `no actions before the reader is open`() {
        assertEquals(emptyList(), TopActions.of(ReaderUiState()))
        assertEquals(emptyList(), TopActions.of(ChromeFixtures.comic().copy(phase = ReaderPhase.Failed)))
        assertEquals(emptyList(), TopActions.of(ChromeFixtures.comic().copy(kind = null)))
    }

    @Test
    fun `a long strip offers comments the reading mode and the quick settings`() {
        val state = ChromeFixtures.comic(ComicReadingMode.LongStrip)
        assertEquals(listOf(TopActionId.Comments, TopActionId.ReadingMode, TopActionId.QuickSettings), ids(state))
    }

    @Test
    fun `a horizontal paged comic adds the direction toggle with its text`() {
        val ltr = TopActions.of(ChromeFixtures.comic(ComicReadingMode.PagedLtr))
        assertEquals(
            listOf(TopActionId.Comments, TopActionId.Direction, TopActionId.ReadingMode, TopActionId.QuickSettings),
            ltr.map { it.id },
        )
        assertEquals("LTR", ltr.first { it.id == TopActionId.Direction }.text)
        val rtl = TopActions.of(ChromeFixtures.comic(ComicReadingMode.PagedRtl))
        assertEquals("RTL", rtl.first { it.id == TopActionId.Direction }.text)
    }

    @Test
    fun `a vertical paged comic has no direction toggle`() {
        assertFalse(TopActionId.Direction in ids(ChromeFixtures.comic(ComicReadingMode.PagedVertical)))
    }

    @Test
    fun `the comic actions send the events of the design`() {
        val actions = TopActions.of(ChromeFixtures.comic(ComicReadingMode.PagedRtl)).associateBy { it.id }
        assertEquals(ReaderEvent.OpenComments, actions.getValue(TopActionId.Comments).event)
        assertEquals(ReaderEvent.ToggleReadingDirection, actions.getValue(TopActionId.Direction).event)
        assertEquals(ReaderEvent.CycleReadingMode, actions.getValue(TopActionId.ReadingMode).event)
        assertEquals(ReaderEvent.OpenQuickSettings, actions.getValue(TopActionId.QuickSettings).event)
    }

    @Test
    fun `the reading mode shows the picture of its layout`() {
        fun glyph(mode: ComicReadingMode) = TopActions.of(ChromeFixtures.comic(mode)).first { it.id == TopActionId.ReadingMode }.glyph
        assertEquals(ActionGlyph.ModeStrip, glyph(ComicReadingMode.LongStrip))
        assertEquals(ActionGlyph.ModeStrip, glyph(ComicReadingMode.LongStripWithGaps))
        assertEquals(ActionGlyph.ModePaged, glyph(ComicReadingMode.PagedLtr))
        assertEquals(ActionGlyph.ModePagedVertical, glyph(ComicReadingMode.PagedVertical))
    }

    @Test
    fun `a scrolling novel offers the type size the layout find marks comments and settings`() {
        assertEquals(
            listOf(
                TopActionId.FontSmaller,
                TopActionId.FontLarger,
                TopActionId.Layout,
                TopActionId.Find,
                TopActionId.Bookmark,
                TopActionId.Marks,
                TopActionId.Comments,
                TopActionId.QuickSettings,
            ),
            ids(ChromeFixtures.novel(NovelReadingMode.Scroll)),
        )
    }

    @Test
    fun `a paged novel adds the direction toggle after the layout`() {
        val actions = TopActions.of(ChromeFixtures.novel(NovelReadingMode.PagedRtl))
        val ids = actions.map { it.id }
        assertEquals(ids.indexOf(TopActionId.Layout) + 1, ids.indexOf(TopActionId.Direction))
        assertEquals("RTL", actions.first { it.id == TopActionId.Direction }.text)
        assertEquals("LTR", TopActions.of(ChromeFixtures.novel(NovelReadingMode.PagedLtr)).first { it.id == TopActionId.Direction }.text)
    }

    @Test
    fun `the novel actions send the events of the design`() {
        val actions = TopActions.of(ChromeFixtures.novel(NovelReadingMode.PagedLtr)).associateBy { it.id }
        assertEquals(ReaderEvent.StepFontSize(increase = false), actions.getValue(TopActionId.FontSmaller).event)
        assertEquals(ReaderEvent.StepFontSize(increase = true), actions.getValue(TopActionId.FontLarger).event)
        assertEquals(ReaderEvent.ToggleNovelLayout, actions.getValue(TopActionId.Layout).event)
        assertEquals(ReaderEvent.OpenFind, actions.getValue(TopActionId.Find).event)
        assertEquals(ReaderEvent.ToggleBookmark, actions.getValue(TopActionId.Bookmark).event)
        assertEquals(ReaderEvent.OpenMarks, actions.getValue(TopActionId.Marks).event)
        assertEquals(ReaderEvent.OpenComments, actions.getValue(TopActionId.Comments).event)
        assertEquals(ReaderEvent.OpenQuickSettings, actions.getValue(TopActionId.QuickSettings).event)
    }

    @Test
    fun `the layout shows the picture of the layout it is in`() {
        fun glyph(mode: NovelReadingMode) = TopActions.of(ChromeFixtures.novel(mode)).first { it.id == TopActionId.Layout }.glyph
        assertEquals(ActionGlyph.LayoutScroll, glyph(NovelReadingMode.Scroll))
        assertEquals(ActionGlyph.LayoutPaged, glyph(NovelReadingMode.PagedLtr))
    }

    @Test
    fun `only the direction toggle shows text instead of a picture`() {
        val all =
            TopActions.of(ChromeFixtures.novel(NovelReadingMode.PagedLtr)) + TopActions.of(ChromeFixtures.comic(ComicReadingMode.PagedLtr))
        all.forEach { action ->
            if (action.id == TopActionId.Direction) {
                assertNull(action.glyph)
                assertTrue(action.text != null)
            } else {
                assertNull(action.text)
                assertTrue(action.glyph != null)
            }
        }
    }

    @Test
    fun `every action has a string for a screen reader`() {
        TopActionId.entries.forEach { assertTrue(it.label() != 0) }
    }

    @Test
    fun `the incognito chip follows the title`() {
        assertTrue(ChromeVisibility.incognito(ChromeFixtures.comic(incognito = true)))
        assertFalse(ChromeVisibility.incognito(ChromeFixtures.comic()))
        assertFalse(ChromeVisibility.incognito(ReaderUiState()))
    }

    @Test
    fun `the top edge hides with the controls and while find takes its place`() {
        assertTrue(ChromeVisibility.topVisible(ChromeFixtures.comic()))
        assertFalse(ChromeVisibility.topVisible(ChromeFixtures.comic(chromeVisible = false)))
        val finding = ChromeFixtures.novel().copy(sheet = ReaderSheet.Find())
        assertFalse(ChromeVisibility.topVisible(finding))
    }

    @Test
    fun `the capsule shows only once the reader is open`() {
        assertFalse(ChromeVisibility.capsuleVisible(ReaderUiState()))
        assertTrue(ChromeVisibility.capsuleVisible(ChromeFixtures.comic()))
        assertTrue(ChromeVisibility.closeVisible(ReaderUiState()))
    }
}
