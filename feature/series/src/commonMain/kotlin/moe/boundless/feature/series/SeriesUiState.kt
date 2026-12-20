package moe.boundless.feature.series

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.UserMessage
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.library.ChapterChoices
import moe.boundless.core.model.library.TitleDetails
import moe.boundless.core.model.panorama.PanoramaLook
import moe.boundless.core.model.panorama.PanoramaSpeed
import moe.boundless.core.model.series.SeriesBannerLook
import moe.boundless.core.model.series.SeriesBannerRange

/** How far the series page has got. [Ready] means the details are on screen, whatever the chapter list is doing. */
public enum class SeriesPhase {
    Loading,
    Ready,

    /** The details could not be loaded and none were kept. */
    Failed,

    /** The content rules hide this title. Nothing from it is shown and no chapter list is asked for. */
    Blocked,

    /** The source is not installed, was switched off, or is closed by the restricted content lock. */
    SourceUnavailable,
}

/** The top of the page: what the details call say about the title. Every field a source leaves out is null or empty. */
public data class SeriesHeader(
    val title: String,
    val cover: ImageRef?,
    val coverBlurred: Boolean,
    val author: String?,
    val synopsis: String?,
    val tags: List<String>,
    val status: MangaStatus,
    val publisher: String?,
    /** The title's own maturity rating, for the badge. */
    val rating: ContentRating?,
    /** The source's own score, out of whatever scale it uses. Not a maturity rating. */
    val communityRating: Double?,
    val sourceName: String,
    val medium: SourceMedium,
    /** A wide header picture the source sent for the title, for the top of the page. */
    val banner: ImageRef? = null,
    /** The year the title came out, as the source wrote it. */
    val year: String? = null,
    /** The people in it, in billing order. */
    val cast: List<SeriesPerson> = emptyList(),
    /** Stills and posters. */
    val photos: List<SeriesPhoto> = emptyList(),
    /** Titles of the same source the site suggests next to this one. */
    val related: List<SeriesRelated> = emptyList(),
    /** A short clip of the title, an https HLS master or MP4. */
    val trailer: String? = null,
)

/** A person on the title page. With [feed] they open their other titles on the same source. */
public data class SeriesPerson(
    val name: String,
    val photo: ImageRef?,
    val role: String?,
    val feed: String?,
)

/** A still or a poster of the title. */
public data class SeriesPhoto(
    val image: ImageRef,
    val poster: Boolean,
)

/** A title the source suggests, opened like a search result of the same source. */
public data class SeriesRelated(
    val mangaId: String,
    val title: String,
    val cover: ImageRef?,
    val year: String?,
)

/**
 * The cover banner behind the Info page: the cover, and the numbers the reader chose. Null when the banner is off, the cover is
 * missing or the content rules blur it, so a cover that would be blurred as a poster is never drawn as a banner.
 */
public data class SeriesBanner(
    val cover: ImageRef,
    val look: SeriesBannerLook,
    val range: SeriesBannerRange,
    /** The banner moves up with the page; false keeps it put and fades it as the page scrolls. */
    val scrollsWithContent: Boolean,
)

/**
 * The cover as a panorama behind the top of the page (Cover Panorama): a large softly blurred cover that can drift. Null when the
 * reader has it off, there is no cover, or the content rules blur or hide it. It stands in for the banner while it is drawn.
 */
public data class SeriesPanorama(
    val cover: ImageRef,
    val look: PanoramaLook,
    /** Whether the cover zooms and drifts. Off holds it still. */
    val motion: Boolean,
    val speed: PanoramaSpeed,
    /** Where this title's drift starts, so a title always starts at the same place. */
    val seed: Int,
)

/** What a chapter's download is doing, for the icon at the end of its row. */
public data class ChapterDownload(
    val status: DownloadStatus,
    /** How far the transfer is, 0 to 1, or null before the page count is known. */
    val progress: Float?,
)

