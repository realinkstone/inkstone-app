package moe.boundless.feature.library

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySortKey

/** What the reader can do on the Library tab. A title is named by its [LibraryCard.key]. */
public sealed interface LibraryEvent {
    // The rail, the chips and the search

    /** Picks a tab of the rail. */
    public data class SelectTab(
        val id: String,
    ) : LibraryEvent

    /** The search field was submitted or its text settled. Matches the title ignoring case. */
    public data class Search(
        val text: String,
    ) : LibraryEvent

    /** Asks for the first titles of the other chips, so a sideways swipe can show the next chip beside the one in front. */
    public data object PreviewChips : LibraryEvent

    /** Picks the progress chip. */
    public data class SetProgressFilter(
        val filter: LibraryProgressFilter,
    ) : LibraryEvent

    /** Adds a source to the source filter, or takes it out. */
    public data class ToggleSource(
        val sourceId: String,
    ) : LibraryEvent

    /** Adds a status to the status filter, or takes it out. */
    public data class ToggleStatus(
        val status: MangaStatus,
    ) : LibraryEvent

    /** Opens Edit Details for the one selected title. Nothing happens unless exactly one title is selected. */
    public data object EditDetails : LibraryEvent

    /** Saves the Edit Details sheet: a display title (blank for the original) and a rating that can only be raised (null for none). */
    public data class SaveDetails(
        val title: String,
        val rating: ContentRating?,
    ) : LibraryEvent

    /** Closes the Edit Details sheet without saving. */
    public data object DismissDetails : LibraryEvent

    /** The Bookmarked filter: only titles with a starred chapter. It lasts for this visit. */
    public data class SetBookmarkedOnly(
        val enabled: Boolean,
    ) : LibraryEvent

    /** The Type filter. It persists across visits. */
    public data class SetContentType(
        val type: LibraryContentType,
    ) : LibraryEvent

    /** Clears the facets, the chip, the search and the Type filter, as the Flutter empty state and Filters sheet reset do. */
    public data object ClearFilters : LibraryEvent

    // Sort and look

    /** Tapping a sort: a new key starts ascending, the key already in force reverses (random has no direction). */
    public data class SetSort(
        val key: LibrarySortKey,
    ) : LibraryEvent

    /** Chooses grid or list. It is saved. */
    public data class SetDisplayMode(
        val mode: LibraryDisplayMode,
    ) : LibraryEvent

    /** Chooses the size of the grid cells. It is saved. */
    public data class SetDensity(
        val density: LibraryGridDensity,
    ) : LibraryEvent

    /** Chooses which badges a card shows. It is saved. */
    public data class SetBadges(
        val badges: LibraryBadges,
    ) : LibraryEvent

    /** Chooses how progress is shown on a card. It is saved. */
    public data class SetProgressReadout(
        val readout: LibraryProgressReadout,
    ) : LibraryEvent

    // Loading

    /** The grid is near its end. Ignored while a page is in flight or after the last page. */
    public data object LoadMore : LibraryEvent

    /** After a failed first page or a failed later page. */
    public data object Retry : LibraryEvent

    /** Pull to refresh: runs the update check, silently. */
    public data object Refresh : LibraryEvent

    /** The Check for Updates button: runs the check and reports the result in a message. */
    public data object CheckForUpdates : LibraryEvent

    // Titles

    /** Opens the page of a title. */
    public data class OpenTitle(
        val key: String,
    ) : LibraryEvent

    /** A card of the Continue rail: opens the chapter to continue at. */
    public data class Resume(
        val key: String,
    ) : LibraryEvent

    /** Taps a blurred cover to show it, for the rest of the screen. */
    public data class RevealCover(
        val key: String,
    ) : LibraryEvent

    /** Answers the chapter question with a chapter. */
    public data class ChooseChapter(
        val chapterId: String,
    ) : LibraryEvent

    /** Closes the chapter question without choosing. */
    public data object DismissChapterChoices : LibraryEvent

    // Selection and bulk actions

    /** A long press: enters selection mode with this title picked, or toggles it when already in selection mode. */
    public data class StartSelection(
        val key: String,
    ) : LibraryEvent

    /** Picks a title, or unpicks it, in selection mode. */
    public data class ToggleSelected(
        val key: String,
    ) : LibraryEvent

    /** Picks every title the list holds. */
    public data object SelectAll : LibraryEvent

    /** Picks the titles that are not picked and unpicks the others. */
    public data object InvertSelection : LibraryEvent

    /** Unpicks every title and leaves selection mode. Back sends it first (design 12.6). */
    public data object ClearSelection : LibraryEvent

    /** Removes the picked titles from the library. The view confirms first. */
    public data object RemoveSelected : LibraryEvent

    /** Asks the view to open the assignment sheet for the picked titles. */
    public data object MoveSelectedToCategory : LibraryEvent

    /** Asks the view to open the "Migrate to" sheet for the picked titles. */
    public data object MigrateSelected : LibraryEvent

    /** The Library health banner's Migrate: the sheet for every title on a source that is not installed. */
    public data object MigrateMissing : LibraryEvent

    /** The Library health banner's Dismiss: it stays away until the set of missing sources changes. */
    public data object DismissHealth : LibraryEvent

    /** Marks every chapter of the picked titles read. */
    public data object MarkSelectedRead : LibraryEvent

    /** Marks every chapter of the picked titles unread. */
    public data object MarkSelectedUnread : LibraryEvent

    /** Pins the picked titles, or unpins them when they are all pinned already. */
    public data object TogglePinSelected : LibraryEvent

    /** Opens Manage Categories. */
    public data object OpenCategories : LibraryEvent

    /** Opens the Library Updates settings page. */
    public data object OpenUpdateSettings : LibraryEvent

    /** Opens the Missing Sources page: what the Library has titles of and this device lacks, and what the repositories offer for it. */
    public data object FindMissingSources : LibraryEvent

    /** Opens Merge Duplicates, which joins the titles that are one book. */
    public data object OpenMergeDuplicates : LibraryEvent

    // Visibility. The holder refreshes its pages on a library change only while the screen is started.

    /** The screen is shown (Android: the lifecycle reached started; Apple: the view appeared). After a stop it refreshes once. */
    public data object ScreenStarted : LibraryEvent

    /** The screen is hidden or another screen is on top of it. Library changes are then noted and not acted on. */
    public data object ScreenStopped : LibraryEvent

    // One shot results

    /** The view showed message [id] once. */
    public data class MessageShown(
        val id: Long,
    ) : LibraryEvent

    /** The view acted on navigation request [id]. */
    public data class NavHandled(
        val id: Long,
    ) : LibraryEvent
}
