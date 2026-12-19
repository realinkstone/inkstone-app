package moe.boundless.feature.reader.session.progress

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.ChapterRef
import moe.boundless.feature.reader.rules.ReadingClock
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.chapters.SessionFacts

/**
 * The time spent reading, credited to the history row of the chapter on screen every two minutes and whenever the chapter
 * changes, the screen stops or the reader closes. Nothing counts while history is paused: an incognito stretch is dropped, and so
 * is the time since the last credit when the switch happens. The clock reads the holder's wall clock, whose jumps its idle cap
 * bounds. Used on the lane only.
 */
internal class ReadingTime(
    private val host: ReaderHost,
    private val facts: SessionFacts,
) {
    private val clock =
        ReadingClock(
            idleCapMillis = ReadingClock.IDLE_CAP_MILLIS,
            nowMicros = { host.now() * MICROS_PER_MILLI },
            busy = { host.current.autoScroll.playing },
        )
    private var ticker: Job? = null
    private var recording: Boolean = true

    /** The chapter whose row receives the time: the one on screen once its row exists, else none. */
    var chapter: ChapterRef? = null

    /** The reader is in front and the app is in the foreground. */
    fun start() = clock.start()

    /** The reader is covered or the app went to the background. */
    fun pause() = clock.pause()

    /** The reader did something, so the idle cap starts over. */
    fun input() = clock.input()

    /** A chapter opened: whether history is being written now decides whether its time counts. */
    fun reset() {
        chapter = null
        recording = facts.recording()
        clock.discard()
    }

    /**
     * Whether history is being written changed. The recorder refuses time while the session switch is on, so what was counted
     * since the last credit cannot be added after the fact: it is dropped, and the new state counts from here. True when it changed.
     */
    fun recordingChanged(now: Boolean): Boolean {
        if (now == recording) return false
        clock.discard()
        recording = now
        return true
    }

    /** Adds what the clock counted to the row of [chapter]. Time of a stretch without history is taken and dropped. */
    suspend fun credit() {
        withContext(NonCancellable) {
            val ms = clock.take()
            val ref = chapter
            val ready = facts.ready
            if (ms > 0 && recording && collecting() && ref != null && ready != null) {
                runDetached(onFailure = {}) {
                    host.services.recorder.addReadingTime(ref, ms, ready.source.alwaysIncognito)
                }
            }
        }
    }

    // Collect Reading Statistics off drops the time: History is still written, but no time is counted or sent to the leaderboard.
    private suspend fun collecting(): Boolean {
        val statistics = host.services.statistics ?: return true
        return try {
            statistics.settings.first().collectEnabled
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            true
        }
    }

    /** Credits every two minutes while the reader is in front. One delayed task, none while the screen is stopped. */
    fun startTicker() {
        if (ticker?.isActive == true) return
        ticker =
            host.scope.launch(host.lane) {
                while (true) {
                    delay(ReadingClock.FLUSH_INTERVAL_MILLIS)
                    credit()
                }
            }
    }

    /** Ends the two minute credit. */
    fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }

    private companion object {
        const val MICROS_PER_MILLI = 1000L
    }
}