/** One chapter as tracking reads it, before any filter: the list the trackers are linked and moved with. */
public data class TrackableChapter(
    val id: String,
    /** The number the source gave, or NaN when it gave none. */
    val number: Double,
    val isRead: Boolean,
)

/** One chapter as the list draws it. [id] is the stable key of the lazy list. */
public data class ChapterRow(
    val id: String,
    /** The name without a lock countdown, or "Chapter N" by reading order when the source left it blank. */
    val title: String,
    /** The number as a reader writes it: 12, 12.5. Empty for a source with no chapter numbers. */
    val numberText: String,
    val timeEpochMillis: Long?,
    val scanlator: String?,
    val volume: String?,
    val isRead: Boolean,
    /** The source's own countdown text of an early access chapter, such as "unlocks in 5h 3m". Null when it is open. */
    val lockedCountdown: String?,
    /** The chapter the Continue button opens. */
    val isResume: Boolean,
    /** How far the reader got in a chapter they opened and did not finish, 0 to 1. Zero for a chapter never opened or read. */
    val progressFraction: Double = 0.0,
    /** The download of the chapter, or null when the device has none and none is queued. */
    val download: ChapterDownload? = null,
    /** The reader starred the chapter. */
    val isStarred: Boolean = false,
    /** The chapter's language as the source names it (`en`, `pt-br`), or null. */
    val language: String? = null,
    /** A picture of the chapter, such as a volume's cover, or null. */
    val thumbnail: String? = null,
    /** The id of the episode's season in [ChapterListState.seasons], or null when the list has no seasons. */
    val season: String? = null,
)

/** One season of a video title, or its specials, OVAs or movies, for the chips over the episode list. */
public data class SeasonTab(
    val id: String,
    /** "Season 2", "Specials", or the source's own name for the season. */
    val label: String,
    /** Every episode the source listed in it, before the filters. */
    val count: Int,
    val watched: Int,
)

/** Which way the chapter list runs. */
public enum class ChapterSort {
    NewestFirst,
    OldestFirst,
}

/** What narrows or orders the chapter list. */
public data class ChapterFilters(
    val query: String = "",
    /** Only this scanlation group. Null for all of them. */
    val scanlator: String? = null,
    /** Only chapters in this language. Null for all of them. */
    val language: String? = null,
    val hideRead: Boolean = false,
    val mergeDuplicates: Boolean = false,
    val sort: ChapterSort = ChapterSort.NewestFirst,
    /** The reader chose a grid of cells over rows. It narrows nothing, and is drawn only where the page is wide. */
    val grid: Boolean = false,
) {
    /** Whether anything other than the order narrows the list, so the filter button can show it is on. */
    val isNarrowing: Boolean get() = query.isNotBlank() || scanlator != null || language != null || hideRead || mergeDuplicates
}

/** The Continue or Start button. */
public data class ResumeAction(
    val chapterId: String,
    val chapterTitle: String,
    /** True when the reader has started: "Continue". False reads "Start reading" at the first chapter. */
    val isContinue: Boolean,
    /** Where the reader stopped inside that chapter, 0 to 1, so the button can say "Continue, 45%". Zero for a chapter from the top. */
    val progressFraction: Double = 0.0,
)

/** Whether the title is in the library, and whether adding or removing it is under way. */
public data class SeriesLibraryState(
    val inLibrary: Boolean = false,
    /** A save or a removal is running: the button shows progress and ignores a second tap. */
    val isBusy: Boolean = false,
)

/**
 * The question a save asks when the same title is already saved from another source (the Flutter "Already in your Library"
 * dialog). [owner] is the saved title it was found as, so Link Instead binds this source's copy to that one.
 */
public data class DuplicatePrompt(
    val title: String,
    val owner: SeriesRef,
    /** The name of the source the title is already saved from. */
    val ownerLabel: String,
)

