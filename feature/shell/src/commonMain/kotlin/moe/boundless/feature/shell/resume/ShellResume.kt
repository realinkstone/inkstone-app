package moe.boundless.feature.shell.resume

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.presence.HandoffTarget
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.shell.ContinueButton
import moe.boundless.feature.shell.QuickOpenSections
import moe.boundless.feature.shell.ShellDestination
import kotlin.time.Duration.Companion.seconds

/**
 * How long a link or a tap waits for the stores that the hide rules read (the Flutter `_storeWait`): a cold start can ask before
 * they have loaded.
 */
internal val STORE_WAIT = 5.seconds

/**
 * Everything the shell does about continuing to read: the button over the Library, the Mac sidebar sections, the resume that
 * both and `boundless://continue` end in, and the one rule that a second resume while one runs is ignored (the Flutter
 * `_openingHistoryEntry`). It publishes through three callbacks and works on [scope], the holder's, so it stops with the holder.
 *
 * Used on the main thread only.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ShellResume(
    private val scope: CoroutineScope,
    private val feeds: ResumeFeeds,
    private val gates: ShellGates,
    private val resumer: TitleResumer,
    private val installed: InstalledSourceRepository,
    private val onButton: (ContinueButton?) -> Unit,
    private val onQuickOpen: (QuickOpenSections) -> Unit,
    private val onOpen: (ShellDestination) -> Unit,
    private val recordFor: suspend (HandoffTarget) -> HistoryRecord,
) {
    private var buttonRecord: HistoryRecord? = null
    private var quickOpen: QuickOpen = QuickOpen.None
    private var resuming = false

    /**
     * Keeps the button in step with History while [wanted] is true, and takes it away, collecting nothing, while it is false
     * (the switch off, another tab in front, a docked sidebar).
     */
    fun watchButton(wanted: Flow<Boolean>) {
        scope.launch {
            wanted
                .distinctUntilChanged()
                .flatMapLatest { on -> if (on) feeds.target() else flowOf(null) }
                .collect { record ->
                    buttonRecord = record
                    onButton(record?.let { ContinueButton(it.series, it.title, it.chapterLabel) })
                }
        }
    }

    /** Keeps the Mac sidebar sections in step with History and the library. Called on a Mac only. */
    fun watchQuickOpen() {
        scope.launch {
            feeds.quickOpen().collect {
                quickOpen = it
                onQuickOpen(it.sections)
            }
        }
    }

    /** The reader tapped the button: resume the title it shows. */
    fun resumeButton() {
        buttonRecord?.let(::resume)
    }

    /** The reader tapped the row [key]: a Continue Reading row resumes the title, an Updates row opens its page. */
    fun openQuickRow(key: String) {
        val sections = quickOpen.sections
        val reading = sections.continueReading.firstOrNull { it.key == key }
        if (reading != null) {
            quickOpen.records.firstOrNull { it.series == reading.series }?.let(::resume)
            return
        }
        val updated = sections.updates.firstOrNull { it.key == key } ?: return
        onOpen(ShellDestination.OpenSeries(updated.series))
    }

    /**
     * `boundless://continue`: waits for the stores, then resumes what the button would open. [onNothing] runs when there is nothing
     * to resume, which the Flutter app answers with the Library tab.
     */
    fun continueFromLink(onNothing: () -> Unit) {
        scope.launch {
            val record = feeds.liveTarget(STORE_WAIT)
            if (record == null) onNothing() else resumeNow(record)
        }
    }

    /**
     * The owner's other device was reading [target]: this device's own history row for that chapter when it has one, with the progress
     * the other device reached, else a row made from what it said. It opens like Continue Reading does, so the same gates apply.
     */
    fun openHandoff(target: HandoffTarget) {
        scope.launch { resumeNow(recordFor(target)) }
    }

    private fun resume(record: HistoryRecord) {
        scope.launch { resumeNow(record) }
    }

    private suspend fun resumeNow(record: HistoryRecord) {
        if (resuming) return
        resuming = true
        try {
            val gate = gates.current(STORE_WAIT)
            val source = installed.get(record.series.sourceId)
            onOpen(
                when (val outcome = resumer.resume(record, source, gate.rules)) {
                    is ResumeOutcome.Chapter -> ShellDestination.OpenChapter(outcome.chapter)
                    is ResumeOutcome.SeriesPage -> ShellDestination.OpenSeries(outcome.series)
                },
            )
        } finally {
            resuming = false
        }
    }

    /** Builds the pieces over the [ResumeStores]. */
    companion object {
        /** The resume machinery over [stores], working on [scope] and publishing through the three callbacks. */
        fun of(
            scope: CoroutineScope,
            stores: ResumeStores,
            onButton: (ContinueButton?) -> Unit,
            onQuickOpen: (QuickOpenSections) -> Unit,
            onOpen: (ShellDestination) -> Unit,
            now: () -> Long,
        ): ShellResume {
            val gates = ShellGates(stores.content, stores.libraryContent, stores.installed)
            val feeds = ResumeFeeds(stores.history, stores.incognito, stores.pages, gates, UpdatedTitles(stores.pages))
            val resumer = TitleResumer(stores.runtime, stores.readMarks)
            val recordFor: suspend (HandoffTarget) -> HistoryRecord = { target ->
                HandoffRecords.of(target, stores.history.records.first(), now())
            }
            return ShellResume(scope, feeds, gates, resumer, stores.installed, onButton, onQuickOpen, onOpen, recordFor)
        }
    }
}
