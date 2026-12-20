package moe.boundless.feature.reader

import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.PageThumbAspect
import moe.boundless.core.model.reader.PageThumbSize
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.translation.NovelDisplay
import moe.boundless.feature.reader.rules.KeyPress

/** What a view can tell the reader. A view holds no logic: it forwards gestures, keys and where the viewport is. */
public sealed interface ReaderEvent {
    // ---- Lifecycle and one shot results ----

    /** Loads the title or the chapter again after a failure. */
    public data object Retry : ReaderEvent

    /** The answer to the "Read in Incognito?" question, or null when it was dismissed, which does not open the title. */
    public data class AnswerIncognitoAsk(
        val choice: IncognitoChoice?,
    ) : ReaderEvent

    /** The reader is leaving (the close button, Escape, back). The holder writes the position, then asks `ReaderDestination.Close`. */
    public data object Close : ReaderEvent

    /** The reader is in front and the app is in the foreground: reading time counts and the screen may be kept awake. */
    public data object ScreenStarted : ReaderEvent

    /** Another screen covers the reader or the app went to the background: the position is written and reading time stops. */
    public data object ScreenStopped : ReaderEvent

    /** The view performed the navigation request with this id. */
    public data class NavHandled(
        val id: Long,
    ) : ReaderEvent

    /** The view showed the message with this id once. */
    public data class MessageShown(
        val id: Long,
    ) : ReaderEvent

    /** The view performed the command with this id. */
    public data class CommandHandled(
        val id: Long,
    ) : ReaderEvent

    /** The view placed the viewport for the landing with this id. The pending resume position stops being held. */
    public data class LandingHandled(
        val id: Long,
    ) : ReaderEvent

    /** The toast with this id was shown and gone. */
    public data class ToastShown(
        val id: Long,
    ) : ReaderEvent

    /** The chapter title card with this id was shown and gone. */
    public data class ArrivalShown(
        val id: Long,
    ) : ReaderEvent

    // ---- Chrome ----

    /** A tap in the middle zone, or Enter. */
    public data object ToggleChrome : ReaderEvent

    /** Anything that counts as the reader moving: a scroll tick, a scrubber drag, a pointer move. Restarts the auto hide delay. */
    public data object ChromeActivity : ReaderEvent

    /** A sheet or dialog the view owns opened ([held] true) or closed. The auto hide waits while one is open. */
    public data class HoldChrome(
        val held: Boolean,
    ) : ReaderEvent

    /** Mac: the pointer entered or left the band near a window edge. */
    public data class HoverEdge(
        val inEdge: Boolean,
    ) : ReaderEvent

    // ---- Input ----

    /**
     * A tap or long tap at a point of the viewport, as fractions of its width and height. The holder resolves the tap zone.
     * [secondary] is a right click or a two finger click (a Mac, a tablet mouse): it opens the page actions whatever Show
     * Actions On Long Tap says.
     */
    public data class Tap(
        val x: Double,
        val y: Double,
        val longTap: Boolean = false,
        val chapterId: String? = null,
        val page: Int? = null,
        val secondary: Boolean = false,
    ) : ReaderEvent

    /** A hardware key, a volume key, a keyboard shortcut. */
    public data class Key(
        val press: KeyPress,
    ) : ReaderEvent

    /**
     * A drag past either end of the chapter was let go: [distance] dp or points. The renderer owns the live hint and the haptic
     * tick while the finger is down (the shared `PullToChange` is its accumulator); the holder only judges the release against
     * the threshold of the mode, so no event is sent while the finger moves.
     */
    public data class PullReleased(
        val direction: PullDirection,
        val distance: Double,
    ) : ReaderEvent

    /**
     * One page forward or back from a menu item or an accessibility action. Unlike a key it ignores the key direction and
     * inversion settings: a menu item named Next Page always goes forward. Crosses the chapter edge as a key does.
     */
    public data class StepPage(
        val forward: Boolean,
    ) : ReaderEvent

