package moe.boundless.data.sources.http

/**
 * Forgets every cached source response, so the next request goes to the network. For a reader's own refresh gesture (pull
 * to refresh on a feed or a series page): a source script decides its requests, so the only way to ask for fresh data is to
 * empty the 90 second cache first. Saved sessions are not touched. Bound to the same client the engine sends through.
 */
public fun interface ResponseCacheInvalidator {
    /** Forgets every cached answer, so the next request asks the source again. */
    public fun invalidateAll()
}
