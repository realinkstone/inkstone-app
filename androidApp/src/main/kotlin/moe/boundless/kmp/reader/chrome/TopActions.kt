package moe.boundless.kmp.reader.chrome

import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.ReaderKind

/** The controls of the capsule. [part] is the end of the tag. */
internal enum class TopActionId(
    val part: String,
) {
    Comments("comments"),
    Direction("direction"),
    ReadingMode("reading_mode"),
    QuickSettings("quick_settings"),
    FontSmaller("font_smaller"),
    FontLarger("font_larger"),
    Layout("layout"),
    Find("find"),
    Bookmark("bookmark"),
    Marks("marks"),
    Translate("translate"),
    ReadAloud("read_aloud"),
}

/** The picture of a capsule action; the layout and the mode show the one they would switch away from. */
internal enum class ActionGlyph {
    Comments,
    ModeStrip,
    ModePaged,
    ModePagedVertical,
    QuickSettings,
    FontSmaller,
    FontLarger,
    LayoutScroll,
    LayoutPaged,
    Find,
    Bookmark,
    Marks,
    Translate,
    ReadAloud,
}

/**
 * One control of the capsule: what it sends, the picture it wears and, for the direction toggle, the text `LTR` or `RTL` it shows
 * instead of a picture.
 */
internal data class TopAction(
    val id: TopActionId,
    val event: ReaderEvent,
    val glyph: ActionGlyph? = null,
    val text: String? = null,
)

/** The capsule of section 5.2, decided from the state: which controls, in which order. */
internal object TopActions {
    /** The controls for the open reader, or none before it is open (the close button is not one of them). */
    fun of(state: ReaderUiState): List<TopAction> {
        if (state.phase != ReaderPhase.Ready) return emptyList()
        return when (state.kind) {
            ReaderKind.Comic -> comic(state)
            ReaderKind.Novel -> novel(state)
            null -> emptyList()
        }
    }

    private fun comic(state: ReaderUiState): List<TopAction> {
        val mode = state.comicSettings.readingMode
        return buildList {
            add(TopAction(TopActionId.Comments, ReaderEvent.OpenComments, ActionGlyph.Comments))
            if (mode.isHorizontalPaged) add(direction(rtl = mode == ComicReadingMode.PagedRtl))
            val glyph =
                when {
                    mode.isLongStrip -> ActionGlyph.ModeStrip
                    mode == ComicReadingMode.PagedVertical -> ActionGlyph.ModePagedVertical
                    else -> ActionGlyph.ModePaged
                }
            add(TopAction(TopActionId.ReadingMode, ReaderEvent.CycleReadingMode, glyph))
            if (state.translation.available) {
                add(
                    TopAction(
                        TopActionId.Translate,
                        ReaderEvent.SetChapterTranslation(!state.translation.chapterOn),
                        ActionGlyph.Translate,
                    ),
                )
            }
            add(TopAction(TopActionId.QuickSettings, ReaderEvent.OpenQuickSettings, ActionGlyph.QuickSettings))
        }
    }

    private fun novel(state: ReaderUiState): List<TopAction> {
        val mode = state.novelSettings.readingMode
        return buildList {
            if (state.translation.available) {
                val event = if (state.translation.novel.on) ReaderEvent.OpenNovelTranslation else ReaderEvent.SetNovelTranslation(true)
                add(TopAction(TopActionId.Translate, event, ActionGlyph.Translate))
            }
            if (state.listen.available) add(TopAction(TopActionId.ReadAloud, ReaderEvent.ToggleReadAloud, ActionGlyph.ReadAloud))
            add(TopAction(TopActionId.FontSmaller, ReaderEvent.StepFontSize(increase = false), ActionGlyph.FontSmaller))
            add(TopAction(TopActionId.FontLarger, ReaderEvent.StepFontSize(increase = true), ActionGlyph.FontLarger))
            add(
                TopAction(
                    TopActionId.Layout,
                    ReaderEvent.ToggleNovelLayout,
                    if (mode.isPaged) ActionGlyph.LayoutPaged else ActionGlyph.LayoutScroll,
                ),
            )
            if (mode.isPaged) add(direction(rtl = mode.isRtl))
            add(TopAction(TopActionId.Find, ReaderEvent.OpenFind, ActionGlyph.Find))
            add(TopAction(TopActionId.Bookmark, ReaderEvent.ToggleBookmark, ActionGlyph.Bookmark))
            add(TopAction(TopActionId.Marks, ReaderEvent.OpenMarks, ActionGlyph.Marks))
            add(TopAction(TopActionId.Comments, ReaderEvent.OpenComments, ActionGlyph.Comments))
            add(TopAction(TopActionId.QuickSettings, ReaderEvent.OpenQuickSettings, ActionGlyph.QuickSettings))
        }
    }

    private fun direction(rtl: Boolean): TopAction =
        TopAction(TopActionId.Direction, ReaderEvent.ToggleReadingDirection, text = if (rtl) "RTL" else "LTR")
}

/** Which parts of the chrome show, from the one flag the holder owns. */
internal object ChromeVisibility {
    /** The top edge hides while Find in Chapter takes its place (the Flutter `_chromeVisible && !_findOpen`). */
    fun topVisible(state: ReaderUiState): Boolean = state.chrome.visible && state.sheet !is ReaderSheet.Find

    /** The capsule beside the close button shows once the reader is open and has a kind. */
    fun capsuleVisible(state: ReaderUiState): Boolean = TopActions.of(state).isNotEmpty()

    /** The close button shows whenever the top edge does, in every phase: it is the way out of a screen that failed. */
    fun closeVisible(state: ReaderUiState): Boolean = topVisible(state)

    /** The incognito chip shows while history is paused. */
    fun incognito(state: ReaderUiState): Boolean = state.title?.incognito == true
}
