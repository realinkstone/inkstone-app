package moe.boundless.core.images

/**
 * An image as a screen holds it: an address and what is known about fetching it, never bytes. A cover in a grid, a
 * source's icon and, later, a page of a chapter are all one of these, and each platform turns it into a picture.
 *
 * The state of a screen holds these by the thousand, so the type stays small and immutable and is declared stable to the
 * Compose compiler.
 */
public data class ImageRef(
    /** An http or https address. Anything else is shown as a missing picture, never fetched. */
    val url: String,
    /** The installed source the image came from, so its session and its cache entries are scoped to it. Null for none. */
    val sourceId: String? = null,
    /** Headers the source declared for this image, such as `Referer` or `Authorization`. Null for the many with none. */
    val headers: Map<String, String>? = null,
    /** True when the response must go through the descrambler before it can be decoded. */
    val scrambled: Boolean = false,
    /**
     * How the source says this one page is put back in order, as the text of its recipe, or null. A page with a recipe is
     * [scrambled] too. The recipe is part of the cache key: two recipes are two pictures.
     */
    val recipe: String? = null,
)