    /** The auto scroll or auto page turn button. */
    public data object ToggleAutoScroll : ReaderEvent

    /**
     * A new speed for auto play from its quick menu: points per second in a long strip, seconds between turns in a paged layout. It is
     * written to the settings and a run in progress follows it at once.
     */
    public data class SetAutoPlaySpeed(
        val value: Double,
    ) : ReaderEvent

    /** The reader touched or let go of the pages: auto scroll yields to a finger. */
    public data class TouchingPages(
        val touching: Boolean,
    ) : ReaderEvent

    // ---- Live Translation ----

    /** Translate [page] of [chapterId] (Page Actions). It jumps the queue. */
    public data class TranslatePage(
        val chapterId: String,
        val page: Int,
    ) : ReaderEvent

    /** Stop translating [page] of [chapterId], and show its picture as it is. */
    public data class StopTranslatingPage(
        val chapterId: String,
        val page: Int,
    ) : ReaderEvent

    /** Peek at the original of [page], or go back to its translation. */
    public data class ToggleOriginal(
        val chapterId: String,
        val page: Int,
    ) : ReaderEvent

    /** Translate every page of the chapter, or stop. */
    public data class SetChapterTranslation(
        val on: Boolean,
    ) : ReaderEvent

    /** A renderer could not translate the page at [url]; [code] is the page service's (`model_missing`, `needs_wifi`, `same_language`, `failed`). */
    public data class TranslationProblem(
        val url: String,
        val code: String,
        val message: String,
        val languages: List<String>,
    ) : ReaderEvent

    /** A renderer has something short to tell about the page at [url], such as that it holds no text. */
    public data class TranslationNotice(
        val url: String,
        val message: String,
    ) : ReaderEvent

    /** Translate the novel: the chapter on screen and the ones opened from now on. Off puts the original back. */
    public data class SetNovelTranslation(
        val on: Boolean,
    ) : ReaderEvent

    /** Peek at the original of the chapter on screen, or go back to its translation. */
    public data object ToggleNovelOriginal : ReaderEvent

    /** Translated alone, or bilingual with the original above each paragraph. */
    public data class SetNovelDisplay(
        val display: NovelDisplay,
    ) : ReaderEvent

    /** This title opens translated every time, or does not. */
    public data class SetNovelAutoTranslate(
        val on: Boolean,
    ) : ReaderEvent

    /** Opens the translation sheet of the novel. */
    public data object OpenNovelTranslation : ReaderEvent

    /** The quick translation menu opened: lists the languages and which packs the device has. */
    public data object OpenTranslationMenu : ReaderEvent

    /** Translate into [code] from now on (the Live Translation setting) and ask every page again. */
    public data class SetTranslationTarget(
        val code: String,
    ) : ReaderEvent

    /** Translate every page of the chapter now, not only the ones near the reader. */
    public data object TranslateChapterNow : ReaderEvent

    /** The answer to "Download language packs?". */
    public data class AnswerPackPrompt(
        val download: Boolean,
    ) : ReaderEvent

    /**
     * A floating button. Rotate Screen, Auto Scroll, Share Page and Download are the comic input's; Jump To Page and Reader
     * Settings open a sheet, which is the sheets' (design section 17.9).
     */
    public data class RunFloating(
        val button: ReaderFloatingButton,
    ) : ReaderEvent

    // ---- Chapters ----

    /** Next chapter: the dock, a key, a tap zone, the Next card. */
    public data object NextChapter : ReaderEvent

    /** Previous chapter. */
    public data object PreviousChapter : ReaderEvent

    /** Opens [chapterId] of the reader's list from the chapter sheet, optionally on [page]. */
    public data class OpenChapterOf(
        val chapterId: String,
        val page: Int? = null,
    ) : ReaderEvent

    /** The early access countdown ended: load the chapter again. */
    public data object Unlocked : ReaderEvent

    // ---- Comic viewport ----

