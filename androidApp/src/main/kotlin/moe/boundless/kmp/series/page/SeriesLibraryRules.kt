package moe.boundless.kmp.series.page

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesLibraryState
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.kmp.R
import moe.boundless.kmp.series.SeriesTags

/** What the heart of the top bar shows (design section 5.4). */
@Immutable
internal data class HeartModel(
    /** False while there is nothing to save or remove. */
    val visible: Boolean,
    /** The title is in the library. */
    val checked: Boolean,
    /** A second tap while a save or a removal runs does nothing, so the button says so. */
    val enabled: Boolean,
    /** A save or a removal is running: progress instead of the heart. */
    val busy: Boolean,
    /** What a screen reader says about the button: the action a tap would do, or that the library is being updated. */
    @StringRes val descriptionRes: Int,
)

/**
 * The heart for a page in [phase] with [library]. It shows on a ready page, which can save the title, and on any page of a saved
 * title, which can remove it (the holder allows a removal from every phase). A blocked or unavailable page of an unsaved title has
 * nothing to save and shows none.
 */
internal fun heartModel(
    phase: SeriesPhase,
    library: SeriesLibraryState,
): HeartModel =
    HeartModel(
        visible = phase == SeriesPhase.Ready || library.inLibrary,
        checked = library.inLibrary,
        enabled = !library.isBusy,
        busy = library.isBusy,
        descriptionRes =
            when {
                library.isBusy -> R.string.series_heart_busy
                library.inLibrary -> R.string.series_heart_remove
                else -> R.string.series_heart_add
            },
    )

/** The two confirmed bulk edits of the overflow menu. */
internal enum class BulkMark(
    @StringRes val titleRes: Int,
    @StringRes val messageRes: Int,
    @StringRes val confirmRes: Int,
) {
    Read(R.string.series_bulk_read_title, R.string.series_bulk_read_message, R.string.series_bulk_read_confirm),
    Unread(R.string.series_bulk_unread_title, R.string.series_bulk_unread_message, R.string.series_bulk_unread_confirm),
    ;

    /** The event the confirmation sends. */
    fun event(): SeriesEvent = if (this == Read) SeriesEvent.MarkAllRead else SeriesEvent.MarkAllUnread
}

/** The items of the overflow menu, in the order they show. */
internal enum class SeriesMenuAction(
    @StringRes val labelRes: Int,
    val tag: String,
) {
    Categories(R.string.series_menu_categories, SeriesTags.MENU_CATEGORIES),
    MarkAllRead(R.string.series_menu_mark_all_read, SeriesTags.MENU_MARK_ALL_READ),
    MarkAllUnread(R.string.series_menu_mark_all_unread, SeriesTags.MENU_MARK_ALL_UNREAD),
    EditDetails(R.string.series_menu_edit_details, SeriesTags.MENU_EDIT_DETAILS),
    Cover(R.string.series_menu_cover, SeriesTags.MENU_COVER),
    Export(R.string.series_menu_export, SeriesTags.MENU_EXPORT),
    Migrate(R.string.series_menu_migrate, SeriesTags.MENU_MIGRATE),
    Sources(R.string.series_menu_sources, SeriesTags.MENU_SOURCES),
    ;

    /** The bulk edit this item asks to confirm, or null for the items that open a sheet. */
    fun bulk(): BulkMark? =
        when (this) {
            Categories, EditDetails, Cover, Export, Migrate, Sources -> null
            MarkAllRead -> BulkMark.Read
            MarkAllUnread -> BulkMark.Unread
        }
}

/** Whether the overflow menu shows, and which of its items can be used. */
@Immutable
internal data class SeriesMenuModel(
    val visible: Boolean,
    /** Shelves hold saved titles only, and the assignment skips a title that is not saved. */
    val categoriesEnabled: Boolean,
    /** Both bulk edits need the chapters the source listed. */
    val bulkEnabled: Boolean,
    /** Migrating moves a saved title to another source's copy of it, so the title must be saved and not a file. */
    val migrateEnabled: Boolean = false,
    /** The title is saved, or is a copy linked to a saved title, so it has sources to show. */
    val sourcesEnabled: Boolean = false,
    /** The details of the title are on screen, so Edit Details has something to start from. */
    val detailsEnabled: Boolean = false,
    /** Opens Share With a Friend; null hides the item (a file, a signed out reader or a Restricted title). */
    val onShare: (() -> Unit)? = null,
) {
    /** Whether [action] can be used now. */
    fun enabled(action: SeriesMenuAction): Boolean =
        when (action) {
            SeriesMenuAction.Categories -> categoriesEnabled
            SeriesMenuAction.MarkAllRead, SeriesMenuAction.MarkAllUnread -> bulkEnabled
            SeriesMenuAction.Export, SeriesMenuAction.Cover -> true
            SeriesMenuAction.EditDetails -> detailsEnabled
            SeriesMenuAction.Migrate -> migrateEnabled
            SeriesMenuAction.Sources -> sourcesEnabled
        }
}

/** The menu for [state] under [body]: on a ready page only, since the actions are about the title and its chapters. */
internal fun seriesMenuModel(
    state: SeriesUiState,
    body: SeriesBody,
    canMigrate: Boolean = true,
    hasSources: Boolean = false,
    onShare: (() -> Unit)? = null,
): SeriesMenuModel =
    SeriesMenuModel(
        visible = body is SeriesBody.Ready,
        categoriesEnabled = state.library.inLibrary && !state.library.isBusy,
        bulkEnabled = state.chapters.total > 0,
        migrateEnabled = canMigrate && state.library.inLibrary && !state.library.isBusy,
        sourcesEnabled = hasSources,
        detailsEnabled = state.details != null,
        onShare = onShare,
    )
