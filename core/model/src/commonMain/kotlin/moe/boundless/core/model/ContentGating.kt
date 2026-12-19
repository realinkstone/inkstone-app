package moe.boundless.core.model

import moe.boundless.core.model.library.libraryKey
import moe.boundless.core.model.security.ParentalSettings
import moe.boundless.core.model.security.SourceSafetySettings
import moe.boundless.core.model.security.TitleSafety
import moe.boundless.core.model.security.effectiveTitleSafety

/** What a title's cover and the title itself do once a content rule matches it. */
public enum class ContentAction {
    Show,
    Blur,
    Hide,
}

/**
 * The reader's own content choices for browsing (the Library surface and genre rules arrive with their slices). Pure
 * data: the two floors that no setting can lift are in [ContentRules].
 */
public data class ContentSettings(
    /** For a title that declared the rating [ContentRating.Unknown]. A title with no rating at all is always shown. */
    val unknownAction: ContentAction = ContentAction.Show,
    val matureAction: ContentAction = ContentAction.Blur,
    val restrictedAction: ContentAction = ContentAction.Hide,
    /** Whether repository listings of restricted sources are offered. Alone this reveals nothing, see [effectiveShowAdultSources]. */
    val showAdultSources: Boolean = false,
    /** Set by the account slice's redemption flow. The only thing that lifts the restricted floor. */
    // Inkstone gates nothing behind an account: restricted content is a plain choice in Extensions.
    val unrestrictedUnlocked: Boolean = true,
) {
    /** The real gate of a catalog listing: the choice AND the unlock, so a toggle restored from a backup reveals nothing. */
    val effectiveShowAdultSources: Boolean get() = showAdultSources && unrestrictedUnlocked

    /** The saved action for [rating], before the floors. */
    public fun configuredAction(rating: ContentRating): ContentAction =
        when (rating) {
            ContentRating.Unknown -> unknownAction
            ContentRating.Mature -> matureAction
            ContentRating.Restricted -> restrictedAction
        }

    /** A copy with the saved action for [rating] replaced by [action]. */
    public fun withAction(
        rating: ContentRating,
        action: ContentAction,
    ): ContentSettings =
        when (rating) {
            ContentRating.Unknown -> copy(unknownAction = action)
            ContentRating.Mature -> copy(matureAction = action)
            ContentRating.Restricted -> copy(restrictedAction = action)
        }
}

/**
 * The settings plus the facts that are not settings: whether the reader is signed in, the Parental Controls blocklist and whether
 * the reading-hours window is open right now. Every screen resolves a title through this one class, so Browse, Series and the
 * Library agree. The two floors hold whatever is saved: a restricted title is hidden until restricted content is unlocked, and a
 * mature title is hidden until the reader signs in. A Parental Controls keyword that matches one of a title's genres hides it
 * outright, whatever the content settings say: it is a limit set for someone else, so it has no Blur to tap through.
 */