    /**
     * Where a comic's viewport is, as geometry. The renderer reports what it measured and never a share of the chapter: the holder
     * derives the progress from it (`ViewportProgress.comic`), so a paged position is `PagedProgress.fractionOf(cell, cellCount)`
     * and a strip's is `StripGeometry.scrollFraction(offset, extent)` on both platforms.
     *
     * [chapterId] is the chapter in view and [page] the page on screen from 0. A paged layout sends [cell] and [cellCount] (at
     * least 1); a strip sends [cellCount] 0. A strip sends [extent], the most it can scroll in dp or points (its content less its
     * viewport, 0 when the content fits), and [offset], where it is; a paged layout sends 0 for both. [lastPageDecoded] is whether
     * the chapter's last picture has produced a frame (a strip extent made of placeholders must not count as the true bottom).
     * A stitched strip (Infinite Scroll, more than one chapter laid out) also sends where the chapter in view runs on that scroll,
     * [chapterStart] and [chapterExtent] (`StitchedStrip.chapterRange`), so the dock and the history read the chapter's own share and
     * a new chapter starts at 0; elsewhere both are -1, and the chapter is the whole strip. [extent] and [offset] stay the strip's,
     * which Infinite Scroll and the end of the series judge by.
     *
     * **When it is sent.** At most once per display frame, and whenever `ViewportReport.comicChanged` says something the holder
     * decides on changed: the chapter, the page, the cell or cell count, the extent, the offset or [lastPageDecoded]. The first
     * report of a chapter on screen is always sent once its layout has settled, also when nothing scrolls: a one page chapter or a
     * short strip never moves, so this report and the one that follows its last page decoding are all the holder ever hears, and
     * Auto Advance, Infinite Scroll, the lookahead and the end of the series all run from them.
     */
    public data class ComicViewport(
        val chapterId: String,
        val page: Int,
        val cell: Int,
        val cellCount: Int,
        val extent: Double = 0.0,
        val offset: Double = 0.0,
        val lastPageDecoded: Boolean = false,
        /** How many pages the cell holds: 2 for a dual page spread, 1 otherwise. */
        val pageSpan: Int = 1,
        val chapterStart: Double = -1.0,
        val chapterExtent: Double = -1.0,
        /**
         * A strip only: how far through the chapter in view the screen is, counted in pages (the page at the top plus how far down
         * it, over the page count), so pages further on that load at their real height cannot pull it back. -1 when not sent.
         */
        val pageFraction: Double = -1.0,
    ) : ReaderEvent

    /** A scrolling reader moved [up] or down far enough to count as a direction; the controls follow it when the setting is on. */
    public data class ScrollReveal(
        val up: Boolean,
    ) : ReaderEvent

    /** A paged layout was swiped past its first or last cell by [distance] dp or points. */
    public data class PagedOverscroll(
        val forward: Boolean,
        val distance: Double,
    ) : ReaderEvent

    /**
     * The scrubber moved to [fraction] of the chapter. A paged comic turns it into a cell with `PagedProgress.cellOf` (the inverse
     * of the share it wrote), a strip into a scroll to that share, a novel into a place by characters.
     */
    public data class ScrubTo(
        val fraction: Double,
    ) : ReaderEvent

    /** A page of the chapter finished decoding at [aspect] (width over height), for page pairing and wide page rules. */
    public data class PageDecoded(
        val chapterId: String,
        val page: Int,
        val aspect: Double,
    ) : ReaderEvent

    /** Jump to [page] of the open chapter (the grid, the dialog). */
    public data class JumpToPage(
        val page: Int,
    ) : ReaderEvent

    /** Comic top bar: cycle strip, paged, vertical. Writes the source's reading mode and clears the title's own. */
    public data object CycleReadingMode : ReaderEvent

    /** Top bar: flip left to right and right to left in a horizontal paged layout, of a comic or of a paged novel. */
    public data object ToggleReadingDirection : ReaderEvent

    /** The start label of the dock: opens the jump to page dialog of a paged comic with more than one page. */
    public data object OpenJumpToPage : ReaderEvent

