package moe.boundless.feature.reader.rules

/**
 * Counts the time a reader is actually reading a chapter (the Flutter `ReadingClock`): from [start] to [pause], but never more
 * than [idleCap] past the last [input], so a phone left open on a table does not credit an evening. Time carries in
 * microseconds, so settling on every pointer move does not shave a fraction of a millisecond off each one. [busy] says the
 * reader is moving by itself (auto scroll), which counts as input.
 */
internal class ReadingClock(
    private val idleCapMillis: Long,
    private val nowMicros: () -> Long,
    private val busy: () -> Boolean = { false },
) {
    private var mark: Long? = null
    private var lastInput: Long = 0L
    private var pendingMicros: Long = 0L

    /** Whether the clock is counting. */
    val running: Boolean get() = mark != null

    /** Starts counting. Does nothing when it is. */
    fun start() {
        if (mark != null) return
        val now = nowMicros()
        mark = now
        lastInput = now
    }

    /** Stops counting and keeps what was counted. */
    fun pause() {
        if (mark == null) return
        settle(nowMicros())
        mark = null
    }

    /** The reader did something: the idle cap starts over. */
    fun input() {
        val now = nowMicros()
        if (mark != null) settle(now)
        lastInput = now
    }

    /** The whole milliseconds counted since the last take. The remainder carries over. */
    fun take(): Long {
        if (mark != null) settle(nowMicros())
        val ms = pendingMicros / MICROS_PER_MILLI
        pendingMicros -= ms * MICROS_PER_MILLI
        return ms
    }

    /** Drops what was counted, for time that must not be credited (incognito). */
    fun discard() {
        take()
        pendingMicros = 0L
    }

    private fun settle(now: Long) {
        if (busy()) lastInput = now
        val limit = lastInput + idleCapMillis * MICROS_PER_MILLI
        val end = minOf(now, limit)
        val start = mark ?: return
        if (end > start) pendingMicros += end - start
        mark = now
    }

    /** The rhythm of crediting. */
    companion object {
        /** The most idle time still credited, in milliseconds. */
        const val IDLE_CAP_MILLIS: Long = 3 * 60 * 1000L

        /** How often counted time is written to the history while a chapter is open. */
        const val FLUSH_INTERVAL_MILLIS: Long = 2 * 60 * 1000L

        private const val MICROS_PER_MILLI = 1000L
    }
}
