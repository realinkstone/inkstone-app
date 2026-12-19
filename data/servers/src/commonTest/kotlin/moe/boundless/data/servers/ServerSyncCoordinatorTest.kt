package moe.boundless.data.servers

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.ReadMarkChange
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadOrigin
import moe.boundless.data.library.ReadState
import moe.boundless.data.library.RemoteMark
import moe.boundless.data.servers.komga.KomgaBook
import moe.boundless.data.servers.komga.KomgaReadProgress
import moe.boundless.data.servers.sync.PendingProgress
import moe.boundless.data.servers.sync.PendingProgressStore
import moe.boundless.data.servers.sync.ProgressPusher
import moe.boundless.data.servers.sync.PushResult
import moe.boundless.data.servers.sync.ServerSyncCoordinator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

private class MemoryPending : PendingProgressStore {
    var saved: List<PendingProgress> = emptyList()

    override suspend fun load() = saved

    override suspend fun save(list: List<PendingProgress>) {
        saved = list
    }
}

private class Marks : ReadMarks {
    val bus = MutableSharedFlow<ReadMarkChange>(extraBufferCapacity = 16)
    val applied = mutableListOf<Pair<SeriesRef, List<RemoteMark>>>()
    override val changes: Flow<ReadMarkChange> = bus

    override suspend fun applyRemote(
        series: SeriesRef,
        marks: List<RemoteMark>,
    ): Outcome<Int> {
        applied += series to marks
        return Outcome.Success(marks.size)
    }

    override fun observe(series: SeriesRef): Flow<ReadState> = kotlinx.coroutines.flow.flowOf(ReadState.None)

    override suspend fun markRead(
        series: SeriesRef,
        chapterIds: Collection<String>,
        origin: ReadOrigin,
    ) = Outcome.Success(0)

    override suspend fun markUnread(
        series: SeriesRef,
        chapterIds: Collection<String>,
    ) = Outcome.Success(0)

    override suspend fun markAllUnread(series: Collection<SeriesRef>) = Outcome.Success(0)

    override suspend fun prune(
        series: SeriesRef,
        liveChapterIds: Set<String>,
    ) = Outcome.Success(0)
}

@OptIn(ExperimentalCoroutinesApi::class)
class ServerSyncCoordinatorTest {
    private val series = SeriesRef("server:abc123", "S1")

    private class Rig(
        scope: TestScope,
    ) {
        val marks = Marks()
        val pending = MemoryPending()
        val sent = mutableListOf<PendingProgress>()
        var answer: PushResult = PushResult.Done
        val sync =
            ServerSyncCoordinator(
                servers = FakeServerRepository(),
                readMarks = marks,
                pending = pending,
                pusher =
                    ProgressPusher { _, entry ->
                        sent += entry
                        answer
                    },
                errorLog = InMemoryErrorLog(),
                clock = FakeClock(),
                scope = scope.backgroundScope,
            )
    }

    @Test
    fun `a finished chapter is queued then pushed after the quiet time`() =
        runTest {
            val rig = Rig(this).also { it.sync.start() }
            runCurrent()
            rig.marks.bus.emit(ReadMarkChange(series, listOf("B1"), read = true, atEpochMillis = 5))
            runCurrent()
            assertEquals(1, rig.pending.saved.size)
            advanceTimeBy(4.seconds)
            runCurrent()
            assertEquals(listOf(PendingProgress.Kind.Complete), rig.sent.map { it.kind })
            assertEquals(0, rig.pending.saved.size)
        }

    @Test
    fun `an unread is pushed as an unread and other sources are ignored`() =
        runTest {
            val rig = Rig(this).also { it.sync.start() }
            runCurrent()
            rig.marks.bus.emit(ReadMarkChange(series, listOf("B1"), read = false, atEpochMillis = 5))
            rig.marks.bus.emit(ReadMarkChange(SeriesRef("js", "m"), listOf("c"), read = true, atEpochMillis = 6))
            advanceTimeBy(4.seconds)
            runCurrent()
            assertEquals(listOf(PendingProgress.Kind.Unread), rig.sent.map { it.kind })
        }

    @Test
    fun `a failed push is kept and retried with a growing wait`() =
        runTest {
            val rig = Rig(this).also { it.sync.start() }
            runCurrent()
            rig.answer = PushResult.Retry
            rig.marks.bus.emit(ReadMarkChange(series, listOf("B1"), read = true, atEpochMillis = 5))
            advanceTimeBy(4.seconds)
            runCurrent()
            assertEquals(1, rig.sent.size)
            assertEquals(1, rig.pending.saved.size)
            rig.answer = PushResult.Done
            advanceTimeBy(40.seconds)
            runCurrent()
            assertEquals(2, rig.sent.size)
            assertEquals(0, rig.pending.saved.size)
            assertEquals(30.seconds, ServerSyncCoordinator.backoff(1))
            assertEquals(60.seconds, ServerSyncCoordinator.backoff(2))
        }

    @Test
    fun `a position is throttled and never replaces a finished mark`() =
        runTest {
            val rig = Rig(this).also { it.sync.start() }
            runCurrent()
            val chapter = ChapterRef(series, "B1")
            rig.sync.progress(chapter, 0.2, 2, 10)
            rig.sync.progress(chapter, 0.3, 3, 10)
            assertEquals(
                2,
                rig.pending.saved
                    .single()
                    .page,
            )
            advanceTimeBy(4.seconds)
            runCurrent()
            rig.marks.bus.emit(ReadMarkChange(series, listOf("B2"), read = true, atEpochMillis = 5))
            rig.sync.progress(ChapterRef(series, "B2"), 0.9, 9, 10)
            advanceTimeBy(4.seconds)
            runCurrent()
            assertEquals(listOf(PendingProgress.Kind.Page, PendingProgress.Kind.Complete), rig.sent.map { it.kind })
        }

    @Test
    fun `a pulled finished book is applied unless a mark is waiting to be sent`() =
        runTest {
            val rig = Rig(this).also { it.sync.start() }
            runCurrent()
            rig.answer = PushResult.Retry
            rig.marks.bus.emit(ReadMarkChange(series, listOf("B2"), read = false, atEpochMillis = 5))
            advanceTimeBy(4.seconds)
            runCurrent()

            fun book(id: String) = KomgaBook(id = id, readProgress = KomgaReadProgress(completed = true, readDate = "2024-01-01T00:00:00Z"))
            rig.sync.pull(komga, "S1", listOf(book("B1"), book("B2"), KomgaBook(id = "B3")))
            val applied = rig.marks.applied.single()
            assertEquals(series, applied.first)
            assertEquals(listOf("B1"), applied.second.map { it.chapterId })
            assertEquals(1_704_067_200_000L, applied.second.single().atEpochMillis)
        }

    @Test
    fun `nothing is pulled or pushed for a server with sync off`() =
        runTest {
            val rig = Rig(this)
            val done = KomgaBook(id = "B1", readProgress = KomgaReadProgress(completed = true))
            rig.sync.pull(komga.copy(syncProgress = false), "S1", listOf(done))
            assertEquals(0, rig.marks.applied.size)
            advanceUntilIdle()
        }
}