    // ---- Sheets ----

    /** Opens the chapter sheet. */
    public data object OpenChapterSheet : ReaderEvent

    /** Opens the quick reading settings. */
    public data object OpenQuickSettings : ReaderEvent

    /** The quick settings sheet's "All reading settings" button: opens the Reading settings screen of the open reader's kind. */
    public data object OpenReadingSettings : ReaderEvent

    /** The quick settings sheet's Apply Replacement Rules switch: [on] runs this title's rules, off reads it as the source wrote it. */
    public data class SetReplaceAll(
        val on: Boolean,
    ) : ReaderEvent

    /** The quick settings sheet's switch for one rule of this title. */
    public data class SetReplaceRule(
        val id: String,
        val on: Boolean,
    ) : ReaderEvent

    /** The quick settings sheet's Manage Rules row: opens the Text Replacement page. */
    public data object OpenTextReplace : ReaderEvent

    /** Closes whatever sheet is open. */
    public data object CloseSheet : ReaderEvent

    /** The chapter sheet's search text. */
    public data class SheetQuery(
        val text: String,
    ) : ReaderEvent

    /** The chapter sheet's Hide Read switch. */
    public data class SheetHideRead(
        val hide: Boolean,
    ) : ReaderEvent

    /** Shows the Chapters or the Pages tab of the chapter sheet. Pages starts on the chapter on screen and loads it. */
    public data class SheetTab(
        val tab: ChapterSheetTab,
    ) : ReaderEvent

    /** The Pages tab moves to the listed chapter before ([forward] false) or after the one it is on, and loads its pages. */
    public data class SheetStepPages(
        val forward: Boolean,
    ) : ReaderEvent

    /** The Pages tab fetches the pages of its chapter again, past the cache (Retry of its error state). */
    public data object SheetRetryPages : ReaderEvent

    /** The Pages tab's thumbnail size option. Persisted with the chapter list choices. */
    public data class SheetThumbSize(
        val size: PageThumbSize,
    ) : ReaderEvent

    /** The Pages tab's thumbnail shape option. Persisted with the chapter list choices. */
    public data class SheetThumbAspect(
        val aspect: PageThumbAspect,
    ) : ReaderEvent

    /** Marks every chapter up to and including [chapterId] read, from the chapter sheet. */
    public data class MarkReadUpTo(
        val chapterId: String,
    ) : ReaderEvent

    /** Reloads the chapter from the source, past the cache (the page actions). */
    public data object ReloadChapter : ReaderEvent

    /** Opens the comments of the chapter on screen. */
    public data object OpenComments : ReaderEvent

    /**
     * Opens the series page of the title: the Chapter missing screen's action, which has no chapter to read. The holder answers it
     * by writing what is pending and asking `ReaderDestination.OpenSeries`; the shell pops the reader and shows the series page
     * unless it is already the entry below.
     */
    public data object OpenSeries : ReaderEvent

    // ---- Novel ----

    /**
     * Where the novel viewport is: the first visible place ([paragraph] and the character [offset] in it), its [fraction] of the
     * chapter (`ProseDocument.fractionOf`, which does not move with the layout), and in a paged layout the [page] from 0 of
     * [pageCount] (a scrolling layout sends -1 and 0). Scroll mode also sends [extent], the most it can scroll in dp or points (0
     * when the text fits), and [scrollOffset], where it is.
     *
     * **When it is sent.** At most once per display frame, and whenever `ViewportReport.novelChanged` says something changed: the
     * place, the page or page count, the extent or the scroll offset. The first report of a chapter is sent once its layout has
     * settled, also when the text fits one page or one screen and nothing will ever scroll; the holder then reads progress 1 and
     * runs the lookahead (`ViewportProgress.novel`), as the Flutter reader's `_detectNonScrollableChapter` does.
     */
    public data class NovelViewport(
        val paragraph: Int,
        val offset: Int,
        val fraction: Double,
        val page: Int,
        val pageCount: Int,
        val extent: Double = 0.0,
        val scrollOffset: Double = 0.0,
    ) : ReaderEvent