public data class ContentRules(
    val settings: ContentSettings = ContentSettings(),
    val signedIn: Boolean = false,
    val parental: ParentalSettings = ParentalSettings(),
    /** False outside the Parental Controls reading window: Browse and Search close and no chapter opens. */
    val readingHoursOpen: Boolean = true,
    /** What each outward surface hides, the Library hide and the hidden sources (Source Safety). Display only: it never lifts a block. */
    val safety: SourceSafetySettings = SourceSafetySettings(),
    /**
     * The rating the reader raised single titles to, by [libraryKey] (Edit Details). Like a source's override it only raises, so none
     * lifts a gate. Read through [titleFloor], [actionFor] and [safetyOf] for a [SeriesRef].
     */
    val titleRatings: Map<String, ContentRating> = emptyMap(),
) {
    /** The rating the reader raised [series] to, or null. */
    public fun titleFloor(series: SeriesRef): ContentRating? = if (titleRatings.isEmpty()) null else titleRatings[libraryKey(series)]

    /** The action for a title of [rating] after the floors. */
    public fun actionForRating(rating: ContentRating): ContentAction =
        when {
            rating == ContentRating.Restricted && !settings.unrestrictedUnlocked -> ContentAction.Hide
            else -> settings.configuredAction(rating)
        }

    /**
     * The action for a title that declared [declared] (null when its source declared nothing), with [floor] raised over it
     * first. A title with no rating after that is shown: nothing here invents a rating a source never sent.
     */
    public fun actionFor(
        declared: ContentRating?,
        floor: ContentRating? = null,
        genres: List<String> = emptyList(),
    ): ContentAction {
        if (parental.blocks(genres)) return ContentAction.Hide
        val effective = raisedContentRating(declared, floor) ?: return ContentAction.Show
        return actionForRating(effective)
    }

    /** [actionFor] with the floor the reader's override of [source]'s rating puts on all its titles. */
    public fun actionFor(
        source: InstalledSource,
        declared: ContentRating?,
        genres: List<String> = emptyList(),
    ): ContentAction = actionFor(declared, source.ratingFloor(), genres)

    /**
     * [actionFor] for the one title [series] of [source] (null when it is not installed): the floor of the source's override, then
     * the rating the reader raised this title to. Whichever ranks higher is the floor.
     */
    public fun actionFor(
        series: SeriesRef,
        source: InstalledSource?,
        declared: ContentRating?,
        genres: List<String> = emptyList(),
    ): ContentAction = actionFor(declared, raisedContentRating(source?.ratingFloor(), titleFloor(series)), genres)

    /**
     * How a title ranks for Source Safety: its declared rating, the effective rating of its [source] (the reader's override
     * included, null when the source is not installed) and whether a Parental Controls keyword flags its [genres].
     */
    public fun safetyOf(
        declared: ContentRating?,
        source: InstalledSource?,
        genres: List<String> = emptyList(),
    ): TitleSafety = effectiveTitleSafety(declared, source?.effectiveRating, genreFlagged = parental.blocks(genres))

    /** [safetyOf] for the one title [series], which the reader may have raised to Mature or Unrestricted. */
    public fun safetyOf(
        series: SeriesRef,
        declared: ContentRating?,
        source: InstalledSource?,
        genres: List<String> = emptyList(),
    ): TitleSafety =
        effectiveTitleSafety(
            declared,
            source?.effectiveRating,
            genreFlagged = parental.blocks(genres),
            titleOverride = titleFloor(series)?.let { TitleSafety.ofDeclared(it) },
        )

    /** Whether a chapter may be opened now: inside the reading window, and the title is not hidden. */
    public fun canRead(
        source: InstalledSource,
        declared: ContentRating?,
        genres: List<String> = emptyList(),
    ): Boolean = readingHoursOpen && actionFor(source, declared, genres) != ContentAction.Hide

    /**
     * Whether [source] is closed while restricted content is locked: it declares itself restricted, or the reader raised
     * it to restricted. A lower override never opens it, as it never lifts any gate. A source installed while unlocked
     * stays installed but is not opened, so the gate holds on every path and not only at install.
     */
    public fun isSourceLocked(source: InstalledSource): Boolean =
        (source.rating == SourceContentRating.Restricted || source.ratingOverride == SourceContentRating.Restricted) &&
            !settings.unrestrictedUnlocked
}

/** [declared] raised to [floor] when [floor] ranks higher. Ratings only go up here, so no override lifts a gate. */
public fun raisedContentRating(
    declared: ContentRating?,
    floor: ContentRating?,
): ContentRating? =
    when {
        floor == null -> declared
        declared == null || declared.ordinal < floor.ordinal -> floor
        else -> declared
    }

/**
 * The rating this source's override puts on all its titles, or null when it has none or the override sits below what the
 * source declared: a lower override only changes the badge and never lifts a gate.
 */
public fun InstalledSource.ratingFloor(): ContentRating? {
    val override = ratingOverride ?: return null
    if (override.ordinal < rating.ordinal) return null
    return when (override) {
        SourceContentRating.Safe -> null
        SourceContentRating.Mature -> ContentRating.Mature
        SourceContentRating.Restricted -> ContentRating.Restricted
    }
}
