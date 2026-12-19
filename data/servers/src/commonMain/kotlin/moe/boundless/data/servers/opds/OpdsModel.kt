package moe.boundless.data.servers.opds

internal const val REL_ACQUISITION = "http://opds-spec.org/acquisition"
internal const val REL_STREAM = "http://vaemendis.net/opds-pse/stream"
private const val REL_IMAGE = "http://opds-spec.org/image"
private const val REL_THUMBNAIL = "http://opds-spec.org/image/thumbnail"
private val thumbnailRels = setOf(REL_THUMBNAIL, "x-stanza-cover-image-thumbnail", "thumbnail")
private val imageRels = setOf(REL_IMAGE, "x-stanza-cover-image", "cover", "image")
private val skippedRels =
    setOf("self", "next", "previous", "prev", "first", "last", "up", "start", "search", "related", "http://opds-spec.org/shelf")
private val notForReading = setOf("sample", "buy", "subscribe", "preview")

/** One link of a feed or an entry, with its address already made absolute. [count] is the page count of a page stream. */
internal data class OpdsLink(
    val rel: String,
    val type: String,
    val href: String,
    val title: String? = null,
    val count: Int? = null,
) {
    private val rels: List<String> get() = rel.split(' ').filter { it.isNotEmpty() }

    fun has(name: String): Boolean = name in rels

    val isAcquisition: Boolean
        get() =
            rels.any { it == REL_ACQUISITION || (it.startsWith("$REL_ACQUISITION/") && it.substringAfterLast('/') !in notForReading) }

    val isStream: Boolean get() = has(REL_STREAM)

    val isThumbnail: Boolean get() = rels.any { it in thumbnailRels }

    val isImage: Boolean get() = rels.any { it in imageRels }

    /** True for a link to another catalog page: a section, a sort, a facet or a series. */
    val isNavigation: Boolean
        get() {
            if (rels.any { it in skippedRels } || isAcquisition || isStream || isThumbnail || isImage) return false
            val kind = type.lowercase()
            if ("type=entry" in kind) return false
            return has("subsection") ||
                "atom+xml" in kind ||
                "opds+json" in kind ||
                "opds-catalog" in kind ||
                rels.any { it.startsWith("http://opds-spec.org/sort/") || it.startsWith("http://opds-spec.org/featured") }
        }
}

/** A book (it has something to read) or a section (it leads to another page). */
internal data class OpdsEntry(
    val id: String,
    val title: String,
    val author: String?,
    val summary: String?,
    val links: List<OpdsLink>,
) {
    val acquisitions: List<OpdsLink> get() = links.filter { it.isAcquisition }
    val stream: OpdsLink? get() = links.firstOrNull { it.isStream && it.count != null && it.count > 0 }
    val isBook: Boolean get() = acquisitions.isNotEmpty() || stream != null
    val navigation: OpdsLink? get() = links.firstOrNull { it.isNavigation }
    val thumbnail: String? get() = links.firstOrNull { it.isThumbnail }?.href ?: links.firstOrNull { it.isImage }?.href
    val image: String? get() = links.firstOrNull { it.isImage }?.href ?: links.firstOrNull { it.isThumbnail }?.href
}

internal data class OpdsFeed(
    val title: String,
    val entries: List<OpdsEntry>,
    /** The page after this one, or null. */
    val next: String?,
    /** The link that searches this catalog: a template, or an OpenSearch description. */
    val search: OpdsLink?,
)
