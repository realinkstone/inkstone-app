package moe.boundless.core.model

/**
 * A title a source returned, either as a search result or as the full details of one series. Fields a source leaves
 * out stay null, so a card can show whatever is there.
 */
public data class SourceManga(
    /** The source's own id for the title, the one every later call takes. */
    val mangaId: String,
    val title: String,
    /** Cover URL. Load it with [headers] when there are any. */
    val image: String?,
    /** Headers the cover and page images need, such as `Referer` or `Authorization`. */
    val headers: Map<String, String>?,
    val summary: String?,
    val tags: List<String>,
    val chapterCount: Int?,
    val completed: Boolean,
    val publisher: String?,
    val status: String?,
    /** The title's own rating, or null when the source declares none. */
    val contentRating: ContentRating?,
    /** For a source whose medium is [SourceMedium.Both], which reader this title needs: never [SourceMedium.Both]. */
    val medium: SourceMedium?,
    /** Author and artist together as the source wrote them, often `author / artist`. */
    val author: String?,
    /** The source's own score. Not a maturity rating, see [contentRating]. */
    val communityRating: Double?,
    /** Id of this title's volumes edition when the source lists volumes as a second series (MangaFire). */
    val volumesId: String?,
    /** A wide picture of the title (a film still, a drama's banner), for a landscape card. Loaded with [headers]. */
    val backdrop: String? = null,
    /** The title's own logo, a transparent picture drawn over [backdrop] in place of the name. */
    val logo: String? = null,
    /** A wide header picture for the title page. Loaded with [headers]. */
    val banner: String? = null,
    /** The year the title came out, as the source wrote it. */
    val year: String? = null,
    /** The people in it, in billing order. */
    val cast: List<CastMember> = emptyList(),
    /** Stills and posters for a Photos row. */
    val photos: List<TitlePhoto> = emptyList(),
    /** Titles of the same source the site suggests next to this one. */
    val related: List<RelatedTitle> = emptyList(),
    /** A short clip of the title, an HLS master or an MP4 that opens with no header. */
    val trailer: String? = null,
)

/** One person on a title's page. With a [feed] the person opens their other titles on the same source. */
public data class CastMember(
    val name: String,
    val image: String? = null,
    /** The character they play, or their job. */
    val role: String? = null,
    /** An id the source takes back as a browse feed. */
    val feed: String? = null,
)

/** A still or a poster of a title. */
public data class TitlePhoto(
    val url: String,
    val kind: Kind = Kind.Still,
) {
    public enum class Kind { Still, Poster }
}

/** A title the source suggests next to another, opened like any search result of that source. */
public data class RelatedTitle(
    val mangaId: String,
    val title: String,
    val image: String? = null,
    val year: String? = null,
)
