package moe.boundless.core.model.backup

import moe.boundless.core.model.SeriesRef

/** A pointer from a title to its entry in a tracker. The restore stores it whether or not that tracker is signed in. */
public data class TrackingLink(
    val series: SeriesRef,
    /** One of [TrackerNames], or the name a newer file used. */
    val tracker: String,
    /** The tracker's id for the title, as text. */
    val trackerMediaId: String,
)

/** The tracker names a backup file uses, the Flutter strings. */
public object TrackerNames {
    /** AniList. */
    public const val ANILIST: String = "anilist"

    /** MyAnimeList. */
    public const val MAL: String = "mal"

    /** Kitsu. */
    public const val KITSU: String = "kitsu"

    /** Shikimori. */
    public const val SHIKIMORI: String = "shikimori"

    /** Bangumi. */
    public const val BANGUMI: String = "bangumi"

    /** MangaUpdates. */
    public const val MANGAUPDATES: String = "mangaupdates"

    /** MangaBaka. */
    public const val MANGABAKA: String = "mangabaka"

    /** Hardcover, which the Flutter app never had: a name only this app writes. */
    public const val HARDCOVER: String = "hardcover"

    /** Every name, in the order the Flutter files document them. */
    public val all: List<String> = listOf(ANILIST, MAL, KITSU, SHIKIMORI, BANGUMI, MANGAUPDATES, MANGABAKA, HARDCOVER)

    /** Whether [name] is one of [all]. */
    public fun isKnown(name: String): Boolean = name in all
}
