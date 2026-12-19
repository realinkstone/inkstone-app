package moe.boundless.core.images

/**
 * Turns an [ImageRef] into the request to send. The real one lives in `data/sources`, because the headers an image needs
 * come from the source's engine and from the security check or login saved for the image's site, and those are read at the
 * moment of the request so a check solved a second ago applies to the next picture.
 *
 * It never fails and never throws, only cancels: when nothing better is known the request carries the headers the
 * reference declared, so a picture that cannot be fetched shows its placeholder instead of an error.
 */
public interface ImageRequestResolver {
    /** The request to send for [ref]. Never fails. */
    public suspend fun resolve(ref: ImageRef): ImageRequest
}

/** A resolver that adds nothing to what the reference declares. For previews, tests and images no source owns. */
public object PlainImageRequestResolver : ImageRequestResolver {
    override suspend fun resolve(ref: ImageRef): ImageRequest =
        ImageRequest(
            url = ref.url,
            headers = ref.headers.orEmpty(),
            descramble = ref.scrambled,
            recipe = ref.recipe,
            cacheKey = ImageCacheKey.of(ref),
        )
}
