package moe.boundless.feature.reader.session

import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.session.chapters.ChapterStepper
import moe.boundless.feature.reader.session.chapters.Lookahead
import moe.boundless.feature.reader.session.chapters.SessionFacts
import moe.boundless.feature.reader.session.presence.PresenceReporter
import moe.boundless.feature.reader.session.progress.HistoryRows
import moe.boundless.feature.reader.session.progress.ProgressWriter
import moe.boundless.feature.reader.session.progress.ReadingTime

/**
 * Chapter stepping and jumping, the generation guard, the lookahead of the next chapter, completion marks, progress writes into
 * the history, the reading clock and the presence seams (design sections 8 and 9). The same for both readers.
 *
 * It installs itself as [ReaderHost.steps] and [ReaderHost.progress] when built, so the other controllers ask it for chapter
 * changes and report movement to it. The work lives in the folders beside this file: `chapters` (stepping and loading),
 * `progress` (the history, the clock) and `presence` (Discord, Handoff, the reading gate).
 */
internal class SessionController(
    private val host: ReaderHost,
) : ReaderController {
    private val facts = SessionFacts(host)
    private val presence = PresenceReporter(host, facts)
    private val time = ReadingTime(host, facts)
    private val lookahead = Lookahead(host, facts)
    private val progress = ProgressWriter(host, facts, time, presence, lookahead)
    private val chapters = ChapterStepper(host, facts, progress, time, presence, lookahead)
    private var incognitoWatch: Job? = null
    private var gateShut: Boolean = false

    init {
        host.steps = chapters
        host.progress = progress
        progress.viewSwitch = chapters::enterInView
        presence.watchGate { closeBecauseGateShut() }
    }

    override suspend fun handle(event: ReaderEvent): Boolean {
        if (countsAsInput(event)) time.input()
        return when (event) {
            ReaderEvent.NextChapter -> {
                chapters.step(forward = true, cause = StepCause.Button)
                true
            }

            ReaderEvent.PreviousChapter -> {
                chapters.step(forward = false, cause = StepCause.Button)
                true
            }

            ReaderEvent.Retry -> {
                chapters.retry()
                true
            }

            ReaderEvent.Unlocked -> {
                chapters.unlocked()
                true
            }

            ReaderEvent.ScreenStarted -> {
                screenStarted()
                false
            }

            ReaderEvent.ScreenStopped -> {
                screenStopped()
                false
            }

            else -> {
                false
            }
        }
    }

    override suspend fun onOpened(session: ReaderSession) {
        // A reader the gate already shut, or one that is leaving, opens nothing and writes no row. The holder cleared the state when
        // it began opening, so a request made before that is asked again.
        if (facts.closed) {
            if (gateShut && host.current.navRequest == null) askToClose()
            return
        }
        val ready = session.ready
        chapters.reset()
        time.reset()
        watchIncognito()
        val seed = ready.start.fraction.takeIf { ready.start.isSeed }
        progress.entered(session.index, seed)
        presence.chapterOpened(HistoryRows.sessionOf(host.chapter.series, ready, session.index, progress.currentFraction))
    }

    override suspend fun onClosing() {
        leave()
    }

    override suspend fun onDestroyed() {
        if (host.session == null) return
        leave()
    }

    // Everything the reader owes before it goes: the position, the time, presence and Handoff. A second call finds nothing pending.
    private suspend fun leave() {
        facts.closed = true
        chapters.stop()
        time.stopTicker()
        progress.settle()
        presence.closed()
    }

    private suspend fun screenStarted() {
        if (facts.closed) return
        time.start()
        time.startTicker()
        val ready = facts.ready ?: return
        val index = facts.index
        presence.screenStarted(HistoryRows.sessionOf(host.chapter.series, ready, index, progress.currentFraction))
    }

    private suspend fun screenStopped() {
        time.stopTicker()
        progress.settle()
        presence.stopped()
    }

    // The gate closed (reading hours ended, the safety lease): what is pending is written, then the reader says why it left.
    private suspend fun closeBecauseGateShut() {
        gateShut = true
        if (facts.closed) return
        leave()
        askToClose()
    }

    private fun askToClose() {
        host.message(PresenceReporter.GATE_MESSAGE)
        host.navigate(ReaderDestination.Close)
    }

    // History paused or resumed mid chapter: the time so far is credited or dropped at the switch (see ReadingTime). Pausing takes
    // the chapter off Discord and Handoff; resuming gives the chapter on screen its row again and shows it once more.
    private fun watchIncognito() {
        incognitoWatch?.cancel()
        incognitoWatch =
            host.scope.launch(host.lane) {
                host.services.incognito.active.collect {
                    val recording = facts.recording()
                    if (facts.closed || !time.recordingChanged(recording)) return@collect
                    if (!recording) {
                        presence.closed()
                    } else {
                        progress.writeCurrent()
                        resumePresence()
                    }
                }
            }
    }

    private suspend fun resumePresence() {
        val ready = facts.ready ?: return
        presence.chapterOpened(HistoryRows.sessionOf(host.chapter.series, ready, facts.index, progress.currentFraction))
    }

    // Anything the reader does counts as reading; the housekeeping events the view sends back, and a lifecycle edge, do not.
    private fun countsAsInput(event: ReaderEvent): Boolean =
        when (event) {
            ReaderEvent.ScreenStarted,
            ReaderEvent.ScreenStopped,
            is ReaderEvent.NavHandled,
            is ReaderEvent.MessageShown,
            is ReaderEvent.CommandHandled,
            is ReaderEvent.LandingHandled,
            is ReaderEvent.ToastShown,
            is ReaderEvent.ArrivalShown,
            is ReaderEvent.PageDecoded,
            ReaderEvent.Unlocked,
            -> false

            else -> true
        }
}
