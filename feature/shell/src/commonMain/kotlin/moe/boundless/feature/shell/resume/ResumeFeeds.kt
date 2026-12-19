package moe.boundless.feature.shell.resume

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.navigation.ContinueReading
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.ReadingHistory
import moe.boundless.feature.shell.QuickOpenSections
import moe.boundless.feature.shell.recordsEvery
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The Mac sidebar sections, with the newest record of each Continue Reading row so that a tap on the row can resume it. */
internal data class QuickOpen(
    val records: List<HistoryRecord>,
    val sections: QuickOpenSections,
) {
    /** What there is before the stores have answered. */
    companion object {
        val None: QuickOpen = QuickOpen(emptyList(), QuickOpenSections())
    }
}

/**
 * What the Continue Reading button and the Mac sidebar show, read from the stores. Each feed is a cold flow: the store flows are
 * collected only while someone collects the feed, so a button that is not showing costs nothing (design section 14).
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ResumeFeeds(
    private val history: ReadingHistory,
    private val incognito: IncognitoSession,
    private val pages: LibraryPages,
    private val gates: ShellGates,
    private val updated: UpdatedTitles,
) {
    /** The record the button opens, now and after every change: the newest that nothing hides, none in incognito. */
    fun target(): Flow<HistoryRecord?> =
        combine(history.recordsEvery(HISTORY_GAP), incognito.active, gates.flow) { records, quiet, gate ->
            ContinueReading.target(records, quiet) { gate.hides(it) }
        }

    /** The Mac sidebar sections, now and after every change of History, the library, incognito or the rules. */
    fun quickOpen(): Flow<QuickOpen> =
        gates.flow.flatMapLatest { gate ->
            combine(entries(gate), updates(gate)) { entries, titles ->
                QuickOpen(
                    records = entries,
                    sections =
                        QuickOpenSections(
                            continueReading = entries.map { QuickOpenRows.continueRow(it, gate) },
                            updates = titles.map { QuickOpenRows.updateRow(it, gate) },
                        ),
                )
            }
        }

    /**
     * The record `boundless://continue` resumes: what the button would open, from the stores once they have answered (a link can
     * start the app cold), waiting at most [wait] for them as the Flutter `liveContinueTarget` does. A store that did not answer in
     * time reads as empty: no History is no target.
     */
    suspend fun liveTarget(wait: Duration): HistoryRecord? =
        coroutineScope {
            val records = async { withTimeoutOrNull(wait) { history.records.first() } }
            val gate = async { gates.current(wait) }
            val list = records.await() ?: return@coroutineScope null
            val current = gate.await()
            ContinueReading.target(list, incognito.active.value) { current.hides(it) }
        }

    private fun entries(gate: ShellGate): Flow<List<HistoryRecord>> =
        combine(history.recordsEvery(HISTORY_GAP), incognito.active) { records, quiet ->
            ContinueReading.entries(records, quiet) { gate.hides(it) }
        }

    /**
     * The Updates titles: read at once, then again after a change of the library, at most once per [REFRESH_GAP] with one trailing
     * read at the end of a burst, because the reader writes a place every few seconds and each write ticks. A read the database
     * refuses keeps the rows held; before any read has worked it gives an empty section, so Continue Reading is not held back.
     */
    private fun updates(gate: ShellGate): Flow<List<LibraryRow>> =
        flow {
            var answered = false
            pages.changes
                .onStart { emit(Unit) }
                .conflate()
                .collect {
                    val titles = updated.read(gate)
                    if (titles != null || !answered) emit(titles.orEmpty())
                    answered = true
                    delay(REFRESH_GAP)
                }
        }

    /** The pace of the Updates section. */
    companion object {
        /** The shortest time between two reads of the Updates titles. */
        val REFRESH_GAP: Duration = 500.milliseconds

        /** The shortest time between two reads of the whole History for these feeds. */
        val HISTORY_GAP: Duration = 1.seconds
    }
}
