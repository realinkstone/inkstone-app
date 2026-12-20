package app.inkstone.ios.reader

import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.ViewportReport
import kotlin.time.TimeSource

/**
 * When a measured comic viewport goes to the holder, by the shared rule: the first report of a chapter and any change of the chapter,
 * page, cell, extent or last decoded page go at once; the offset alone waits for the interval, and the last one goes once the scroll
 * is at rest. [offer] answers false when the report should be offered again, settled, after the interval.
 */
internal class ComicReporter(
    private val send: (ReaderEvent) -> Unit,
) {
    private val start = TimeSource.Monotonic.markNow()
    private var last: ReaderEvent.ComicViewport? = null
    private var lastAt = 0L

    fun offer(
        next: ReaderEvent.ComicViewport,
        settled: Boolean,
    ): Boolean {
        val now = start.elapsedNow().inWholeMilliseconds
        val since = if (last == null) Long.MAX_VALUE else now - lastAt
        if (ViewportReport.comicDue(last, next, since, settled)) {
            last = next
            lastAt = now
            send(next)
            return true
        }
        return !ViewportReport.comicChanged(last, next)
    }

    /** Forgets what was sent, so the next report counts as the first of its chapter. */
    fun reset() {
        last = null
    }
}

/** The same rule for a novel's viewport. */
internal class NovelReporter(
    private val send: (ReaderEvent) -> Unit,
) {
    private val start = TimeSource.Monotonic.markNow()
    private var last: ReaderEvent.NovelViewport? = null
    private var lastAt = 0L

    fun offer(
        next: ReaderEvent.NovelViewport,
        settled: Boolean,
    ): Boolean {
        val now = start.elapsedNow().inWholeMilliseconds
        val since = if (last == null) Long.MAX_VALUE else now - lastAt
        if (ViewportReport.novelDue(last, next, since, settled)) {
            last = next
            lastAt = now
            send(next)
            return true
        }
        return !ViewportReport.novelChanged(last, next)
    }
}

/** Sends [ReaderEvent.ChromeActivity] at most once a second, so a moving finger keeps the controls' timer awake cheaply. */
internal class ActivityThrottle(
    private val send: (ReaderEvent) -> Unit,
) {
    private val start = TimeSource.Monotonic.markNow()
    private var lastAt = Long.MIN_VALUE

    fun touch() {
        val now = start.elapsedNow().inWholeMilliseconds
        if (lastAt != Long.MIN_VALUE && now - lastAt < INTERVAL_MILLIS) return
        lastAt = now
        send(ReaderEvent.ChromeActivity)
    }

    private companion object {
        const val INTERVAL_MILLIS = 1000L
    }
}
