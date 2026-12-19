package moe.boundless.feature.settings.cards

import moe.boundless.core.model.library.CardProgressStyle
import moe.boundless.core.model.library.ContinueRailStyle
import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.core.model.library.PosterBadgeKind

/** What the two pages offer. A setting that no screen draws yet is not offered, so a switch never does nothing. All are drawn now. */
public object CardSettingsOffers {
    public const val IN_LIBRARY_MARK: Boolean = true
    public const val RAIL_STYLES: Boolean = true
    public const val BROWSE_GRID_SIZE: Boolean = true
}

/** Everything the Card Badges page shows: which badges a cover carries, where each sits, and the extra line under a title. */
public data class CardBadgesUiState(
    val isLoaded: Boolean = false,
    val badges: LibraryBadges = LibraryBadges(),
    val showExtraCardInfo: Boolean = false,
) {
    /** The badges that have a switch, in the order the page lists them. The pin has none: a pinned title always shows it. */
    public val switchKinds: List<PosterBadgeKind> get() = SWITCH_KINDS

    /** Where each kind sits now, for the Corners section. */
    public fun cornerOf(kind: PosterBadgeKind): PosterBadgeCorner = badges.cornerOf(kind)

    /** Every badge kind in the order the Corners section lists them. */
    public val cornerKinds: List<PosterBadgeKind> get() =
        PosterBadgeKind.entries.filter {
            it != PosterBadgeKind.InLibrary ||
                CardSettingsOffers.IN_LIBRARY_MARK
        }

    private companion object {
        val SWITCH_KINDS =
            listOfNotNull(
                PosterBadgeKind.ContentRating,
                PosterBadgeKind.ReadingStatus,
                PosterBadgeKind.NewChapters,
                PosterBadgeKind.UnreadCount,
                PosterBadgeKind.DownloadedCount,
                PosterBadgeKind.TrackerScore,
                PosterBadgeKind.Source,
                PosterBadgeKind.InLibrary.takeIf { CardSettingsOffers.IN_LIBRARY_MARK },
            )
    }
}

/** What the reader can do on the Card Badges page. */
public sealed interface CardBadgesEvent {
    public data class SetBadge(
        val kind: PosterBadgeKind,
        val on: Boolean,
    ) : CardBadgesEvent

    public data class SetCorner(
        val kind: PosterBadgeKind,
        val corner: PosterBadgeCorner,
    ) : CardBadgesEvent

    /** Puts every badge back in its default corner. */
    public data object ResetCorners : CardBadgesEvent

    public data class SetExtraInfo(
        val on: Boolean,
    ) : CardBadgesEvent
}

/** Everything the Library Cards page shows: the layout of the Library, what a card says about progress, and the Browse grid. */
public data class LibraryCardsUiState(
    val isLoaded: Boolean = false,
    val displayMode: LibraryDisplayMode = LibraryDisplayMode.Grid,
    val density: LibraryGridDensity = LibraryGridDensity.Medium,
    val progressReadout: LibraryProgressReadout = LibraryProgressReadout.None,
    val progressStyle: CardProgressStyle = CardProgressStyle.BottomBar,
    /** The rail's style, or null while the rail is off (the same switch as Show Continue Reading). */
    val continueRail: ContinueRailStyle? = ContinueRailStyle.Cards,
    /** The style the rail returns to when it is switched back on. */
    val railStyleKept: ContinueRailStyle = ContinueRailStyle.Cards,
    val browseGridScale: Float = 1.0f,
    /** Whether saving a title already saved from another source asks first. */
    val warnOnDuplicateAdd: Boolean = true,
    /** Start the Library on Downloaded when the device has no connection and something is downloaded. */
    val openDownloadedWhenOffline: Boolean = true,
    /** Sharpen low resolution covers with the on device upscaler. */
    val upscaleCovers: Boolean = false,
    /** This device can run the upscaler, so the switch is offered. */
    val offersUpscale: Boolean = false,
) {
    /** The Progress Style choice only means something while a readout is on. */
    public val showsProgressStyle: Boolean get() = progressReadout != LibraryProgressReadout.None

    /** Whether the Continue Reading style choice is offered. */
    public val offersRailStyles: Boolean get() = CardSettingsOffers.RAIL_STYLES

    /** Whether the Browse and Search grid size is offered. */
    public val offersBrowseSize: Boolean get() = CardSettingsOffers.BROWSE_GRID_SIZE
}

/** What the reader can do on the Library Cards page. */
public sealed interface LibraryCardsEvent {
    public data class SetDisplayMode(
        val mode: LibraryDisplayMode,
    ) : LibraryCardsEvent

    public data class SetDensity(
        val density: LibraryGridDensity,
    ) : LibraryCardsEvent

    public data class SetReadout(
        val readout: LibraryProgressReadout,
    ) : LibraryCardsEvent

    public data class SetProgressStyle(
        val style: CardProgressStyle,
    ) : LibraryCardsEvent

    /** Picks the rail's style, or null to switch the rail off. */
    public data class SetRail(
        val style: ContinueRailStyle?,
    ) : LibraryCardsEvent

    public data class SetBrowseScale(
        val scale: Float,
    ) : LibraryCardsEvent

    public data class SetWarnOnDuplicateAdd(
        val on: Boolean,
    ) : LibraryCardsEvent

    public data class SetOpenDownloadedWhenOffline(
        val on: Boolean,
    ) : LibraryCardsEvent

    public data class SetUpscaleCovers(
        val on: Boolean,
    ) : LibraryCardsEvent
}
