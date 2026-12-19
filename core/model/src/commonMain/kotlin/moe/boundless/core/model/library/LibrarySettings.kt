package moe.boundless.core.model.library

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules

/** How the Library draws its titles. The names match the Flutter `LibraryDisplayMode`. */
public enum class LibraryDisplayMode {
    Grid,
    List,
    CompactGrid,
    DetailedList,
}

/** How large the covers of the grid are. */
public enum class LibraryGridDensity {
    Compact,
    Medium,
    Large,
}

/** What a card says about reading progress, counted by chapter. */
public enum class LibraryProgressReadout {
    None,
    PercentRead,
    PercentLeft,
    ChaptersRead,
    ChaptersLeft,
}

/** How the progress of a title is drawn on its card: a bar along the foot of the cover, or a round badge. */
public enum class CardProgressStyle {
    BottomBar,
    CircularBadge,
}

/** The look of the Continue Reading row above the Library: cards with a resume button, large covers, or the original row of small covers. */
public enum class ContinueRailStyle {
    Cards,
    Covers,
    Compact,
}

/** Every badge a cover can carry (the Flutter `PosterBadgeKind`, in its order). */
public enum class PosterBadgeKind {
    ContentRating,
    ReadingStatus,
    NewChapters,
    UnreadCount,
    DownloadedCount,
    Pinned,
    TrackerScore,
    Source,
    InLibrary,
}

/** The corner of a cover a badge sits in. Left and right follow the reading direction of the layout. */
public enum class PosterBadgeCorner {
    TopLeft,
    TopRight,
    BottomLeft,
    BottomRight,
}

/**
 * Which badges a cover card carries and where each one sits. [corners] holds only what the reader moved, so a kind that is not in it
 * sits where [defaultCorner] says, and a later change of a default reaches everyone who never touched it.
 */
public data class LibraryBadges(
    val contentRating: Boolean = true,
    val readingStatus: Boolean = true,
    val newChapters: Boolean = true,
    val unreadCount: Boolean = true,
    val downloadedCount: Boolean = true,
    /** The score from the reader's tracker, when a title has one. Off until the reader asks for it. */
    val trackerScore: Boolean = false,
    /** The name of the source a Library title comes from. Off until the reader asks for it. */
    val source: Boolean = false,
    /** Marks Browse and Search covers of titles already saved. */
    val inLibrary: Boolean = true,
    val corners: Map<PosterBadgeKind, PosterBadgeCorner> = emptyMap(),
) {
    /** The corner [kind] sits in: the reader's choice, else its default. */
    public fun cornerOf(kind: PosterBadgeKind): PosterBadgeCorner = corners[kind] ?: defaultCorner(kind)

    /** Whether any badge was moved from its default corner. */
    public val hasCustomCorners: Boolean get() = corners.isNotEmpty()

    /** A copy with [kind] moved to [corner]; moving it back to its default forgets the choice. */
    public fun withCorner(
        kind: PosterBadgeKind,
        corner: PosterBadgeCorner,
    ): LibraryBadges = copy(corners = if (corner == defaultCorner(kind)) corners - kind else corners + (kind to corner))

    /** Whether [kind]'s switch is on. The pin has none: a pinned title always shows it. */
    public fun isOn(kind: PosterBadgeKind): Boolean =
        when (kind) {
            PosterBadgeKind.ContentRating -> contentRating
            PosterBadgeKind.ReadingStatus -> readingStatus
            PosterBadgeKind.NewChapters -> newChapters
            PosterBadgeKind.UnreadCount -> unreadCount
            PosterBadgeKind.DownloadedCount -> downloadedCount
            PosterBadgeKind.Pinned -> true
            PosterBadgeKind.TrackerScore -> trackerScore
            PosterBadgeKind.Source -> source
            PosterBadgeKind.InLibrary -> inLibrary
        }

    /** A copy with [kind]'s switch set. The pin has none, so it changes nothing. */
    public fun withOn(
        kind: PosterBadgeKind,
        on: Boolean,
    ): LibraryBadges =
        when (kind) {
            PosterBadgeKind.ContentRating -> copy(contentRating = on)
            PosterBadgeKind.ReadingStatus -> copy(readingStatus = on)
            PosterBadgeKind.NewChapters -> copy(newChapters = on)
            PosterBadgeKind.UnreadCount -> copy(unreadCount = on)
            PosterBadgeKind.DownloadedCount -> copy(downloadedCount = on)
            PosterBadgeKind.Pinned -> this
            PosterBadgeKind.TrackerScore -> copy(trackerScore = on)
            PosterBadgeKind.Source -> copy(source = on)
            PosterBadgeKind.InLibrary -> copy(inLibrary = on)
        }

    /** Whether the unread count shows beside new chapters: when both land in one corner, new chapters win it. */
    public fun unreadSharesCornerWithNew(): Boolean = cornerOf(PosterBadgeKind.NewChapters) == cornerOf(PosterBadgeKind.UnreadCount)

    /** Where each badge sits until the reader moves it (the Flutter `kDefaultBadgeCorners`). */
    public companion object {
        public fun defaultCorner(kind: PosterBadgeKind): PosterBadgeCorner =
            when (kind) {
                PosterBadgeKind.ReadingStatus, PosterBadgeKind.Pinned -> PosterBadgeCorner.TopLeft
                PosterBadgeKind.DownloadedCount, PosterBadgeKind.TrackerScore -> PosterBadgeCorner.TopRight
                PosterBadgeKind.ContentRating, PosterBadgeKind.Source -> PosterBadgeCorner.BottomLeft
                PosterBadgeKind.NewChapters, PosterBadgeKind.UnreadCount, PosterBadgeKind.InLibrary -> PosterBadgeCorner.BottomRight
            }
    }
}

