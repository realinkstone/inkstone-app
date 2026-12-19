package moe.boundless.data.testing

import moe.boundless.data.sources.http.ResponseCacheInvalidator

/** A [ResponseCacheInvalidator] that counts how many times a screen asked for fresh data. */
public class FakeResponseCacheInvalidator : ResponseCacheInvalidator {
    /** How many times a screen asked for fresh data. */
    public var invalidations: Int = 0
        private set

    override fun invalidateAll() {
        invalidations += 1
    }
}
