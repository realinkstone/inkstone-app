package moe.boundless.feature.reader.session.chapters

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.feature.reader.platform.AccountProgressSink
import moe.boundless.feature.reader.platform.AutoDeleteSink
import moe.boundless.feature.reader.platform.HandoffPublisher
import moe.boundless.feature.reader.platform.ReadingGate
import moe.boundless.feature.reader.platform.ReadingPresence
import moe.boundless.feature.reader.platform.TrackerSink

/** Records what the reader tells Discord. [failing] makes every call throw, as a broken slice would. */
internal class RecordingPresence(
    private val failing: Boolean = false,
) : ReadingPresence {
    val shown = mutableListOf<ReadingSession>()
    var stops = 0

    override suspend fun reading(session: ReadingSession) {
        shown += session
        if (failing) error("presence is down")
    }

    override suspend fun stopped() {
        stops += 1
        if (failing) error("presence is down")
    }
}

/** Records what the reader offers to Handoff. */
internal class RecordingHandoff(
    private val failing: Boolean = false,
) : HandoffPublisher {
    val published = mutableListOf<ReadingSession>()
    var clears = 0

    override suspend fun publish(session: ReadingSession) {
        published += session
        if (failing) error("handoff is down")
    }

    override suspend fun clear() {
        clears += 1
        if (failing) error("handoff is down")
    }
}

/** Records the pushes to the account, with the wall time of each when [now] is given. */
internal class RecordingAccount(
    private val failing: Boolean = false,
    private val now: () -> Long = { 0L },
) : AccountProgressSink {
    val pushes = mutableListOf<Triple<ChapterRef, Double, Long>>()
    val finished = mutableListOf<ChapterRef>()

    override suspend fun progress(
        chapter: ChapterRef,
        fraction: Double,
    ) {
        pushes += Triple(chapter, fraction, now())
        if (failing) error("account is down")
    }

    override suspend fun finished(chapter: ChapterRef) {
        finished += chapter
        if (failing) error("account is down")
    }
}

/** One finished chapter as the trackers hear it. */
internal data class TrackedFinish(
    val series: SeriesRef,
    val chapterNumber: Double,
    val totalChapters: Int,
)

/** Records the completions that reach the trackers. */
internal class RecordingTrackers(
    private val failing: Boolean = false,
) : TrackerSink {
    val finished = mutableListOf<TrackedFinish>()

    override suspend fun finished(
        series: SeriesRef,
        chapterNumber: Double,
        totalChapters: Int,
    ) {
        finished += TrackedFinish(series, chapterNumber, totalChapters)
        if (failing) error("trackers are down")
    }
}

/** Records the chapters auto delete is told about. */
internal class RecordingAutoDelete(
    private val failing: Boolean = false,
) : AutoDeleteSink {
    val finished = mutableListOf<ChapterRef>()

    override suspend fun finished(chapter: ChapterRef) {
        finished += chapter
        if (failing) error("auto delete is down")
    }
}

/** A reading gate a test closes. */
internal class SwitchGate(
    initiallyOpen: Boolean = true,
) : ReadingGate {
    private val state = MutableStateFlow(initiallyOpen)
    override val open: StateFlow<Boolean> = state

    fun close() {
        state.value = false
    }
}
