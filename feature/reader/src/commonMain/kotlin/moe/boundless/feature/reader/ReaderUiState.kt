package moe.boundless.feature.reader

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.UserMessage
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.RotationLock
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.novel.ProseMatch
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.translation.TranslationUi

/** How far opening a chapter has got. A chapter that fails to load after the reader opened is a [ReaderBody], not a phase. */
public enum class ReaderPhase {
    /** Resolving the source, the title and the chapter list. */
    Opening,

    /** The reader is open; the chapter on screen is described by [ReaderUiState.body]. */
    Ready,

    /** The title or its chapter list could not be loaded and none was kept. */
    Failed,

    /** The content rules hide this title. Nothing from it is shown. */
    Blocked,

    /** The source is not installed, was switched off, or is closed by the restricted content lock. */
    SourceUnavailable,

    /** The chapter is not in the source's list any more. */
    ChapterMissing,
}

/** The question the Ask rule puts to the reader when a Mature or Unrestricted title opens. */
public data class IncognitoAsk(
    /** The word for the title's rating: Mature or Unrestricted. */
    val safetyLabel: String,
)

/** The reader's answer to [IncognitoAsk]. Always and Never also change the rule, so the question stops. */
public enum class IncognitoChoice {
    ReadIncognito,
    NotThisTime,
    Always,
    Never,
}

/** The title being read, for the loading screen, the dock and the history. */
public data class ReaderTitle(
    val series: SeriesRef,
    val title: String,
    val sourceName: String,
    val cover: ImageRef?,
    val coverBlurred: Boolean,
    /** History is paused for this reading (the session switch, or the source's Always Incognito): the banner shows. */
    val incognito: Boolean,
)

/** The chapter on screen and its neighbours in the reader's list (sorted, with the skip rules applied). */
public data class ReaderChapter(
    val id: String,
    /** The chapter name, or "Chapter N" by reading order when the source left it blank. */
    val label: String,
    val number: Double,
    /** Position in the reader's list, from 0. */
    val position: Int,
    val count: Int,
    val hasPrevious: Boolean,
    val hasNext: Boolean,
    /** How the next chapter reads in the pull hint and on the Next card, or null when there is none. */
    val nextLabel: String?,
    val previousLabel: String?,
)

/** One chapter of a comic as the renderer draws it. */
public data class ComicChapter(
    val chapterId: String,
    val label: String,
    val number: Double,
    /** One reference per page. The renderer decodes each at the size it shows and never asks Kotlin for bytes. */
    val pages: List<ImageRef>,
    /** No chapter follows, so the end of the strip reads "End of series". */
    val endsSeries: Boolean,
    /** The chapter the Next card opens, or null. */
    val nextLabel: String?,
)

/**
 * Where a view puts the viewport once, after a chapter opened. Cleared by `LandingHandled(id)`. A paged comic lands on a [page]
 * (the shared `ReaderOpening.landingPlace` turns a saved share into one with `PagedProgress.cellOf`, so both platforms open the
 * same cell); a long strip and a novel land on a [fraction]. A view that gets both uses the page.
 */
public data class ReaderLanding(
    val id: Long,
    val chapterId: String,
    /** The page (the cell, until the spread slice) to show, or null. */
    val page: Int?,
    /** The share of the strip's scroll or of the novel's characters to restore, or null for the top. */
    val fraction: Double?,
)

/** The pages the comic renderer shows. More than one chapter only in Infinite Scroll. */
public data class ComicBook(
    val chapters: List<ComicChapter>,
    val landing: ReaderLanding?,
)

/** The text the novel renderer lays out. The platform measures and paginates it with the shared rules (ADR 0017). */
public data class NovelText(
    val chapterId: String,
    val title: String,
    val paragraphs: List<String>,
    val landing: ReaderLanding?,
    /** The marks of this chapter, for the platform to decorate the text with. */
    val marks: List<NovelMark>,
    /** The hits of Find in Chapter, in reading order; empty when no search is open. */
    val matches: List<ProseMatch> = emptyList(),
    /** Index in [matches] of the hit the reader is on, or -1. */
    val currentMatch: Int = -1,
    /** How the next chapter reads in the pull hint, or null when there is none. */
    val nextLabel: String? = null,
    /** How the previous chapter reads in the pull hint, or null when there is none. */
    val previousLabel: String? = null,
)

/** What the reader area shows. */
public sealed interface ReaderBody {
    /** The first chapter is loading: the cover and the chapter name. */
    public data object Loading : ReaderBody

    /** The chapter failed to load. Retry reloads it. */
    public data class Failed(
        val error: ScreenError,
    ) : ReaderBody

    /** An early access chapter: a countdown, and a reload the moment it ends. */
    public data class Locked(
        val unlockAtEpochMillis: Long,
    ) : ReaderBody

    /** The source returned a chapter with nothing to read. */
    public data object Empty : ReaderBody

    /** A comic. */
    public data class Comic(
        val book: ComicBook,
    ) : ReaderBody