/** The Library tab's own preferences (the Flutter `LibraryPreferencesStore` and `LibraryBrowsingPreferencesStore`). */
public data class LibrarySettings(
    val sort: LibrarySort = LibrarySort(),
    val displayMode: LibraryDisplayMode = LibraryDisplayMode.Grid,
    val density: LibraryGridDensity = LibraryGridDensity.Medium,
    val badges: LibraryBadges = LibraryBadges(),
    val progressReadout: LibraryProgressReadout = LibraryProgressReadout.None,
    val progressStyle: CardProgressStyle = CardProgressStyle.BottomBar,
    /** A line under each Library title with its status, chapter count and tracker score. */
    val showExtraCardInfo: Boolean = false,
    /** Multiplies the tile width of the Browse and Search grids, from [MIN_BROWSE_SCALE] to [MAX_BROWSE_SCALE]. */
    val browseGridScale: Float = DEFAULT_BROWSE_SCALE,
    val continueRailStyle: ContinueRailStyle = ContinueRailStyle.Cards,
    /** Whether the category and progress chip rows are shown. */
    val showFilterChips: Boolean = true,
    /** The Type filter. It persists, the other facets do not. */
    val contentType: LibraryContentType = LibraryContentType.All,
    val showContinueRail: Boolean = true,
    /** Whether the rail offers an All chip when a category is shown. */
    val showAllTab: Boolean = true,
    /** The set of missing sources whose Library health banner the reader dismissed, so it returns only when the set changes. */
    val dismissedHealthKey: String? = null,
    /** Whether saving a title already saved from another source asks first (the Flutter `warnOnDuplicateAdd`). */
    val warnOnDuplicateAdd: Boolean = true,
    /** Sharpen low resolution covers with the on device upscaler, once each in the background. Off by default: it costs battery and storage. */
    val upscaleCovers: Boolean = false,
    /** Start the Library on Downloaded when the device has no connection and something is downloaded (see [OfflineStart]). */
    val openDownloadedWhenOffline: Boolean = true,
) {
    /** The range and default of the Browse and Search grid scale (the Flutter `kBrowseGridScaleMin` and `Max`). */
    public companion object {
        public const val MIN_BROWSE_SCALE: Float = 0.6f
        public const val MAX_BROWSE_SCALE: Float = 1.5f
        public const val DEFAULT_BROWSE_SCALE: Float = 1.0f

        /** [scale] held to the range, and 1 for a value that is not a number. */
        public fun clampBrowseScale(scale: Float): Float =
            if (scale.isNaN()) DEFAULT_BROWSE_SCALE else scale.coerceIn(MIN_BROWSE_SCALE, MAX_BROWSE_SCALE)
    }
}

/** The History tab's preferences (the Flutter `HistoryPreferencesStore`). */
public data class HistorySettings(
    val sortOrder: HistorySortOrder = HistorySortOrder.LastRead,
    /** Whether the two date orders put Today, Yesterday and the rest as headers. */
    val groupByDate: Boolean = true,
    /** Start History on Downloaded when the device has no connection and something is downloaded (see [OfflineStart]). */
    val openDownloadedWhenOffline: Boolean = true,
)

/** The Library Updates settings (the Flutter `LibraryUpdatePreferencesStore`, same names and defaults). */
public data class LibraryUpdateSettings(
    val autoCheckEnabled: Boolean = false,
    val checkIntervalHours: Int = DEFAULT_INTERVAL_HOURS,
    val notifyOnNewChapters: Boolean = true,
    val perTitleNotifications: Boolean = false,
    val hideNotificationContent: Boolean = false,
    val skipCompletedTitles: Boolean = false,
    val skipUnreadTitles: Boolean = false,
    val wifiOnly: Boolean = false,
    val unmeteredOnly: Boolean = false,
    val smartSkip: Boolean = false,
    val excludeUncategorized: Boolean = false,
) {
    /** The default of the check interval. */
    public companion object {
        /** Twelve hours, as in the Flutter app. */
        public const val DEFAULT_INTERVAL_HOURS: Int = 12
    }
}

/**
 * What to do with a saved title of each rating **on the Library surface**. The Flutter store keeps these apart from the
 * browse actions, so a reader can browse with mature titles blurred and keep the ones already saved shown. The defaults
 * are the same as the browse ones.
 */
public data class LibraryContentSettings(
    val unknownAction: ContentAction = ContentAction.Show,
    val matureAction: ContentAction = ContentAction.Blur,
    val restrictedAction: ContentAction = ContentAction.Hide,
) {
    /** A copy with the action for [rating] replaced by [action]. */
    public fun withAction(
        rating: ContentRating,
        action: ContentAction,
    ): LibraryContentSettings =
        when (rating) {
            ContentRating.Unknown -> copy(unknownAction = action)
            ContentRating.Mature -> copy(matureAction = action)
            ContentRating.Restricted -> copy(restrictedAction = action)
        }
}

/**
 * These rules with the three configured actions of the Library surface in place of the browse ones. The two floors (a
 * restricted title is hidden until unlocked, a mature title until signed in) and the source rating floor stay as they are,
 * because they do not depend on the surface.
 */
public fun ContentRules.forLibrary(library: LibraryContentSettings): ContentRules =
    copy(
        settings =
            settings.copy(
                unknownAction = library.unknownAction,
                matureAction = library.matureAction,
                restrictedAction = library.restrictedAction,
            ),
    )
