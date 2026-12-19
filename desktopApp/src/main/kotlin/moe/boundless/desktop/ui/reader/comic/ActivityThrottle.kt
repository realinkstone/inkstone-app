package moe.boundless.desktop.ui.reader.comic

/**
 * Lets the renderer tell the holder that the reader is moving without telling it every frame. A scroll or a pinch restarts the auto
 * hide delay of the controls, which is seconds long, so one `ChromeActivity` in a quarter of a second says as much as sixty.
 */
internal class ActivityThrottle(
    private val nowMillis: () -> Long,
    private val intervalMillis: Long = INTERVAL_MILLIS,
) {
    private var last = NEVER

    /** Whether to send an activity now. True at most once in the interval, and true at the first ask. */
    fun due(): Boolean {
        val now = nowMillis()
        if (last != NEVER && now - last < intervalMillis) return false
        last = now
        return true
    }

    private companion object {
        const val INTERVAL_MILLIS = 250L
        const val NEVER = Long.MIN_VALUE
    }
}
