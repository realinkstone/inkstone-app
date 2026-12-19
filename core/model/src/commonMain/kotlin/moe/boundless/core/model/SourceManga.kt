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
)
