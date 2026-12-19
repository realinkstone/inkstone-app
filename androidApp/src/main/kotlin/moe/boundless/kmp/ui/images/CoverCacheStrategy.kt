package moe.boundless.kmp.ui.images

import coil3.network.CacheStrategy
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.request.Options

/**
 * Keeps a downloaded picture on disk for [CoverCacheRules.KEPT_MILLIS] whatever its server says about caching. Covers rarely
 * change under one address, and a host that answers `no-cache`, `no-store` or `max-age=0` (an image proxy, a hotlink guard)
 * would otherwise have every cover fetched again each time it scrolls back into view, because Coil's default strategy follows
 * those headers. Past that age, and for any answer that is not a 2xx, the default strategy decides.
 */
internal object CoverCacheStrategy : CacheStrategy {
    override suspend fun read(
        cacheResponse: NetworkResponse,
        networkRequest: NetworkRequest,
        options: Options,
    ): CacheStrategy.ReadResult =
        if (CoverCacheRules.keeps(cacheResponse.code, cacheResponse.responseMillis, System.currentTimeMillis())) {
            CacheStrategy.ReadResult(cacheResponse)
        } else {
            CacheStrategy.DEFAULT.read(cacheResponse, networkRequest, options)
        }

    override suspend fun write(
        cacheResponse: NetworkResponse?,
        networkRequest: NetworkRequest,
        networkResponse: NetworkResponse,
        options: Options,
    ): CacheStrategy.WriteResult =
        if (CoverCacheRules.stores(networkResponse.code)) {
            CacheStrategy.WriteResult(networkResponse)
        } else {
            CacheStrategy.DEFAULT.write(cacheResponse, networkRequest, networkResponse, options)
        }
}

/** The rules of [CoverCacheStrategy] as plain numbers, so a test can pin them without a Coil request. */
internal object CoverCacheRules {
    /** How long a stored answer is used as it is: 30 days. */
    const val KEPT_MILLIS: Long = 30L * 24 * 60 * 60 * 1000

    /** Whether a stored answer given at [answeredAtMillis] is used as it is at [nowMillis]. A clock that went back says no. */
    fun keeps(
        code: Int,
        answeredAtMillis: Long,
        nowMillis: Long,
    ): Boolean = stores(code) && nowMillis - answeredAtMillis in 0..KEPT_MILLIS

    /** Whether an answer is filed on disk: any 2xx, whatever its cache headers say. */
    fun stores(code: Int): Boolean = code in SUCCESS
}

private val SUCCESS = 200..299