/**
 * The volumes edition of a title that has one (MangaFire lists a title's volumes as a second series). The page offers a Chapters and
 * Volumes switch; while Volumes shows, the chapter state is left as it is, and a volume reads, marks and resumes apart from the
 * chapters because it is stored under the volumes' own id.
 */
public data class VolumesState(
    /** The Volumes side of the switch is chosen. */
    val isShowing: Boolean = false,
    /** The volumes in the order of the chapter list, once they are loaded. */
    val rows: List<ChapterRow> = emptyList(),
    val total: Int = 0,
    val isLoading: Boolean = false,
    /** The volumes could not be loaded: the list offers Try Again. */
    val failed: Boolean = false,
)

/** What the chapter list is doing, separate from the details so a slow list never hides the page. */
public data class ChapterListState(
    /** The chapters that pass the filters, in the chosen order. */
    val rows: List<ChapterRow> = emptyList(),
    /** How many chapters the source listed, before the filters. */
    val total: Int = 0,
    val isLoading: Boolean = false,
    /** A source that sends release dates after the list is still sending them. */
    val isFillingDates: Boolean = false,
    /** The groups that released chapters, most chapters first, for the group filter. */
    val scanlators: List<String> = emptyList(),
    /** The languages the chapters are in, most chapters first, for the language filter. Empty when the source names none. */
    val languages: List<String> = emptyList(),
    /** Whether merging would remove anything, so the switch can say so. */
    val hasDuplicates: Boolean = false,
    /** False for a novel, whose chapters keep the order the source gave. */
    val canSort: Boolean = true,
    /** The seasons of a video title in watching order. Empty when the episodes are one list. */
    val seasons: List<SeasonTab> = emptyList(),
    val error: ScreenError? = null,
)

/** What the reader chose in the duplicate question. */
public enum class DuplicateChoice {
    /** Add it as an entry of its own. */
    AddSeparate,

    /** Bind this source to the title already saved, and add nothing. */
    LinkInstead,

    /** Do nothing. */
    Cancel,
}

/** Where the series page asks the navigation layer to go. */
public sealed interface SeriesDestination {
    /** Opens the reader at a chapter. The reader slice handles it; until then the apps do nothing with it. */
    public data class OpenChapter(
        val chapter: ChapterRef,
    ) : SeriesDestination
}

/** The cover the reader picked for this title instead of the source's. */
public data class CustomCoverState(
    /** The page shows the reader's own cover. */
    val isCustom: Boolean = false,
    /** A cover can be replaced for a saved title, as in Flutter: the picture belongs to the library entry. */
    val canReplace: Boolean = false,
)

