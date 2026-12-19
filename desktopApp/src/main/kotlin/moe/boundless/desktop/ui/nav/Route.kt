package moe.boundless.desktop.ui.nav

/**
 * The pages pushed over the tabs, one for each route of the Android app (`androidApp/.../navigation/Routes.kt`), named without the
 * `Dest` ending. A route is plain data: the screen that draws it gets its state holder from the object graph with these values as
 * parameters. A pushed page covers the sidebar, as on every other platform.
 */
internal sealed interface Route {
    /** One source's browse feed. */
    data class SourceBrowse(
        val sourceId: String,
    ) : Route

    /** The full grid of the merged catalogue, ordered by the name of a `CatalogOrder` and narrowed to [tag] (blank for none). */
    data class CatalogueGrid(
        val order: String,
        val tag: String = "",
    ) : Route

    /** A title's page. */
    data class Series(
        val sourceId: String,
        val mangaId: String,
    ) : Route

    /** The migration page: [titleKeys] are the library keys of the titles, one per line, and [targetId] is the source they move to. */
    data class Migration(
        val titleKeys: String,
        val targetId: String,
        val matchTarget: Boolean = false,
    ) : Route

    data object Categories : Route

    data object MissingSources : Route

    data object MergeDuplicates : Route

    data object LibraryUpdates : Route

    /** The installed sources and the saved repositories. [prefillRepoUrl] fills the add field when a link carried an address. */
    data class Sources(
        val prefillRepoUrl: String? = null,
    ) : Route

    /** The catalog of the repository at [url]. */
    data class RepoCatalog(
        val url: String,
    ) : Route

    data class SourceSettings(
        val sourceId: String,
    ) : Route

    data object NavigationSettings : Route

    data object ContentSettings : Route

    data object SourcePreferences : Route

    data object AccountSync : Route

    data object Profile : Route

    /** The chapters the library gained: opened from the Library menu and from More. */
    data object Updates : Route

    data object Upcoming : Route

    data object UpcomingSettings : Route

    data object Stats : Route

    data object Downloads : Route

    data object DownloadQueue : Route

    data object Tracking : Route

    /** The whole list of the reader at one tracker; [tracker] is its stored name. */
    data class TrackerLibrary(
        val tracker: String,
    ) : Route

    data object LocalFiles : Route

    data object Servers : Route

    data object Storage : Route

    data object Notifications : Route

    data object LibraryCards : Route

    data object CardBadges : Route

    data object SeriesPage : Route

    data object Network : Route

    data object SettingsSearch : Route

    data object ErrorLog : Route

    data object SourceSafety : Route

    data object ParentalControls : Route

    data object AppLock : Route

    data object Backup : Route

    data object Moderation : Route

    /** The Text Replacement rules of the novel reader. */
    data object TextReplacement : Route

    /** The reader at one chapter. */
    data class Reader(
        val sourceId: String,
        val mangaId: String,
        val chapterId: String,
    ) : Route

    /** The Reading settings page. [kind] is the name of the reader kind, `Comics` or `Novels`. */
    data class ReadingSettings(
        val kind: String = "Comics",
    ) : Route

    data class Comments(
        val sourceId: String,
        val mangaId: String,
        val chapterId: String,
    ) : Route

    /** The comments of the thread a shared link names, read by its id alone. */
    data class ThreadComments(
        val threadId: String,
    ) : Route
}
