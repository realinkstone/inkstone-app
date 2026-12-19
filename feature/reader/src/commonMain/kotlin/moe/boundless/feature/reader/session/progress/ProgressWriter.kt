package moe.boundless.feature.reader.session.progress

import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ProgressCadence
import moe.boundless.data.library.ReadOrigin
import moe.boundless.data.library.RecordResult
import moe.boundless.feature.reader.open.OpenResult
import moe.boundless.feature.reader.rules.ProgressTracker
import moe.boundless.feature.reader.rules.ProgressWrite
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.session.ProgressSink
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.chapters.Lookahead
import moe.boundless.feature.reader.session.chapters.SessionFacts
import moe.boundless.feature.reader.session.presence.PresenceReporter

/**
 * Where the viewport's movement becomes history. One delayed write is armed by the first movement that differs enough from the
 * last write and fires four seconds later; an idle reader arms nothing. The position goes to the account at most every 45
 * seconds while the reader keeps moving, and always with a flush. Finishing a chapter records 1.0, marks it read and raises the
 * completion seams. A position that was asked for and has not landed is held in place of 0 (`ProgressTracker`). Used on the lane
 * only; every write that must not be lost runs not cancellable.
 */
internal class ProgressWriter(
    private val host: ReaderHost,
    private val facts: SessionFacts,
    private val time: ReadingTime,
    private val presence: PresenceReporter,
    private val lookahead: Lookahead,
) : ProgressSink {
    private val tracker = ProgressTracker()
    private val finishedThisVisit = mutableSetOf<String>()
    private val finishing = mutableSetOf<String>()
    private var writeJob: Job? = null

    // True from arming the delay until it fires or is dropped; the tracker keeps its own flag, which a drop must also clear.
    private var armed: Boolean = false
    private var dirty: Boolean = false
    private var reported: Double = 0.0
    private var reportedPage: Int? = null
    private var reportedPageCount: Int? = null

    // The last position written locally whose push the 45 second cadence held back, until a push, a new chapter or a finish.
    private var held: HeldPush? = null

    // The strip holds more than one chapter: a report may name another of them, and it counts only with its chapter's range.
    private var stitched: Boolean = false

    /**
     * The chapter in view changed while a stitched strip was showing (the report names another chapter of the list), at its own
     * share or null when the report did not say. The stepper answers it: it moves the chapter on screen and returns whether the
     * id was one of the list's.
     */
    var viewSwitch: suspend (chapterId: String, at: Double?) -> Boolean = { _, _ -> false }

    /** The share the tracker last heard for the chapter on screen, or the held seed before it has: where a reload puts the reader. */
    val currentFraction: Double get() = reported

    /**
     * A chapter is on screen: the tracker starts on it with [seed] (the position to hold until the view lands, or null) and its
     * history row is written unless history is paused; the time from here counts for it. The row is the tracker's last write, so a
     * move too small to matter does not write again, and it goes to the account like any first write. [freshBook] is false for a
     * chapter that came into view in a stitched strip, whose book stays; its row is written [at] its own share, or at its top
     * when the report did not say, so a chapter scrolled back into keeps where the reader is.
     */
    suspend fun entered(
        index: Int,
        seed: Double?,
        freshBook: Boolean = true,
        at: Double? = null,
    ) {
        val id = facts.idAt(index) ?: return
        cancelWrite()
        tracker.open(id, seed, at ?: 0.0)
        if (freshBook) stitched = false
        tracker.trustworthy = !stitched || at != null
        dirty = false
        held = null
        finishedThisVisit.remove(id)
        time.chapter = null
        val first = tracker.flush(host.now())
        reported = first?.fraction ?: 0.0
        reportedPage = null
        reportedPageCount = null
        // Handoff and presence hear of the chapter from the caller, which names it once.
        if (first != null) persist(first, handoff = false) else record(index, 0.0, handoff = false)
        if (freshBook) downloadAhead(index)
    }

    // Download Ahead: the chapters after the one that came into view queue as background downloads.
    private suspend fun downloadAhead(index: Int) {
        val ready = facts.ready ?: return
        val upcoming = ready.list.chapters.drop(index + 1)
        if (upcoming.isEmpty()) return
        val seams = host.services.seams
        runDetached(onFailure = {}) { seams.ahead.opened(host.chapter.series, ready.details.title, ready.details.image, upcoming) }
    }

    override suspend fun moved(
        chapterId: String,
        fraction: Double,
        page: Int?,
        pageCount: Int?,
        chapterRange: Boolean,
    ) {
        if (facts.closed) return
        if (facts.ready == null) return
        // A stitched strip's own scroll is a share over every chapter in it; its report is one chapter's only with the range.
        val own = !stitched || chapterRange
        if (chapterId != facts.idAt(facts.index)) {
            // A late report of the chapter just left must not pull the reader back; a stitched strip legitimately moves on.
            if (!stitched || !viewSwitch(chapterId, fraction.takeIf { own })) return
        }
        tracker.trustworthy = own
        reported = fraction.coerceIn(0.0, 1.0)
        reportedPage = page
        reportedPageCount = pageCount
        dirty = true
        if (tracker.moved(chapterId, fraction)) armWrite()
        if (!stitched) lookahead.onMoved(fraction, page)
    }

    override suspend fun landed() {
        tracker.landed()
    }

    override suspend fun finished(chapterId: String) {
        finishChapter(chapterId)
    }

    // A write armed before the stitch keeps the share of the one chapter there was, so it stands.
    override suspend fun stitched(on: Boolean) {
        stitched = on
        if (!on) tracker.trustworthy = true
    }

    /**
     * Writes everything pending now: the reading time up to this moment and, when the viewport moved since the last write, the
     * position. Nothing is written twice: a second call with nothing new does nothing, which is what lets the destroy hook run
     * after a stop. Not cancellable.
     */
    suspend fun settle() {
        withContext(NonCancellable) {
            time.pause()
            time.credit()
            leaving()
        }
    }

    /**
     * [chapterId] was read to its end: records 1.0, marks it read, and tells the trackers, the account and auto delete. Once a
     * visit: finishing it again without leaving and coming back does nothing more. The read mark is written in incognito too.
     */
    suspend fun finishChapter(chapterId: String) {
        val ready = facts.ready ?: return
        val index = facts.indexOf(chapterId)
        val ref = facts.refAt(index) ?: return
        if (chapterId in finishedThisVisit || !finishing.add(chapterId)) return
        try {
            finishNow(ready, index, ref, chapterId)
        } finally {
            finishing.remove(chapterId)
        }
    }

    private suspend fun finishNow(
        ready: OpenResult.Ready,
        index: Int,
        ref: ChapterRef,
        chapterId: String,
    ) {
        withContext(NonCancellable) {
            // A write armed before the end would put a lower share over the 1.0 recorded below, and so would a late push.
            if (index == facts.index) {
                cancelWrite()
                dirty = false
            }
            if (held?.ref?.chapterId == chapterId) held = null
            val marked = host.services.readMarks.markRead(ref.series, listOf(chapterId), ReadOrigin.Reader)
            // A write that failed leaves the chapter open to another try in this visit.
            if (marked is Outcome.Success) {
                finishedThisVisit.add(chapterId)
            } else if (marked is Outcome.Failure) {
                host.services.errorLog.record("Marking a chapter read failed: ${marked.error.message}", LogLevel.Warning)
            }
            if (facts.recording()) {
                tracker.finish(chapterId, host.now())
                record(index, 1.0)
            }
            val number = ready.list.chapters[index].number
            val seams = host.services.seams
            // With "Pause Tracker and Cloud Progress" on, a chapter finished in incognito is told to neither, now or later.
            val paused =
                !facts.recording() &&
                    host.services.safety.settings
                        .first()
                        .pauseTrackersWhileIncognito
            if (!paused) {
                runDetached(onFailure = {}) { seams.account.finished(ref) }
                runDetached(onFailure = {}) { seams.trackers.finished(ref.series, number, ready.list.chapters.size) }
            }
            // A download is only removed for a chapter that really is marked read.
            if (marked is Outcome.Success && autoDeletes(ready.kind)) runDetached(onFailure = {}) { seams.autoDelete.finished(ref) }
        }
    }

    /**
     * Writes the position of the chapter on screen before the reader leaves it, unless it was written or cannot be trusted. The
     * account always hears the last position here: a write the cadence held back is pushed now when nothing newer is dirty.
     */
    suspend fun leaving() {
        withContext(NonCancellable) {
            val ended = tracker.reachedEnd()
            cancelWrite()
            if (dirty) {
                dirty = false
                tracker.flush(host.now())?.let { persist(it) }
            }
            pushHeld()
            // Read to its end and left without stepping on: marked read now (a finished chapter is never marked twice in a visit).
            ended?.let { finishChapter(it) }
        }
    }

    /** History resumed mid chapter: the chapter on screen gets its row at the position it is at, so the time from here counts for it. */
    suspend fun writeCurrent() {
        withContext(NonCancellable) { record(facts.index, reported, handoff = false) }
    }

    /** Stops the pending write; a chapter change or a close ends it. */
    fun cancelWrite() {
        writeJob?.cancel()
        writeJob = null
        if (!armed) return
        armed = false
        // The tracker would call the dropped delay pending and refuse every later move; due() ends that and its answer is not used.
        tracker.due(host.now())
    }

    private fun autoDeletes(kind: ReaderKind): Boolean =
        when (kind) {
            ReaderKind.Comic -> host.settings.comics.autoDeleteReadChapters
            ReaderKind.Novel -> host.settings.novels.autoDeleteReadChapters
        }

    private fun armWrite() {
        cancelWrite()
        armed = true
        writeJob =
            host.scope.launch(host.lane) {
                delay(ProgressCadence.WRITE_INTERVAL_MILLIS)
                withContext(NonCancellable) {
                    armed = false
                    val write = tracker.due(host.now())
                    dirty = false
                    if (write != null) persist(write)
                }
            }
    }

    private suspend fun persist(
        write: ProgressWrite,
        handoff: Boolean = true,
    ) {
        val index = facts.indexOf(write.chapterId)
        val ref = facts.refAt(index) ?: return
        if (!record(index, write.fraction, handoff)) return
        if (write.pushToAccount) {
            held = null
            pushToAccount(ref, write.fraction)
        } else {
            held = HeldPush(ref, write.fraction)
        }
    }

    // Nothing is pushed for a stretch without history, so a position held back before the switch is dropped.
    private suspend fun pushHeld() {
        val pending = held ?: return
        held = null
        if (facts.recording()) pushToAccount(pending.ref, pending.fraction)
    }

    private suspend fun pushToAccount(
        ref: ChapterRef,
        fraction: Double,
    ) {
        runDetached(onFailure = {}) {
            host.services.seams.account
                .progress(ref, fraction)
        }
        // A reader's own server hears the page too; the sink ignores every other source and throttles itself.
        val page = reportedPage?.plus(1)
        val count = reportedPageCount
        runDetached(onFailure = {}) {
            host.services.seams.source
                .progress(ref, fraction, page, count)
        }
    }

    private class HeldPush(
        val ref: ChapterRef,
        val fraction: Double,
    )

    // True when the row was written. A paused history writes nothing; ReadingTime drops the time of such a stretch.
    private suspend fun record(
        index: Int,
        fraction: Double,
        handoff: Boolean = true,
    ): Boolean {
        val ready = facts.ready ?: return false
        val ref = facts.refAt(index) ?: return false
        if (!facts.recording()) {
            time.chapter = null
            return false
        }
        val session = HistoryRows.sessionOf(host.chapter.series, ready, index, fraction, reportedPage?.plus(1), reportedPageCount)
        val written = host.services.recorder.record(session)
        if (written !is Outcome.Success || written.value != RecordResult.Recorded) return false
        time.chapter = ref
        if (handoff) presence.position(session)
        return true
    }
}
