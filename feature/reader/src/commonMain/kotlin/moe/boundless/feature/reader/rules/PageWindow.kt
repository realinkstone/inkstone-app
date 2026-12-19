package moe.boundless.feature.reader.rules

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.CacheAhead
import moe.boundless.core.model.reader.ReaderBudgets

/**
 * The pages the reader asks the image pipeline to fetch before they are shown (Cache Ahead), and how many pictures a window may
 * keep decoded. The decoding itself is the platform's: it holds the pages near the viewport inside the byte budget of
 * [ReaderBudgets.imageCache] and drops the rest, so a 200 page chapter read to the end costs the same memory as its last twelve
 * screens, and going back to the start decodes again from the reader's own disk cache instead of the network. That holds for a
 * plain page. A scrambled page writes nothing to the disk cache (ADR 0016), so it is never warmed ([canWarm]) and going back to
 * it fetches and descrambles it again.
 */
internal object PageWindow {
    /**
     * The page indices to warm after [fromPage] in a chapter of [pageCount] pages: the next 3, 8, 20 or all of them by the Cache
     * Ahead setting, never more than the tier's ceiling. Empty at the last page.
     */
    fun warmAhead(
        fromPage: Int,
        pageCount: Int,
        cacheAhead: CacheAhead,
        budgets: ReaderBudgets,
    ): IntRange {
        val remaining = pageCount - fromPage - 1
        if (remaining <= 0) return IntRange.EMPTY
        val count = minOf(cacheAhead.count(remaining), budgets.cacheAheadCeiling)
        val end = minOf(pageCount, fromPage + 1 + count)
        return (fromPage + 1) until end
    }

    /**
     * Whether Cache Ahead may warm [ref]. A scrambled page cannot be: the platform fetches it, hands the bytes to the descrambler and
     * decodes the result without caching it on disk, so a warm would be a download that nothing could reuse.
     */
    fun canWarm(ref: ImageRef): Boolean = !ref.scrambled

    /**
     * The pages whose sizes are read for page pairing: two behind, and ahead as far as Cache Ahead downloads anyway and the
     * tier allows.
     */
    fun aspectPeek(
        fromPage: Int,
        pageCount: Int,
        cacheAhead: CacheAhead,
        budgets: ReaderBudgets,
    ): IntRange {
        val ahead = minOf(budgets.aspectPeekAhead, cacheAhead.count(pageCount - fromPage - 1))
        val end = minOf(pageCount, fromPage + 1 + ahead)
        return maxOf(0, fromPage - 2) until end
    }
}
