package moe.boundless.feature.reader.comic

import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.comic.input.AutoPlay
import moe.boundless.feature.reader.comic.input.ButtonActions
import moe.boundless.feature.reader.comic.input.ComicPosition
import moe.boundless.feature.reader.comic.input.KeyRouter
import moe.boundless.feature.reader.comic.input.PageFlash
import moe.boundless.feature.reader.comic.input.PageMoves
import moe.boundless.feature.reader.comic.input.TapOutcome
import moe.boundless.feature.reader.comic.input.TapRules
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.session.ReaderController
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.ReaderSession
import moe.boundless.feature.reader.session.StepCause

/**
 * What a reader does to a comic: tap zones and the custom grid, keys, the paged step, zoom commands, the scrubber (a paged comic
 * inverts the share with `PagedProgress.cellOf`), the floating buttons, auto scroll and auto page turn (`TurnPage.auto`), the
 * reading mode actions and the e-ink flash. It answers with commands and state, and with chapter steps through `host.steps`.
 *
 * It is offered every event after the session and before the flow, and it sees `ComicViewport` on its way to the flow (it returns
 * false for it), which is how it knows the cell in view, a turn that landed and the end of a strip. A paged step is one `TurnPage`:
 * the renderer pans a page taller than its cell first (`PagedPan`) and turns when there is nothing left to pan, and off the first
 * or last cell the step is the chapter's. The pinch and double tap zoom and the zoom buttons stay in the renderer; the zoom keys
 * are commands. `PullReleased` and `PagedOverscroll` are the flow's.
 */
internal class ComicInputController(
    private val host: ReaderHost,
) : ReaderController {
    private val position = ComicPosition(host)
    private val flash = PageFlash(host)
    private val autoPlay: AutoPlay = AutoPlay(host, position) { forward, auto -> moves.turn(forward, auto) }
    private val moves: PageMoves = PageMoves(host, position, flash, autoPlay)
    private val keys = KeyRouter(host, moves)
    private val buttons = ButtonActions(host, autoPlay)

    override suspend fun handle(event: ReaderEvent): Boolean {
        if (host.current.kind != ReaderKind.Comic) return false
        return when (event) {
            is ReaderEvent.Tap -> tap(event)
            is ReaderEvent.Key -> keys.handle(event.press)
            is ReaderEvent.StepPage -> step(event.forward)
            is ReaderEvent.ScrubTo -> answered { moves.scrub(event.fraction) }
            is ReaderEvent.JumpToPage -> answered { moves.jump(event.page) }
            ReaderEvent.ToggleAutoScroll -> answered { autoPlay.toggle() }
            is ReaderEvent.SetAutoPlaySpeed -> answered { buttons.setAutoPlaySpeed(event.value) }
            is ReaderEvent.TouchingPages -> answered { autoPlay.touching = event.touching }
            is ReaderEvent.RunFloating -> buttons.floating(event.button)
            ReaderEvent.CycleReadingMode -> answered { buttons.cycleMode() }
            ReaderEvent.ToggleReadingDirection -> answered { buttons.flipDirection() }
            is ReaderEvent.ComicViewport -> observed(event)
            ReaderEvent.ScreenStopped -> unanswered { autoPlay.pause() }
            ReaderEvent.ScreenStarted -> unanswered { autoPlay.resume() }
            else -> false
        }
    }

    override suspend fun onOpened(session: ReaderSession) {
        position.reset()
        flash.reset()
        autoPlay.reset()
    }

    override suspend fun onClosing() {
        autoPlay.reset()
    }

    override suspend fun onDestroyed() {
        autoPlay.release()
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

    // The menu and accessibility step: one page forward or back whatever the key settings say.
    private suspend fun step(forward: Boolean): Boolean {
        host.chrome.activity()
        moves.advance(forward, StepCause.Key)
        return true
    }

    private suspend fun tap(tap: ReaderEvent.Tap): Boolean {
        val settings = host.current.comicSettings
        // The finger that lifted off a running auto scroll must not also turn a page. Only a strip auto scrolls.
        val ordinary = !tap.secondary && !tap.longTap
        val cooling = ordinary && settings.readingMode.isLongStrip && autoPlay.withinTapCooldown(settings)
        // Inside the cooldown a tap still shows or hides the controls, so a middle tap is never lost; it only never turns a page.
        if (cooling) {
            if (TapRules.resolve(settings, tap.x, tap.y, tap.longTap, autoPlay.playing) == TapOutcome.ToggleChrome) host.chrome.toggle()
            return true
        }
        host.chrome.activity()
        // A right or two finger click opens the page actions whatever Show Actions On Long Tap says: a mouse has no long press to spare.
        if (tap.secondary) {
            openPageActions(tap)
            return true
        }
        when (val outcome = TapRules.resolve(settings, tap.x, tap.y, tap.longTap, autoPlay.playing)) {
            is TapOutcome.Advance -> moves.advance(outcome.forward, StepCause.TapZone)
            is TapOutcome.Chapter -> host.steps.step(outcome.forward, StepCause.TapZone)
            TapOutcome.ToggleChrome -> host.chrome.toggle()
            TapOutcome.PageActions -> openPageActions(tap)
            TapOutcome.StopAutoScroll -> autoPlay.stop()
            TapOutcome.Idle -> Unit
        }
        return true
    }

    // The sheet holds ids only, so it is opened here. A strip tap names the page under the finger; a paged one is the cell in view.
    private fun openPageActions(tap: ReaderEvent.Tap) {
        val chapterId = tap.chapterId ?: position.chapterId() ?: return
        val page = tap.page ?: position.page()
        host.update { it.copy(sheet = ReaderSheet.PageActions(chapterId, page)) }
    }

    // The renderer's report, seen on its way to the flow, which is why the answer is false.
    private fun observed(viewport: ReaderEvent.ComicViewport): Boolean {
        val before = position.last
        position.observe(viewport)
        if (before == null || before.chapterId != viewport.chapterId) {
            flash.reset()
        } else if (viewport.cellCount > 0 && before.cellCount > 0 && viewport.cell != before.cell && position.book()?.landing == null) {
            // A page changed by anyone starts an auto page turn's wait again and may flash. The landing moves the viewport to the
            // place it restores, which is not a turn.
            autoPlay.restartWait()
            flash.cellChanged()
        }
        autoPlay.onViewport(viewport)
        return false
    }
}