/** Everything one series page shows. */
public data class SeriesUiState(
    val phase: SeriesPhase = SeriesPhase.Loading,
    val header: SeriesHeader? = null,
    val synopsisExpanded: Boolean = false,
    /** A tap anywhere on a folded Info card opens it, from the Series Page settings. */
    val tapToExpandInfo: Boolean = true,
    /** The cover banner behind the Info page, or null. */
    val banner: SeriesBanner? = null,
    /** The cover panorama behind the top of the page, or null. It replaces the banner while it is drawn. */
    val panorama: SeriesPanorama? = null,
    /**
     * The page a phone opens on (0 Info, 1 Read), from the Series Page settings, or null until they are read. A screen reads it
     * once, when it opens.
     */
    val openPane: Int? = null,
    val chapters: ChapterListState = ChapterListState(),
    /** The volumes edition, or null when the title has none. */
    val volumes: VolumesState? = null,
    /** The chapters can be downloaded: not a novel, and the downloads exist in this build. */
    val canDownload: Boolean = false,
    /** How many chapters of the title are downloaded now. */
    val downloadedCount: Int = 0,
    /** Every chapter the source listed with what is read, whatever the filters hide. For the tracking card. */
    val trackableChapters: List<TrackableChapter> = emptyList(),
    val filters: ChapterFilters = ChapterFilters(),
    val resume: ResumeAction? = null,
    /** About how long the unread chapters will take ("About 3h left"), or null when the option is off or there is too little reading to go on. */
    val timeLeft: String? = null,
    /** The details the Edit Details sheet opens with, or null until the title is on screen. */
    val details: TitleDetails? = null,
    /** Whether the cover is the reader's own and whether it can be replaced. */
    val customCover: CustomCoverState = CustomCoverState(),
    /** The heart: saved or not. */
    val library: SeriesLibraryState = SeriesLibraryState(),
    /** "Which chapter?" after a Continue that could not be pinned to one chapter. */
    val chapterChoices: ChapterChoices? = null,
    /** "Already in your Library", asked by the heart before it makes a second entry for a title saved from another source. */
    val duplicate: DuplicatePrompt? = null,
    /** A pull to refresh is running over content already on screen. */
    val isRefreshing: Boolean = false,
    /** The details failed and none were kept: the full screen with Retry. A failed refresh over a shown page is [message]. */
    val error: ScreenError? = null,
    /** A one shot notice, such as a refresh that failed over a kept page. Cleared by `MessageShown(id)`. */
    val message: UserMessage? = null,
    val navRequest: NavRequest<SeriesDestination>? = null,
) {
    /**
     * The chapter total the tracking card is told: what the source lists, once it says publishing has ended. A running series has
     * no total yet, so marking up to its latest chapter leaves the tracker on Reading instead of Completed.
     */
    val trackerTotal: Int? get() = chapters.total.takeIf { it > 0 && header?.status == MangaStatus.Completed }
}

/** What the reader can do on a series page. */
public sealed interface SeriesEvent {
    /** Loads again after a failure. */
    public data object Retry : SeriesEvent

    /** Pull to refresh: details and chapters again, skipping the short response cache. */
    public data object Refresh : SeriesEvent

    /** Expands or collapses the synopsis. */
    public data object ToggleSynopsis : SeriesEvent

    /** The reader moved to page [pane] (0 Info, 1 Read). Remembered, so "Last used" can open on it. */
    public data class PaneShown(
        val pane: Int,
    ) : SeriesEvent

    /** Chooses the order of the chapter list and remembers it for every title. */
    public data class SetSort(
        val sort: ChapterSort,
    ) : SeriesEvent

    /** Narrows the list to chapters whose name or number matches. The text lasts for this page only. */
    public data class SearchChapters(
        val text: String,
    ) : SeriesEvent

    /**
     * "Clear filters" of the empty list: empties the search text and the group, as the Flutter session did. The saved hide
     * read and merge switches stay, because neither can empty the list (hide read keeps the chapter the Continue button
     * points at, merging keeps one chapter per number).
     */
    public data object ClearChapterFilters : SeriesEvent

    /** Null shows every group. */
    public data class SelectScanlator(
        val scanlator: String?,
    ) : SeriesEvent

    /** Shows only chapters in one language, or all of them for null. */
    public data class SelectLanguage(
        val language: String?,
    ) : SeriesEvent

    /** Hides the chapters read before the Continue chapter, and remembers the choice for every title. */
    public data class SetHideRead(
        val enabled: Boolean,
    ) : SeriesEvent

    /** Shows one chapter per number, and remembers the choice for every title. */
    public data class SetMergeDuplicates(
        val enabled: Boolean,
    ) : SeriesEvent

    /** Shows the chapters as a grid of cells (where the page is wide) or as rows, and remembers the choice for every title. */
    public data class SetChapterGrid(
        val enabled: Boolean,
    ) : SeriesEvent

    /** Opens the chapter with this id. An id the list does not hold does nothing. */
    public data class OpenChapter(
        val chapterId: String,
    ) : SeriesEvent

    /** The Chapters and Volumes switch: [show] picks Volumes. Ignored for a title with no volumes. */
    public data class SetShowVolumes(
        val show: Boolean,
    ) : SeriesEvent