    /** The text selection changed. [paragraph] -1 clears it. Sent only while the text is selectable (`NovelSelection.selectable`). */
    public data class Selection(
        val paragraph: Int,
        val start: Int,
        val end: Int,
    ) : ReaderEvent

    /** Novel top bar: the text one step smaller ([increase] false) or larger, by 10 percent inside 80 to 160. Writes the settings. */
    public data class StepFontSize(
        val increase: Boolean,
    ) : ReaderEvent

    /** Novel top bar: flip between Scroll and Paged. Paged returns to the direction it last had. Writes the settings. */
    public data object ToggleNovelLayout : ReaderEvent

    /** Highlights the selection. */
    public data object AddHighlight : ReaderEvent

    /** Adds a note to the selection. */
    public data class AddNote(
        val text: String,
    ) : ReaderEvent

    /** Changes the note, colour or style of a mark, as the store's change does. A null field is left alone. */
    public data class EditMark(
        val markId: String,
        val note: String? = null,
        val color: MarkColor? = null,
        val style: MarkStyle? = null,
    ) : ReaderEvent

    /** Removes a mark. */
    public data class RemoveMark(
        val markId: String,
    ) : ReaderEvent

    /** Adds a bookmark at the top of the page, or removes the one there. */
    public data object ToggleBookmark : ReaderEvent

    /** Starts reading the chapter aloud from where the reader is, or pauses and resumes it. */
    public data object ToggleReadAloud : ReaderEvent

    /** Stops Read Aloud and goes back to the start. */
    public data object StopReadAloud : ReaderEvent

    /** Makes the auto scroll button of a novel read aloud ([on]) or scroll again. */
    public data class SetAutoButtonReadsAloud(
        val on: Boolean,
    ) : ReaderEvent

    /** Picks the voice Read Aloud narrates with, or says dialogue with when [dialogue]; a null key goes back to the default. */
    public data class SetReadAloudVoice(
        val key: String?,
        val dialogue: Boolean = false,
    ) : ReaderEvent

    /** Reads a step faster or slower. */
    public data class StepReadAloudSpeed(
        val faster: Boolean,
    ) : ReaderEvent

    /** Sets the Read Aloud sleep timer: [minutes] from now, the end of the chapter, or off (0 minutes). */
    public data class SetReadAloudSleep(
        val minutes: Int,
        val endOfChapter: Boolean = false,
    ) : ReaderEvent

    /** Moves Read Aloud by [delta] sentences, or paragraphs when [paragraph]. */
    public data class SkipReadAloud(
        val delta: Int,
        val paragraph: Boolean = false,
    ) : ReaderEvent

    /** Opens Find in Chapter. */
    public data object OpenFind : ReaderEvent

    /** The find field changed. */
    public data class FindQuery(
        val text: String,
    ) : ReaderEvent

    /** Steps to the next ([delta] 1) or previous (-1) hit. */
    public data class FindStep(
        val delta: Int,
    ) : ReaderEvent

    /** Opens the marks sheet. */
    public data object OpenMarks : ReaderEvent

    /**
     * Opens the Share as Card editor (`ReaderSheet.ShareCard`): for the mark [markId] of the marks sheet, or, with null, for the
     * text selected now. Nothing opens for a bookmark or for a quote that is blank once cleaned.
     */
    public data class ShareAsCard(
        val markId: String? = null,
    ) : ReaderEvent

    /** "Turn On" of the selection offer: Show Actions On Long Tap is switched on and the offer closes. */
    public data object AcceptSelectionOffer : ReaderEvent

    /** "Not Now" of the selection offer: it closes and is not offered again (it was remembered when it was shown). */
    public data object DeclineSelectionOffer : ReaderEvent

    /** Jumps to a mark, opening its chapter first when it is another one. */
    public data class JumpToMark(
        val markId: String,
    ) : ReaderEvent
}
