package moe.boundless.feature.reader.comic.input

import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.ViewportReport
import moe.boundless.feature.reader.session.ReaderHost
import kotlin.math.roundToLong

/**
 * Auto scroll of a long strip and auto page turn of a paged comic (ported from `_toggleAutoScroll`, `_startAutoScroll`,
 * `_onAutoPageTick` and `_stopAutoScroll`). A strip is scrolled by the renderer at the speed in [ReaderAutoScroll], which pauses
 * itself while the controls show when Auto Scroll Pause With Chrome asks (it has the setting and `chromeVisible`); the holder
 * stops it when the strip reaches its end. A paged comic is turned by the holder: one delayed task, re-armed after every tick,
 * puts `TurnPage(auto = true)` in the state each interval, and the renderer drops it while the page is zoomed in or touched, so
 * the next tick tries again. A page the reader turned, by a tap, a key or a swipe, starts the wait again. The last page ends it
 * (it never opens the next chapter). While it runs, the settings are watched, so a new interval, speed or reading mode applies at
 * once. Used on the lane only; an idle reader has no task here.
 */
internal class AutoPlay(
    private val host: ReaderHost,
    private val position: ComicPosition,
    private val turn: (forward: Boolean, auto: Boolean) -> Unit,
) {
    private enum class Mode { Strip, Pages }

    /** A finger is on the pages: the auto page turn waits for it. */
    var touching: Boolean = false

    private var mode: Mode? = null
    private var chapterId: String? = null
    private var seconds: Int = 0
    private var timer: Job? = null
    private var watcher: Job? = null
    private var stoppedAt: Long? = null
    private var resumeWhenBack: Boolean = false

    /** Whether auto scroll or auto page turn is running. */
    val playing: Boolean get() = host.current.autoScroll.playing

    fun toggle() {
        if (playing) stop() else start()
    }

    /** Starts the strip or the page turn the reading mode asks for. A strip already at its end, or an interval of Off, starts nothing. */
    fun start() {
        if (playing) return
        val book = position.book() ?: return
        if (book.chapters.isEmpty()) return
        val settings = host.current.comicSettings
        if (settings.readingMode.isLongStrip) {
            if (atEndNow()) return
            begin(Mode.Strip)
            publish(settings.autoScrollSpeed)
        } else {
            val wait = settings.autoPageTurnSeconds
            if (wait < 1) return
            begin(Mode.Pages)
            seconds = wait
            arm()
            publish(0.0)
        }
        watch()
    }

    /** Stops it for good and stamps the moment, so the tap of the lifting finger is not also a page turn (see [withinTapCooldown]). */
    fun stop() {
        val was = playing
        release()
        if (!was) return
        stoppedAt = host.now()
        host.update { it.copy(autoScroll = ReaderAutoScroll()) }
    }

    /** The reader is opening or leaving: whatever ran is gone, without the cooldown a stop by the reader leaves. */
    fun reset() {
        touching = false
        stoppedAt = null
        val was = playing
        release()
        if (was) host.update { it.copy(autoScroll = ReaderAutoScroll()) }
    }

    /** The screen is going: the tasks end and the state is not playing, but coming back picks it up again. */
    fun pause() {
        if (!playing) return
        release()
        resumeWhenBack = true
        host.update { it.copy(autoScroll = ReaderAutoScroll()) }
    }

    /** The screen is back: what [pause] interrupted runs again. */
    fun resume() {
        if (!resumeWhenBack) return
        resumeWhenBack = false
        start()
    }

    /** The holder is gone: its scope is cancelled, so only the tasks are dropped. */
    fun release() {
        timer?.cancel()
        watcher?.cancel()
        timer = null
        watcher = null
        mode = null
        chapterId = null
        resumeWhenBack = false
    }

    /** Whether a tap now falls inside the window after an auto scroll stopped: a strip only, as the Flutter reader does. */
    fun withinTapCooldown(settings: ComicReaderSettings): Boolean {
        val at = stoppedAt ?: return false
        return host.now() - at < (settings.postScrollTapCooldown * MILLIS).roundToLong()
    }

    /** The page changed by anyone: an auto page turn waits its whole interval again. */
    fun restartWait() {
        if (mode == Mode.Pages && timer != null) arm()
    }

    /** A report of the strip: the end of it, or the end of the chapter it started on, stops the scroll. */
    fun onViewport(viewport: ReaderEvent.ComicViewport) {
        if (!playing) return
        val started = chapterId
        if (started != null && position.book()?.chapters?.any { it.chapterId == started } != true) {
            stop()
        } else if (mode == Mode.Strip && atEnd(viewport)) {
            stop()
        }
    }

    private fun begin(next: Mode) {
        mode = next
        chapterId = position.chapterId()
    }

    private fun publish(pointsPerSecond: Double) {
        host.update { it.copy(autoScroll = ReaderAutoScroll(playing = true, pointsPerSecond = pointsPerSecond)) }
    }

    // A strip whose last picture has a frame and that cannot scroll any further. Placeholders do not count as the bottom.
    private fun atEnd(viewport: ReaderEvent.ComicViewport): Boolean =
        viewport.cellCount == 0 &&
            viewport.lastPageDecoded &&
            (viewport.extent <= 0.0 || viewport.offset >= viewport.extent - ViewportReport.DISTANCE_STEP)

    private fun atEndNow(): Boolean = position.last?.takeIf { it.chapterId == position.chapterId() }?.let(::atEnd) == true

    private fun arm() {
        timer?.cancel()
        val wait = seconds * MILLIS.toLong()
        timer =
            host.scope.launch(host.lane) {
                while (true) {
                    delay(wait)
                    tick()
                }
            }
    }

    private fun tick() {
        if (!playing) return
        val comic = host.current.comicSettings
        if (comic.readingMode.isLongStrip) {
            stop()
            return
        }
        if (comic.autoScrollPauseWithChrome && host.current.chrome.visible) return
        if (touching) return
        val cells = position.cellCount()
        if (cells <= 0 || position.cell() >= cells - 1) {
            stop()
            return
        }
        turn(true, true)
    }

    private fun watch() {
        watcher?.cancel()
        watcher =
            host.scope.launch(host.lane) {
                host.services.preferences.settings
                    .collect { next -> reconcile(next) }
            }
    }

    private fun reconcile(all: ReaderSettings) {
        if (!playing) return
        val series = host.chapter.series
        val comic = all.comicsFor(series.sourceId, series.mangaId)
        val strip = comic.readingMode.isLongStrip
        when (mode) {
            Mode.Strip -> {
                if (!strip) {
                    stop()
                } else if (host.current.autoScroll.pointsPerSecond != comic.autoScrollSpeed) {
                    publish(comic.autoScrollSpeed)
                }
            }

            Mode.Pages -> {
                if (strip || comic.autoPageTurnSeconds < 1) {
                    stop()
                } else if (comic.autoPageTurnSeconds != seconds) {
                    seconds = comic.autoPageTurnSeconds
                    arm()
                }
            }

            // Nothing was started by this controller, so there is nothing to follow.
            null -> {}
        }
    }

    private companion object {
        const val MILLIS = 1000
    }
}
