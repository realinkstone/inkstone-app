package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.session.ReaderHost

/**
 * Auto scroll of a scrolling novel (ported from `_toggleAutoScroll`, `_startAutoScroll`, `_onAutoScrollTick` and
 * `_stopAutoScroll`). The renderer scrolls at the speed in [ReaderAutoScroll] while it plays and yields to a finger itself; the
 * holder says when and how fast: the speed is `NovelReaderSettings.autoScrollSpeed` and follows the setting while it plays. It
 * ends when the text is scrolled to its end, when another chapter is on screen, when the layout turns to Paged (which has no auto
 * scroll), when Find opens and on a tap or a long tap that asks for it. When the screen is covered it pauses, and it runs again
 * when the screen is back. An idle reader has nothing here. Used on the lane only.
 */
internal class NovelAutoScroll(
    private val host: ReaderHost,
    private val position: NovelPosition,
) {
    private var startedFor: String? = null
    private var resumeWhenBack = false

    /** Whether the text is being scrolled now. */
    val playing: Boolean get() = host.current.autoScroll.playing

    fun toggle() {
        if (playing) stop() else start()
    }

    /**
     * Starts the scroll. Nothing starts for a paged novel, for text that does not scroll or is already at its end, or before the
     * renderer has laid the chapter out, which the Flutter reader's missing scroll client stood for.
     */
    fun start() {
        if (playing) return
        val settings = host.current.novelSettings
        if (settings.readingMode.isPaged) return
        val report = position.report() ?: return
        if (!position.scrolls(report) || position.restedAtEnd(report)) return
        startedFor = position.text()?.chapterId
        publish(settings)
    }

    /** Stops it for good. */
    fun stop() {
        resumeWhenBack = false
        clear()
    }

    /** The reader is opening or leaving: whatever ran is gone. */
    fun reset() {
        startedFor = null
        stop()
    }

    /** The screen is covered: it stops, and coming back picks it up again. */
    fun pause() {
        if (!playing) return
        clear()
        resumeWhenBack = true
    }

    /** The screen is back: what [pause] interrupted runs again, if it still can. */
    fun resume() {
        if (!resumeWhenBack) return
        resumeWhenBack = false
        start()
    }

    /** Another chapter is on screen, or none: the scroll of the one it started on is over. */
    fun guardChapter() {
        if (playing && position.text()?.chapterId != startedFor) stop()
    }

    /** A report while it plays. True when the text has been scrolled to its end, which stops it. */
    fun reachedEnd(viewport: ReaderEvent.NovelViewport): Boolean {
        if (!playing || !position.restedAtEnd(viewport)) return false
        stop()
        return true
    }

    /** The settings changed: a new speed applies at once, and a paged layout ends the scroll. */
    fun follow(settings: NovelReaderSettings) {
        if (!playing) return
        if (settings.readingMode.isPaged) {
            stop()
        } else if (host.current.autoScroll.pointsPerSecond != settings.autoScrollSpeed) {
            publish(settings)
        }
    }

    private fun publish(settings: NovelReaderSettings) {
        host.update { it.copy(autoScroll = ReaderAutoScroll(playing = true, pointsPerSecond = settings.autoScrollSpeed)) }
    }

    private fun clear() {
        if (playing) host.update { it.copy(autoScroll = ReaderAutoScroll()) }
    }
}
