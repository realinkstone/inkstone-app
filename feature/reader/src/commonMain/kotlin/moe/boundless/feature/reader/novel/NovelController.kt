package moe.boundless.feature.reader.novel

import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.novel.find.NovelFind
import moe.boundless.feature.reader.novel.viewport.NovelAutoScroll
import moe.boundless.feature.reader.novel.viewport.NovelEdges
import moe.boundless.feature.reader.novel.viewport.NovelKeys
import moe.boundless.feature.reader.novel.viewport.NovelMoves
import moe.boundless.feature.reader.novel.viewport.NovelPageFlash
import moe.boundless.feature.reader.novel.viewport.NovelPosition
import moe.boundless.feature.reader.novel.viewport.NovelReflow
import moe.boundless.feature.reader.novel.viewport.NovelReplace
import moe.boundless.feature.reader.novel.viewport.NovelSettingsActions
import moe.boundless.feature.reader.novel.viewport.NovelTaps
import moe.boundless.feature.reader.novel.viewport.NovelViewportReports
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.session.ReaderController
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.ReaderSession

/**
 * What a reader does to a novel (design sections 5.4 and 11): the viewport and its character share, the landing, taps and keys,
 * the page steps and the scrubber, edge navigation, auto scroll, the e-ink flash, the type size and layout buttons, Find in
 * Chapter, the status footer and the text replacement rules. Marks, the selection and the answers to the one time selection offer are
 * `NovelMarksController`'s.
 *
 * It is offered every event after the session and the comic parts, and answers only while the open reader is a novel. The renderer
 * (ADR 0017) lays the text out and reports `NovelViewport` as geometry and a place; this derives the progress, writes it through
 * `host.progress`, and sends back commands (turn a page, scroll most of a viewport, flash) and landings (a place in the chapter the
 * renderer puts the viewport at once: the resume position, a scrub, a jump, a hit of Find, the place kept through a reflow). The
 * work lives in `viewport` and `find` beside this file.
 */
internal class NovelController(
    private val host: ReaderHost,
) : ReaderController {
    private val position = NovelPosition(host)
    private val flash = NovelPageFlash(host)
    private val autoScroll = NovelAutoScroll(host, position)
    private val edges = NovelEdges(host, position)
    private val moves = NovelMoves(host, position)
    private val taps = NovelTaps(host, moves, autoScroll)
    private val settings = NovelSettingsActions(host)
    private val find = NovelFind(host, position, autoScroll)
    private val keys = NovelKeys(host, moves, taps, settings, find::close)
    private val reports = NovelViewportReports(host, position, flash, autoScroll, edges)
    private val reflow = NovelReflow(host, position, autoScroll)
    private val replace = NovelReplace(host, position)

    override suspend fun handle(event: ReaderEvent): Boolean {
        if (host.current.kind != ReaderKind.Novel) return false
        upkeep()
        return when (event) {
            is ReaderEvent.NovelViewport -> answered { reports.handle(event) }

            is ReaderEvent.Tap -> answered { taps.tap(event) }

            is ReaderEvent.Key -> keys.handle(event.press)

            is ReaderEvent.StepPage -> answered { step(event.forward) }

            is ReaderEvent.ScrubTo -> answered { moves.scrub(event.fraction) }

            is ReaderEvent.JumpToPage -> answered { moves.jump(event.page) }

            ReaderEvent.ToggleAutoScroll -> answered { autoScroll.toggle() }

            // The renderer yields to a finger itself; there is no auto page turn in a novel for the holder to hold back.
            is ReaderEvent.TouchingPages -> true

            is ReaderEvent.PullReleased -> answered { edges.pullReleased(event.direction, event.distance) }

            is ReaderEvent.PagedOverscroll -> answered { edges.pagedOverscroll(event.forward, event.distance) }

            is ReaderEvent.StepFontSize -> answered { settings.stepFont(event.increase) }

            ReaderEvent.ToggleNovelLayout -> answered { settings.toggleLayout() }

            ReaderEvent.ToggleReadingDirection -> answered { settings.toggleDirection() }

            is ReaderEvent.SetReplaceAll, is ReaderEvent.SetReplaceRule -> replace.handle(event)

            ReaderEvent.OpenFind -> answered { find.open() }

            is ReaderEvent.FindQuery -> answered { find.query(event.text) }

            is ReaderEvent.FindStep -> answered { find.step(event.delta) }

            ReaderEvent.CloseSheet -> unanswered { find.sheetClosing() }

            ReaderEvent.ScreenStopped -> unanswered { autoScroll.pause() }

            ReaderEvent.ScreenStarted -> unanswered { autoScroll.resume() }

            else -> false
        }
    }

    override suspend fun onOpened(session: ReaderSession) {
        position.forget()
        flash.reset()
        autoScroll.reset()
        edges.reset()
        if (session.ready.kind == ReaderKind.Novel) {
            reflow.start()
            replace.start()
        } else {
            reflow.stop()
            replace.stop()
        }
    }

    override suspend fun onClosing() {
        autoScroll.reset()
        reflow.stop()
        replace.stop()
    }

    override suspend fun onDestroyed() {
        reflow.stop()
        replace.stop()
    }

    // The body is built by the opener and the stepper, which this controller cannot reach, so what has to be true of it is made
    // true before each event: the name follows the rules, the hits follow the text, and a scroll belongs to its chapter.
    private fun upkeep() {
        replace.sync()
        find.sync()
        autoScroll.guardChapter()
        edges.guardChapter()
    }

    // The step of the menu and of accessibility: one page whatever the key direction and inversion settings say.
    private suspend fun step(forward: Boolean) {
        host.chrome.activity()
        moves.advance(forward)
    }

    // Runs [work] for an event this controller answers.
    private inline fun answered(work: () -> Unit): Boolean {
        work()
        return true
    }

    // Runs [work] for an event every controller sees: the answer stays false so the others get it.
    private inline fun unanswered(work: () -> Unit): Boolean {
        work()
        return false
    }
}
