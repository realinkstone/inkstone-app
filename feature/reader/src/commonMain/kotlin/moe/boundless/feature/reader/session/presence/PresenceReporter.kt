package moe.boundless.feature.reader.session.presence

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.chapters.SessionFacts

/**
 * What the reader tells the rest of the system while it reads: Discord Rich Presence and Handoff, and the gate that can end the
 * reader. Every call goes through `runDetached`, so a slice that fails never breaks reading, and nothing is told while history is
 * paused (incognito keeps a read off Discord and off Handoff). Used on the lane only.
 */
internal class PresenceReporter(
    private val host: ReaderHost,
    private val facts: SessionFacts,
) {
    private var shown: Boolean = false
    private var published: Boolean = false

    /** A chapter is on screen: Discord shows it and Handoff offers it. */
    suspend fun chapterOpened(session: ReadingSession) {
        if (!facts.recording()) return
        runDetached(onFailure = {}) {
            host.services.seams.presence
                .reading(session)
        }
        shown = true
        publish(session)
    }

    /** The position moved on: Handoff offers the latest. Discord names the chapter, not the place in it. */
    suspend fun position(session: ReadingSession) {
        if (!facts.recording()) return
        publish(session)
        if (shown && session.page != null) {
            runDetached(onFailure = {}) {
                host.services.seams.presence
                    .page(session)
            }
        }
    }

    /** The reader is in front again after a stop: Discord shows the chapter once more. */
    suspend fun screenStarted(session: ReadingSession?) {
        if (shown || session == null || !facts.recording()) return
        runDetached(onFailure = {}) {
            host.services.seams.presence
                .reading(session)
        }
        shown = true
    }

    /** The reader is covered or in the background: Discord goes back to the screen the app was on. */
    suspend fun stopped() {
        withContext(NonCancellable) {
            if (!shown) return@withContext
            shown = false
            runDetached(onFailure = {}) {
                host.services.seams.presence
                    .stopped()
            }
        }
    }

    /** The reader is closing: presence stops and Handoff has nothing left to offer. */
    suspend fun closed() {
        stopped()
        withContext(NonCancellable) {
            if (!published) return@withContext
            published = false
            runDetached(onFailure = {}) {
                host.services.seams.handoff
                    .clear()
            }
        }
    }

    /** Runs [onClosed] once, the moment the reading gate turns closed (parental reading hours, the safety lease). */
    fun watchGate(onClosed: suspend () -> Unit) {
        host.scope.launch(host.lane) {
            var closedNow = false
            runDetached(onFailure = {}) {
                host.services.seams.gate.open
                    .first { !it }
                closedNow = true
            }
            if (closedNow) onClosed()
        }
    }

    private suspend fun publish(session: ReadingSession) {
        published = true
        runDetached(onFailure = {}) {
            host.services.seams.handoff
                .publish(session)
        }
    }

    /** The copy of the Flutter reading restricted dialog, which the reader shows when the gate closes. */
    companion object {
        /** What the reader says as it closes because reading is no longer allowed. */
        const val GATE_MESSAGE: String = "Reading is limited to reading hours, or this title is restricted."
    }
}
