package moe.boundless.core.model.downloads

/** The short wait a queue row shows for a chapter that will be tried again, the same on every platform. */
public object RetryWaitText {
    private const val MINUTE_MILLIS = 60_000L
    private const val MINUTES_PER_HOUR = 60L

    /**
     * [remainingMillis] as `N min`, `N h` or `N h M min`, rounded up to the minute so a row never promises sooner than the retry comes.
     * A time that is already past reads `0 min`.
     */
    public fun inText(remainingMillis: Long): String {
        val minutes = (remainingMillis.coerceAtLeast(0L) + MINUTE_MILLIS - 1) / MINUTE_MILLIS
        val hours = minutes / MINUTES_PER_HOUR
        val rest = minutes % MINUTES_PER_HOUR
        return when {
            hours == 0L -> "$minutes min"
            rest == 0L -> "$hours h"
            else -> "$hours h $rest min"
        }
    }
}
