package moe.boundless.ui.app.library

import androidx.compose.runtime.Immutable
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.PosterBadgeKind
import moe.boundless.feature.library.CardInfo
import moe.boundless.feature.library.LibraryCard

/** The count badge of a cover: new chapters win the corner over the unread count, as the Flutter poster card has it. */
@Immutable
internal sealed interface CountBadge {
    /** The number the badge counts. */
    val count: Int

    /** The badge of Card Badges this is, which gives it its corner. */
    val kind: PosterBadgeKind

    /** Chapters that arrived since the reader last looked: "+N". */
    data class New(
        override val count: Int,
    ) : CountBadge {
        override val kind: PosterBadgeKind get() = PosterBadgeKind.NewChapters
    }

    /** Known chapters minus finished ones: "N". */
    data class Unread(
        override val count: Int,
    ) : CountBadge {
        override val kind: PosterBadgeKind get() = PosterBadgeKind.UnreadCount
    }
}

/** What a cover says with badges, decided from the card and the badges the reader switched on. */
internal object CoverBadgeRules {
    /** Counts above this read "99+", so a badge never outgrows a compact cover. */
    const val CAP: Int = 99

    /** The count badge to draw, or null. A switched off badge and a count of zero draw nothing. */
    fun countBadgeOf(
        card: LibraryCard,
        badges: LibraryBadges,
    ): CountBadge? =
        when {
            badges.newChapters && card.newChapters > 0 -> CountBadge.New(card.newChapters)
            badges.unreadCount && card.unreadChapters > 0 -> CountBadge.Unread(card.unreadChapters)
            else -> null
        }

    /**
     * The count badges to draw: new chapters, and the unread count unless both sit in one corner and there are new chapters, when new
     * chapters win it (the Flutter card). In different corners both show. A switched off badge and a count of zero draw nothing.
     */
    fun countBadgesOf(
        card: LibraryCard,
        badges: LibraryBadges,
    ): List<CountBadge> {
        val new = CountBadge.New(card.newChapters).takeIf { badges.newChapters && card.newChapters > 0 }
        val unread =
            CountBadge.Unread(card.unreadChapters).takeIf {
                badges.unreadCount && card.unreadChapters > 0 && !(new != null && badges.unreadSharesCornerWithNew())
            }
        return listOfNotNull(new, unread)
    }

    /** The tracker score to badge as "8.5", or null when the badge is off or the title has none. */
    fun scoreOf(
        card: LibraryCard,
        badges: LibraryBadges,
    ): String? = card.trackerScore?.takeIf { badges.trackerScore }?.let(CardInfo::scoreText)

    /** The source name to badge, or null when the badge is off or the card has none. */
    fun sourceOf(
        card: LibraryCard,
        badges: LibraryBadges,
    ): String? = card.sourceLabel.takeIf { badges.source && it.isNotEmpty() }

    /** The number of downloaded chapters to badge, or null when the badge is off or the title has none saved. */
    fun downloadedOf(
        card: LibraryCard,
        badges: LibraryBadges,
    ): Int? = card.downloadedChapters.takeIf { badges.downloadedCount && it > 0 }

    /** The text of the downloaded badge: the count, "99+" past the cap. */
    fun downloadedText(count: Int): String = if (count > CAP) "$CAP+" else count.toString()

    /** The badge's text: "+3" for new chapters, "12" for unread, and "99+" past the cap for both. */
    fun text(badge: CountBadge): String =
        when (badge) {
            is CountBadge.New -> if (badge.count > CAP) "$CAP+" else "+${badge.count}"
            is CountBadge.Unread -> if (badge.count > CAP) "$CAP+" else badge.count.toString()
        }

    /** The rating to badge, or null when the badge is off or the card has none. An unknown rating is dropped by the badge itself. */
    fun ratingOf(
        card: LibraryCard,
        badges: LibraryBadges,
    ): ContentRating? = if (badges.contentRating) card.rating else null

    /**
     * The status to badge, or null when the badge is off. An unknown status is dropped by the badge itself.
     */
    fun statusOf(
        card: LibraryCard,
        badges: LibraryBadges,
    ): MangaStatus? = if (badges.readingStatus) card.status else null
}