    /** A novel. */
    public data class Novel(
        val text: NovelText,
    ) : ReaderBody
}

/**
 * How far through the chapter the reader is, for the dock, the scrubber and the information bar. It is what the history stores.
 * The holder derives it from the viewport event with `ViewportProgress`, never from a number a renderer made up: a paged comic is
 * `PagedProgress.fractionOf(cell, cellCount)`, a strip `StripGeometry.scrollFraction(offset, extent)` (1 for a chapter that fits),
 * a novel `ProseDocument.fractionOf` (1 for text that fits).
 */
public data class ReaderProgress(
    /** 0 to 1 through the chapter. */
    val fraction: Double = 0.0,
    /** The page on screen from 0, or -1 when the reader has no pages (a long strip counts none). */
    val page: Int = -1,
    val pageCount: Int = 0,
    /**
     * The cells of a paged comic (one per page until the spread slice), 0 for a strip. The scrubber and a resume invert
     * [fraction] with `PagedProgress.cellOf(fraction, cellCount)`; a paged chapter of one page draws a full scrubber and keeps 0.
     */
    val cellCount: Int = 0,
    /** How many pages the cell on screen holds: 2 for a dual page spread, which the counter reads as a range. */
    val pageSpan: Int = 1,
)

/** The controls. The holder owns the auto hide timer; a view only draws. */
public data class ReaderChrome(
    val visible: Boolean = true,
)

/** Auto scroll of a long strip, or auto page turn of a paged layout. The renderer scrolls; the holder says when and how fast. */
public data class ReaderAutoScroll(
    val playing: Boolean = false,
    /** Points per second in a long strip. A paged layout turns a page every `autoPageTurnSeconds` and ignores it. */
    val pointsPerSecond: Double = 0.0,
)

/** The icon a toast carries, as the Flutter toast does: the view draws the platform's symbol for it. */
public enum class ReaderToastIcon {
    /** The chapter reached, on a step. */
    Chapter,

    /** Read chapters were skipped over. */
    SkippedChapters,

    /** There is no chapter before this one. */
    FirstChapter,

    /** There is no newer chapter. */
    CaughtUp,

    /** The rotation was locked or unlocked. */
    Rotation,

    /** The chapter was queued for download. */
    Download,

    /** Something failed that the reader should know. */
    Error,

    /** Live Translation: a language pack, or why a page was not translated. */
    Translate,
}

/** A short notice over the pages: the chapter changed, nothing newer, rotation locked. Cleared by `ToastShown(id)`. */
public data class ReaderToast(
    val id: Long,
    val text: String,
    /** The symbol beside the text, or null for none. */
    val icon: ReaderToastIcon? = null,
)

/**
 * The countdown at the end of a scrolling novel before the next chapter opens by itself (Auto Advance, Infinite Scroll). The break
 * card fills a bar over [millis] from the moment a new [id] appears; scrolling back from the end clears it and nothing opens.
 */
public data class ChapterDwell(
    val id: Long,
    val millis: Long,
)

/**
 * The card that names a chapter the reader has just moved into: [label] over "[position] of [count]", with a bar that slides from the
 * place the reader left to the place it reached. [forward] is the way the reader travelled, so the card comes in from that side. Cleared
 * by `ArrivalShown(id)`.
 */
public data class ChapterArrival(
    val id: Long,
    val label: String,
    /** Place in the reader's list, from 1. */
    val position: Int,
    val count: Int,
    val forward: Boolean,
) {
    /** The small line over the name. */
    public val caption: String get() = "Now reading"

    /** "3 of 120", the place in the list. */
    public val place: String get() = "$position of $count"

    /** Where the bar starts, as a share of the list: the place the reader left. */
    public val barFrom: Double
        get() = if (count <= 0) 0.0 else (if (forward) position - 1 else position + 1).coerceIn(0, count).toDouble() / count

    /** Where the bar ends: the place reached. */
    public val barTo: Double get() = if (count <= 0) 0.0 else position.coerceIn(0, count).toDouble() / count
}

/** An instruction to the view that is not state: move the viewport. Performed once, then `CommandHandled(id)`. */
public sealed interface ReaderCommand {
    /**
     * A paged layout turns one page. [auto] marks the turn the auto page turn timer asks for: the renderer drops it, and says it
     * handled it, while the page is zoomed in or a finger is on the pages (the Flutter tick waits, and the next one tries again),
     * since the zoom is the renderer's and the holder cannot see it. A key, a tap or a swipe is never [auto].
     */
    public data class TurnPage(
        val forward: Boolean,
        val auto: Boolean = false,
    ) : ReaderCommand

    /** A long strip scrolls [fraction] of its viewport. */
    public data class ScrollViewport(
        val forward: Boolean,
        val fraction: Double,
    ) : ReaderCommand

    /** Shows [page] of the chapter without animation. */
    public data class ShowPage(
        val chapterId: String,
        val page: Int,
    ) : ReaderCommand

