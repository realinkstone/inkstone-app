package moe.boundless.feature.settings.account

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.account.AccountSyncSettings
import moe.boundless.core.model.network.NetworkSettings
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.account.AccountState
import moe.boundless.data.account.sync.ReadStateCloud
import moe.boundless.data.account.sync.RemoteReadMarks
import moe.boundless.data.library.ReadMarkChange
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadOrigin
import moe.boundless.data.library.ReadState
import moe.boundless.data.library.RemoteMark
import moe.boundless.data.testing.FakeAccountSyncPreferences
import moe.boundless.data.testing.FakeDownloadNetwork
import moe.boundless.data.testing.FakeNetworkPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val SERIES = SeriesRef("src", "m1")

private class FakeMarks : ReadMarks {
    val feed = MutableSharedFlow<ReadMarkChange>(extraBufferCapacity = 16)
    val applied = mutableListOf<Pair<SeriesRef, List<RemoteMark>>>()
    override val changes: Flow<ReadMarkChange> = feed

    override suspend fun applyRemote(
        series: SeriesRef,
        marks: List<RemoteMark>,
    ): Outcome<Int> {
        applied += series to marks
        return Outcome.Success(marks.size)
    }

    override fun observe(series: SeriesRef): Flow<ReadState> = flowOf(ReadState.None)

    override suspend fun markRead(
        series: SeriesRef,
        chapterIds: Collection<String>,
        origin: ReadOrigin,
    ): Outcome<Int> = Outcome.Success(0)

    override suspend fun markUnread(
        series: SeriesRef,
        chapterIds: Collection<String>,
    ): Outcome<Int> = Outcome.Success(0)

    override suspend fun markAllUnread(series: Collection<SeriesRef>): Outcome<Int> = Outcome.Success(0)

    override suspend fun prune(
        series: SeriesRef,
        liveChapterIds: Set<String>,
    ): Outcome<Int> = Outcome.Success(0)
}

private class FakeCloud : ReadStateCloud {
    val pushed = mutableListOf<List<ReadMarkChange>>()
    val pulledSince = mutableListOf<Long>()
    var pushAnswer: Outcome<Unit> = Outcome.Success(Unit)
    var pullAnswer: Outcome<RemoteReadMarks> = Outcome.Success(RemoteReadMarks(emptyMap(), 0L))

    override suspend fun push(changes: List<ReadMarkChange>): Outcome<Unit> {
        pushed += changes
        return pushAnswer
    }

