package moe.boundless.core.model.tracking

/** The cross references a metadata database holds for one title. */
public data class TrackerCrossRefs(
    val mangabaka: Int? = null,
    val anilist: Int? = null,
    val mal: Int? = null,
    val kitsu: Int? = null,
    /** The MangaUpdates base36 slug. */
    val mangaUpdatesSlug: String? = null,
)

/** The addresses and ids that tie a title to a tracker. */
public object TrackerLinks {
    /** Tracker ids for one title from its cross references. Shikimori shares MyAnimeList's id, MangaUpdates stores the number of its base36 slug, Bangumi has none. */
    public fun crossIds(refs: TrackerCrossRefs): Map<TrackerId, String> =
        buildMap {
            refs.anilist?.let { put(TrackerId.AniList, "$it") }
            refs.mal?.let {
                put(TrackerId.MyAnimeList, "$it")
                put(TrackerId.Shikimori, "$it")
            }
            refs.kitsu?.let { put(TrackerId.Kitsu, "$it") }
            refs.mangaUpdatesSlug
                ?.takeIf { it.isNotEmpty() }
                ?.toLongOrNull(BASE36)
                ?.let { put(TrackerId.MangaUpdates, "$it") }
            refs.mangabaka?.let { put(TrackerId.MangaBaka, "$it") }
        }

    /** The tracker's own page for a linked title. */
    public fun mediaUrl(
        tracker: TrackerId,
        mediaId: String,
    ): String =
        when (tracker) {
            TrackerId.AniList -> "https://anilist.co/manga/$mediaId"

            TrackerId.MyAnimeList -> "https://myanimelist.net/manga/$mediaId"

            TrackerId.Kitsu -> "https://kitsu.app/manga/$mediaId"

            TrackerId.Shikimori -> "https://shikimori.io/mangas/$mediaId"

            TrackerId.Bangumi -> "https://bgm.tv/subject/$mediaId"

            TrackerId.MangaUpdates -> "https://www.mangaupdates.com/series/${mediaId.toLongOrNull()?.toString(BASE36) ?: mediaId}"

            TrackerId.MangaBaka -> "https://mangabaka.org/$mediaId"

            // The stable id address, which Hardcover sends on to the book's current page.
            TrackerId.Hardcover -> "https://hardcover.app/id/book/$mediaId"
        }

    private const val BASE36 = 36
}
