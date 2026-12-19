package moe.boundless.kmp.community

import moe.boundless.core.model.SeriesRef

/**
 * Start Reading on a share card opens the series page and asks it to resume once its chapters are known. The page takes the
 * request when it can resume; one nobody took within [WINDOW_MILLIS] is dropped, so a later plain visit never resumes.
 */
internal object ShareResume {
    private const val WINDOW_MILLIS = 30_000L
    private val waiting = mutableMapOf<SeriesRef, Long>()

    fun request(
        series: SeriesRef,
        now: Long = System.currentTimeMillis(),
    ) {
        waiting[series] = now
    }

    /** True once for a request made for [series] less than [WINDOW_MILLIS] ago. */
    fun take(
        series: SeriesRef,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        val at = waiting.remove(series) ?: return false
        return now - at <= WINDOW_MILLIS
    }
}