    /** Loads the volumes again after they failed. */
    public data object RetryVolumes : SeriesEvent

    /** Opens the volume with this id in the reader. An id the list does not hold does nothing. */
    public data class OpenVolume(
        val volumeId: String,
    ) : SeriesEvent

    /** The Continue or Start button. */
    public data object Resume : SeriesEvent

    /** Taps a blurred cover to show it. */
    public data object RevealCover : SeriesEvent

    /** The heart: saves the title, or removes it when it is saved. */
    public data object ToggleLibrary : SeriesEvent

    /** The answer to the duplicate question: save a separate entry, link this source to the saved one, or leave it. */
    public data class ResolveDuplicate(
        val choice: DuplicateChoice,
    ) : SeriesEvent

    /**
     * Saves the Edit Details sheet: a display title (blank for the original) and a content rating that can only be raised (null for
     * the default). Both blank removes the override.
     */
    public data class SaveTitleDetails(
        val title: String,
        val rating: ContentRating?,
    ) : SeriesEvent

    /** Makes the image at [path], a JPEG the platform prepared, the cover of this saved title. The file is moved into place. */
    public data class SetCustomCover(
        val path: String,
    ) : SeriesEvent

    /** The picture the reader chose could not be read as an image. The page says so and keeps the cover it had. */
    public data object CoverPictureFailed : SeriesEvent

    /** Puts back the cover the source sends and deletes the picked one. */
    public data object ResetCover : SeriesEvent

    /** Stars one chapter, or takes its star off. An id the list does not hold does nothing. */
    public data class SetChapterStarred(
        val chapterId: String,
        val starred: Boolean,
    ) : SeriesEvent

    /** Marks one chapter read or unread. */
    public data class SetChapterRead(
        val chapterId: String,
        val read: Boolean,
    ) : SeriesEvent

    /**
     * Marks these chapters read or unread in one write, for a pick of several rows. Ids the list does not hold are left out. It is
     * one event because two events in a row write at the same time, and a store may refuse the second.
     */
    public data class SetChaptersRead(
        val chapterIds: List<String>,
        val read: Boolean,
    ) : SeriesEvent

    /** Marks this chapter and every chapter before it in reading order read ("mark up to here"). */
    public data class MarkReadUpTo(
        val chapterId: String,
    ) : SeriesEvent

    /** Queues the chapters with these ids as downloads. A chapter that is queued or downloaded already is left alone. */
    public data class DownloadChapters(
        val chapterIds: List<String>,
    ) : SeriesEvent

    /** Queues every chapter of the title. */
    public data object DownloadAll : SeriesEvent

    /** Queues every chapter not read yet. */
    public data object DownloadUnread : SeriesEvent

    /** Queues the next [count] unread chapters. */
    public data class DownloadNext(
        val count: Int,
    ) : SeriesEvent

    /** Deletes the downloads of these chapters, or cancels the ones still queued. */
    public data class DeleteDownloads(
        val chapterIds: List<String>,
    ) : SeriesEvent

    /** Deletes every download of the title. */
    public data object DeleteAllDownloads : SeriesEvent

    /** Marks every chapter the list holds read. */
    public data object MarkAllRead : SeriesEvent

    /** Marks every chapter of the title unread. */
    public data object MarkAllUnread : SeriesEvent

    /** The reader picked a chapter in the "Which chapter?" question. */
    public data class ChooseChapter(
        val chapterId: String,
    ) : SeriesEvent

    /** Closes the chapter question without choosing. */
    public data object DismissChapterChoices : SeriesEvent

    /** The view showed the message with this id once. */
    public data class MessageShown(
        val id: Long,
    ) : SeriesEvent

    /** The view performed the navigation request with this id. */
    public data class NavHandled(
        val id: Long,
    ) : SeriesEvent
}
