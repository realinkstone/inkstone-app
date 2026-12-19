package moe.boundless.core.preferences.backup

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.library.CardProgressStyle
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.core.model.library.PosterBadgeKind
import moe.boundless.core.model.reader.PageThumbAspect
import moe.boundless.core.model.reader.PageThumbSize
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchMatchScope

/** The Dart `name` of each entry of an enum, so a name this build does not know reads as [default]. */
internal class StoredNames<E : Enum<E>>(
    private val pairs: List<Pair<E, String>>,
) {
    private val byName: Map<String, E> = pairs.associate { (value, name) -> name to value }

    /** The name [value] has in a file. */
    fun of(value: E): String = pairs.first { it.first == value }.second

    /** The entry stored as [name], or [default] for no name or one this build does not know. */
    fun read(
        name: String?,
        default: E,
    ): E = name?.let(byName::get) ?: default

    /** Whether every entry of [entries] has a name, which a test holds the lists to when an enum grows. */
    fun covers(entries: List<E>): Boolean = entries.all { entry -> pairs.any { it.first == entry } } && pairs.size == entries.size
}

/** Every enum name pair the adapters use, in one place. The Flutter names are the Dart enum `name`s. */
internal object BlobNames {
    val librarySort =
        StoredNames(
            listOf(
                LibrarySortKey.Title to "title",
                LibrarySortKey.DateAdded to "dateAdded",
                LibrarySortKey.LastRead to "lastRead",
                LibrarySortKey.ChapterCount to "chapterCount",
                LibrarySortKey.TrackerScore to "trackerScore",
                LibrarySortKey.LatestUpdated to "latestUpdated",
                LibrarySortKey.Random to "random",
                LibrarySortKey.UnreadCount to "unreadCount",
                LibrarySortKey.ReadingProgress to "readingProgress",
                LibrarySortKey.NewChapters to "newChapters",
            ),
        )

    val libraryDisplay =
        StoredNames(
            listOf(
                LibraryDisplayMode.Grid to "grid",
                LibraryDisplayMode.List to "list",
                LibraryDisplayMode.CompactGrid to "compactGrid",
                LibraryDisplayMode.DetailedList to "detailedList",
            ),
        )

    val libraryDensity =
        StoredNames(
            listOf(
                LibraryGridDensity.Compact to "compact",
                LibraryGridDensity.Medium to "medium",
                LibraryGridDensity.Large to "large",
            ),
        )

    val cardProgressStyle =
        StoredNames(
            listOf(
                CardProgressStyle.BottomBar to "bottomBar",
                CardProgressStyle.CircularBadge to "circularBadge",
            ),
        )

    val posterBadgeKind =
        StoredNames(
            listOf(
                PosterBadgeKind.ContentRating to "contentRating",
                PosterBadgeKind.ReadingStatus to "readingStatus",
                PosterBadgeKind.NewChapters to "newChapters",
                PosterBadgeKind.UnreadCount to "unreadCount",
                PosterBadgeKind.DownloadedCount to "downloadedCount",
                PosterBadgeKind.Pinned to "pinned",
                PosterBadgeKind.TrackerScore to "trackerScore",
                PosterBadgeKind.Source to "source",
                PosterBadgeKind.InLibrary to "inLibrary",
            ),
        )

    val posterBadgeCorner =
        StoredNames(
            listOf(
                PosterBadgeCorner.TopLeft to "topLeft",
                PosterBadgeCorner.TopRight to "topRight",
                PosterBadgeCorner.BottomLeft to "bottomLeft",
                PosterBadgeCorner.BottomRight to "bottomRight",
            ),
        )

    val libraryReadout =
        StoredNames(
            listOf(
                LibraryProgressReadout.None to "none",
                LibraryProgressReadout.PercentRead to "percentRead",
                LibraryProgressReadout.PercentLeft to "percentLeft",
                LibraryProgressReadout.ChaptersRead to "chaptersRead",
                LibraryProgressReadout.ChaptersLeft to "chaptersLeft",
            ),
        )

    val historySort =
        StoredNames(
            listOf(
                HistorySortOrder.LastRead to "lastRead",
                HistorySortOrder.OldestRead to "oldestRead",
                HistorySortOrder.TitleAscending to "titleAscending",
                HistorySortOrder.TitleDescending to "titleDescending",
                HistorySortOrder.Progress to "progress",
            ),
        )

    val searchScope =
        StoredNames(
            listOf(
                SearchMatchScope.All to "all",
                SearchMatchScope.Title to "title",
                SearchMatchScope.Author to "author",
                SearchMatchScope.Tag to "tag",
            ),
        )

    val searchKind =
        StoredNames(
            listOf(
                SearchContentKind.All to "all",
                SearchContentKind.Comics to "comics",
                SearchContentKind.Novels to "novels",
            ),
        )

    val thumbSize =
        StoredNames(
            listOf(
                PageThumbSize.Small to "small",
                PageThumbSize.Medium to "medium",
                PageThumbSize.Large to "large",
            ),
        )

    val thumbAspect =
        StoredNames(
            listOf(
                PageThumbAspect.Tall to "tall",
                PageThumbAspect.Portrait to "portrait",
                PageThumbAspect.Square to "square",
            ),
        )

    val contentAction =
        StoredNames(
            listOf(
                ContentAction.Show to "show",
                ContentAction.Blur to "blur",
                ContentAction.Hide to "hide",
            ),
        )

    val contentRating =
        StoredNames(
            listOf(
                ContentRating.Unknown to "unknown",
                ContentRating.Mature to "mature",
                ContentRating.Restricted to "restricted",
            ),
        )
}