    /** Moves to [fraction] of the chapter, the scrubber. */
    public data class ScrollToFraction(
        val chapterId: String,
        val fraction: Double,
    ) : ReaderCommand

    /** A zoom button or key. */
    public data class ZoomStep(
        val zoomIn: Boolean,
    ) : ReaderCommand

    /** Back to 1x, or the full column. */
    public data object ResetZoom : ReaderCommand

    /** A short step in a long strip (Mac Up and Down). */
    public data class ScrollLine(
        val forward: Boolean,
    ) : ReaderCommand

    /** Flash the screen white or black for the e-ink refresh. */
    public data object Flash : ReaderCommand
}

/** A [ReaderCommand] with the id the view hands back in `CommandHandled`. */
public data class ReaderCommandRequest(
    val id: Long,
    val command: ReaderCommand,
)

/** Where the reader asks the navigation layer to go. */
public sealed interface ReaderDestination {
    /** Closes the reader (pops it). */
    public data object Close : ReaderDestination

    /** The comments of a chapter. A seam: the comments slice answers it. */
    public data class OpenComments(
        val chapter: ChapterRef,
    ) : ReaderDestination

    /** The Reading settings screen of [kind], pushed over the reader. */
    public data class ReadingSettings(
        val kind: ReadingSettingsKind,
    ) : ReaderDestination

    /** The series page of the title. */
    public data class OpenSeries(
        val series: SeriesRef,
    ) : ReaderDestination

    /** The Text Replacement page, where the find and replace rules of the novels are kept. */
    public data object TextReplace : ReaderDestination
}

/**
 * The text replacement rules as this title's reader sheet offers them: one switch for the title and one per rule that applies to
 * its source. [available] is false where the reader has no rules (a comic, or a graph without the store).
 */
public data class ReplaceUi(
    val available: Boolean = false,
    /** True when this title switched every rule off. */
    val allOff: Boolean = false,
    val rules: List<ReplaceRuleUi> = emptyList(),
)

/** One rule in the sheet: what to call it, the group it sits in, and whether it runs for this title. */
public data class ReplaceRuleUi(
    val id: String,
    val title: String,
    val group: String,
    val on: Boolean,
)

/**
 * Everything one reader shows. What is not here is local to a renderer on purpose: the zoom scale and the live pull hint change
 * every frame while a finger moves, so the renderer draws them (the zoom buttons, the hint pill) and tells the holder only what
 * it must decide (a release, a key, a tap).
 */
public data class ReaderUiState(
    val phase: ReaderPhase = ReaderPhase.Opening,
    /** Which reader, once the title is known. */
    val kind: ReaderKind? = null,
    val title: ReaderTitle? = null,
    val chapter: ReaderChapter? = null,
    val body: ReaderBody = ReaderBody.Loading,
    val progress: ReaderProgress = ReaderProgress(),
    val chrome: ReaderChrome = ReaderChrome(),
    /** The comic settings in force for this title (the global ones with the source or title mode and colour filter applied). */
    val comicSettings: ComicReaderSettings = ComicReaderSettings(),
    val novelSettings: NovelReaderSettings = NovelReaderSettings(),
    val autoScroll: ReaderAutoScroll = ReaderAutoScroll(),
    /** The orientation the Rotate Screen button holds for this reading, or null to follow the settings. Never saved. */
    val sessionRotation: RotationLock? = null,
    val sheet: ReaderSheet? = null,
    val toast: ReaderToast? = null,
    /** The chapter title card in its time on screen, or null. */
    val arrival: ChapterArrival? = null,
    /** The failure of the first load, with Retry. A later chapter failing is [body]. */
    val error: ScreenError? = null,
    val message: UserMessage? = null,
    val command: ReaderCommandRequest? = null,
    val navRequest: NavRequest<ReaderDestination>? = null,
    /** The Source Safety question "Read in Incognito?" waiting for an answer before the title opens, or null. */
    val incognitoAsk: IncognitoAsk? = null,
    /** Live Translation: which pages are translated, and the language pack question. */
    val translation: TranslationUi = TranslationUi(),
    /** Read Aloud for the open novel. */
    val listen: moe.boundless.feature.reader.listen.ListenUi =
        moe.boundless.feature.reader.listen
            .ListenUi(),
    /** The countdown to the next chapter at the end of a scrolling novel in Auto Advance or Infinite Scroll, or null. */
    val dwell: ChapterDwell? = null,
    /** The text replacement rules for the sheet. */
    val replace: ReplaceUi = ReplaceUi(),
) {
    /**
     * The reader runs on into the next chapter by itself: Infinite Scroll in a long strip comic or a scrolling novel. Its dock then
     * has no previous and next chapter buttons, which the scroll does for it, and names the chapter's place in the list instead.
     */
    public val flowsAcrossChapters: Boolean
        get() =
            comicSettings.chapterNavigation.isInfinite &&
                when (kind) {
                    ReaderKind.Comic -> comicSettings.readingMode.isLongStrip
                    ReaderKind.Novel -> !novelSettings.readingMode.isPaged
                    null -> false
                }
}
