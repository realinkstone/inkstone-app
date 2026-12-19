package moe.boundless.core.model.library

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.raisedContentRating
import moe.boundless.core.model.ratingFloor
import moe.boundless.core.model.security.effectiveTitleSafety

/**
 * What the Library cards settings say about the covers of Browse and Search: how big their tiles are, and the mark on a cover of a
 * title that is already saved. The mark follows the Library's own rules, so a cover never gives away a title the Library hides:
 * a hidden source, a rating the Library content settings hide or Source Safety removes from the Library.
 */
public data class CoverMarks(
    /** Multiplies the tile width of the grids, from [LibrarySettings.MIN_BROWSE_SCALE] to [LibrarySettings.MAX_BROWSE_SCALE]. */
    val gridScale: Float = LibrarySettings.DEFAULT_BROWSE_SCALE,
    /** The badges and their corners: a Browse or Search cover puts its rating, status and In Library mark where Card Badges says. */
    val badges: LibraryBadges = LibraryBadges(),
    /** The [libraryKey] of every saved title. */
    val saved: Set<String> = emptySet(),
    /** The rules of the Library surface, with its own actions for each rating. */
    val libraryRules: ContentRules = ContentRules(),
    /** The rating each source's titles are raised to, for the sources that have a floor. */
    val floors: Map<String, ContentRating> = emptyMap(),
    /** The rating each source declares for itself, which Source Safety reads. */
    val sourceRatings: Map<String, SourceContentRating> = emptyMap(),
) {
    /** Whether the In Library mark is switched on. */
    public val showInLibrary: Boolean get() = badges.inLibrary

    /** The corner [kind] sits in. */
    public fun cornerOf(kind: PosterBadgeKind): PosterBadgeCorner = badges.cornerOf(kind)

    /** Whether the cover of [mangaId] of [sourceId], which declared [declared], carries the In Library mark. */
    public fun isInLibrary(
        sourceId: String,
        mangaId: String,
        declared: ContentRating?,
    ): Boolean {
        if (!showInLibrary || libraryKey(SeriesRef(sourceId, mangaId)) !in saved) return false
        if (libraryRules.safety.isSourceHidden(sourceId)) return false
        val floor = raisedContentRating(floors[sourceId], libraryRules.titleRatings["$sourceId:$mangaId"])
        if (libraryRules.actionFor(declared, floor) == ContentAction.Hide) return false
        val safety = effectiveTitleSafety(raisedContentRating(declared, floor), sourceRatings[sourceId])
        return !libraryRules.safety.libraryHides(safety)
    }

    /** These marks with the Library rules of [rules] and the floors and ratings of [sources]. */
    public fun judging(
        rules: ContentRules,
        library: LibraryContentSettings,
        sources: Collection<InstalledSource>,
    ): CoverMarks =
        copy(
            libraryRules = rules.forLibrary(library),
            floors = sources.mapNotNull { source -> source.ratingFloor()?.let { source.id to it } }.toMap(),
            sourceRatings = sources.associate { it.id to it.effectiveRating },
        )

    public companion object {
        /** The marks of a fresh install, for a caller that has none yet. */
        public val Empty: CoverMarks = CoverMarks()

        /** The marks the Library preferences give, over the titles saved now; the rules are added by [judging]. */
        public fun of(
            settings: LibrarySettings,
            saved: Set<String>,
        ): CoverMarks =
            CoverMarks(
                gridScale = settings.browseGridScale,
                badges = settings.badges,
                saved = saved,
            )
    }
}