    override suspend fun pull(sinceEpochMillis: Long): Outcome<RemoteReadMarks> {
        pulledSince += sinceEpochMillis
        return pullAnswer
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AccountAutoSyncTest {
    private class Rig(
        scope: TestScope,
        signedIn: Boolean = true,
        auto: Boolean = true,
        wifiOnly: Boolean = false,
        link: NetworkClass = NetworkClass.Wifi,
        stored: AccountSyncSettings = AccountSyncSettings(auto = auto),
    ) {
        val marks = FakeMarks()
        val cloud = FakeCloud()
        val accounts = FakeAccounts(if (signedIn) AccountState.SignedIn(ANN_SESSION, null) else AccountState.SignedOut)
        val preferences = FakeAccountSyncPreferences(stored)
        val log = InMemoryErrorLog()
        val clock = FakeClock()
        val sync =
            AccountAutoSync(
                accounts = accounts,
                readMarks = marks,
                cloud = cloud,
                preferences = preferences,
                network = FakeNetworkPreferences(NetworkSettings(syncWifiOnly = wifiOnly)),
                link = FakeDownloadNetwork(link),
                errorLog = log,
                clock = clock,
                dispatchers =
                    object : DispatcherProvider {
                        val dispatcher = StandardTestDispatcher(scope.testScheduler)
                        override val io = dispatcher
                        override val default = dispatcher
                        override val main = dispatcher
                    },
                scope = scope.backgroundScope,
            )

        suspend fun begin() {
            accounts.restore()
            sync.start()
        }
    }

    private fun read(vararg ids: String) = ReadMarkChange(SERIES, ids.toList(), read = true, atEpochMillis = 1_000L)

    private fun unread(vararg ids: String) = ReadMarkChange(SERIES, ids.toList(), read = false, atEpochMillis = 2_000L)

    @Test
    fun `a chapter marked read is sent a few seconds later`() =
        runTest {
            val rig = Rig(this)
            rig.begin()
            runCurrent()

            rig.marks.feed.emit(read("c1"))
            runCurrent()
            assertTrue(rig.cloud.pushed.isEmpty(), "it waits for the reader to be quiet")
            advanceTimeBy(4.seconds)
            runCurrent()

            assertEquals(
                listOf("c1"),
                rig.cloud.pushed
                    .single()
                    .single()
                    .chapterIds,
            )
        }

    @Test
    fun `a read and an unread in a row send only the last word`() =
        runTest {
            val rig = Rig(this)
            rig.begin()
            runCurrent()

            rig.marks.feed.emit(read("c1", "c2"))
            rig.marks.feed.emit(unread("c1"))
            advanceTimeBy(4.seconds)
            runCurrent()

            val sent =
                rig.cloud.pushed
                    .single()
                    .associate { it.chapterIds.single() to it.read }
            assertEquals(mapOf("c1" to false, "c2" to true), sent)
        }

    @Test
    fun `nothing is sent while signed out or with automatic sync off`() =
        runTest {
            val out = Rig(this, signedIn = false)
            out.begin()
            val off = Rig(this, auto = false)
            off.begin()
            runCurrent()

            out.marks.feed.emit(read("c1"))
            off.marks.feed.emit(read("c1"))
            advanceTimeBy(10.seconds)
            runCurrent()

            assertTrue(out.cloud.pushed.isEmpty())
            assertTrue(off.cloud.pushed.isEmpty())
        }

    @Test
    fun `a failed send keeps the mark for the next one`() =
        runTest {
            val rig = Rig(this)
            rig.cloud.pushAnswer = Outcome.Failure(AppError.Network("offline"))
            rig.begin()
            runCurrent()

            rig.marks.feed.emit(read("c1"))
            advanceTimeBy(4.seconds)
            runCurrent()
            assertEquals(1, rig.log.entries.size)

            rig.cloud.pushAnswer = Outcome.Success(Unit)
            rig.marks.feed.emit(read("c2"))
            advanceTimeBy(4.seconds)
            runCurrent()

            assertEquals(
                setOf("c1", "c2"),
                rig.cloud.pushed
                    .last()
                    .map { it.chapterIds.single() }
                    .toSet(),
            )
        }

    @Test
    fun `mobile data holds a send when Sync Only on Wi-Fi is on`() =
        runTest {
            val rig = Rig(this, wifiOnly = true, link = NetworkClass.Cellular)
            rig.begin()
            runCurrent()

            rig.marks.feed.emit(read("c1"))
            advanceTimeBy(10.seconds)
            runCurrent()

            assertTrue(rig.cloud.pushed.isEmpty())
        }

    @Test
    fun `the first visit only starts the cursor and the next one brings what changed`() =
        runTest {
            val rig = Rig(this)
            rig.begin()
            runCurrent()

            rig.sync.foregrounded()
            runCurrent()
            assertTrue(rig.cloud.pulledSince.isEmpty(), "the first pull never rewrites a library made before")
            assertEquals(1_000_000L, rig.preferences.current().readCursorEpochMillis)

            rig.cloud.pullAnswer =
                Outcome.Success(
                    RemoteReadMarks(mapOf(SERIES to listOf(RemoteMark("c9", read = false, atEpochMillis = 1_200_000L))), 1_200_000L),
                )
            rig.clock.advance(10.minutes)
            rig.sync.foregrounded()
            runCurrent()

            assertEquals(listOf(1_000_000L - 1.minutes.inWholeMilliseconds), rig.cloud.pulledSince)
            assertEquals(
                listOf("c9"),
                rig.marks.applied
                    .single()
                    .second
                    .map { it.chapterId },
            )
            assertEquals(1_200_000L, rig.preferences.current().readCursorEpochMillis, "the cursor is the server's newest, not this clock")
        }

    @Test
    fun `a visit that brings nothing leaves the cursor where it was however far this clock has gone`() =
        runTest {
            val rig = Rig(this, stored = AccountSyncSettings(readCursorEpochMillis = 900_000L, cursorOwner = ANN_SESSION.userId))
            rig.cloud.pullAnswer = Outcome.Success(RemoteReadMarks(emptyMap(), 0L))
            rig.begin()
            runCurrent()

            rig.clock.advance(3.hours)
            rig.sync.foregrounded()
            runCurrent()

            assertEquals(900_000L, rig.preferences.current().readCursorEpochMillis)
        }

    @Test
    fun `starting the app again as the same reader keeps the cursor and brings what changed while it was closed`() =
        runTest {
            val rig = Rig(this, stored = AccountSyncSettings(readCursorEpochMillis = 900_000L, cursorOwner = ANN_SESSION.userId))
            rig.cloud.pullAnswer =
                Outcome.Success(RemoteReadMarks(mapOf(SERIES to listOf(RemoteMark("c9", read = true, atEpochMillis = 950_000L))), 950_000L))
            rig.begin()
            runCurrent()

            assertEquals(900_000L, rig.preferences.current().readCursorEpochMillis)
            rig.sync.foregrounded()
            runCurrent()

            assertEquals(listOf(900_000L - 1.minutes.inWholeMilliseconds), rig.cloud.pulledSince)
            assertEquals(
                listOf("c9"),
                rig.marks.applied
                    .single()
                    .second
                    .map { it.chapterId },
            )
        }

    @Test
    fun `another reader starts their own cursor and the app keeps who it belongs to`() =
        runTest {
            val rig = Rig(this, stored = AccountSyncSettings(readCursorEpochMillis = 900_000L, cursorOwner = "someone-else"))
            rig.begin()
            runCurrent()

            val after = rig.preferences.current()
            assertEquals(null, after.readCursorEpochMillis)
            assertEquals(ANN_SESSION.userId, after.cursorOwner)
        }

    @Test
    fun `a chapter this device changed and has not sent is not overwritten by the account`() =
        runTest {
            val rig = Rig(this)
            rig.cloud.pushAnswer = Outcome.Failure(AppError.Network("offline"))
            rig.begin()
            runCurrent()
            rig.sync.foregrounded()
            runCurrent()

            rig.marks.feed.emit(unread("c9"))
            advanceTimeBy(4.seconds)
            runCurrent()
            rig.cloud.pullAnswer =
                Outcome.Success(
                    RemoteReadMarks(
                        mapOf(
                            SERIES to
                                listOf(
                                    RemoteMark("c9", read = true, atEpochMillis = 900L),
                                    RemoteMark("c8", read = true, atEpochMillis = 900L),
                                ),
                        ),
                        900L,
                    ),
                )
            rig.sync.foregrounded()
            runCurrent()

            assertEquals(
                listOf("c8"),
                rig.marks.applied
                    .single()
                    .second
                    .map { it.chapterId },
            )
        }

    @Test
    fun `the account is asked again every few minutes while the app is open`() =
        runTest {
            val rig = Rig(this)
            rig.begin()
            runCurrent()
            rig.sync.foregrounded()
            runCurrent()

            advanceTimeBy(5.minutes + 1.seconds)
            runCurrent()

            assertEquals(1, rig.cloud.pulledSince.size)
            assertTrue(currentTime >= 5.minutes.inWholeMilliseconds)
        }
}
