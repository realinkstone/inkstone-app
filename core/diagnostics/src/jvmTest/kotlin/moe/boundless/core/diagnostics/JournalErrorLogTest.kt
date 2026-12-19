package moe.boundless.core.diagnostics

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.LogLevel
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class JournalErrorLogTest {
    private val fileSystem = FileSystem.SYSTEM
    private val directory: Path = Files.createTempDirectory("boundless-errors").toString().toPath()
    private val file: Path = directory / "logs" / "error_log.jsonl"
    private val clock = TickClock(Instant.parse("2026-10-22T10:00:00Z").toEpochMilliseconds())

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(directory)
    }

    private fun TestScope.log(): JournalErrorLog {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers =
            object : DispatcherProvider {
                override val io: CoroutineDispatcher = dispatcher
                override val default: CoroutineDispatcher = dispatcher
                override val main: CoroutineDispatcher = dispatcher
            }
        return JournalErrorLog(fileSystem, file, clock, dispatchers, CoroutineScope(SupervisorJob() + dispatcher))
    }

    @Test
    fun recordedProblemsListNewestFirst() =
        runTest {
            val log = log()
            log.record("first", LogLevel.Warning)
            clock.advance(5_000)
            log.record("second")
            advanceUntilIdle()
            assertEquals(listOf("second", "first"), log.entries.value.map { it.message })
            assertEquals(listOf(LogLevel.Error, LogLevel.Warning), log.entries.value.map { it.level })
        }

    @Test
    fun theSameMessageWithinAMinuteIsOneCountedEntry() =
        runTest {
            val log = log()
            log.record("boom")
            clock.advance(30_000)
            log.record("boom")
            clock.advance(30_000)
            log.record("boom")
            advanceUntilIdle()
            val entry = log.entries.value.single()
            assertEquals(3, entry.count)
            assertEquals(clock.start, entry.firstSeenEpochMillis)
            assertEquals(clock.start + 60_000, entry.lastSeenEpochMillis)
        }

    @Test
    fun theSameMessageAfterAMinuteIsAnotherEntry() =
        runTest {
            val log = log()
            log.record("boom")
            clock.advance(JournalLimits.REPEAT_WINDOW_MILLIS)
            log.record("boom")
            advanceUntilIdle()
            assertEquals(2, log.entries.value.size)
        }

    @Test
    fun twoAlternatingMessagesStayTwoEntries() =
        runTest {
            val log = log()
            log.record("a")
            log.record("b")
            log.record("a")
            log.record("b")
            log.record("a")
            advanceUntilIdle()
            // The last one to repeat is on top, with the count of every time it came.
            assertEquals(listOf("a", "b"), log.entries.value.map { it.message })
            assertEquals(listOf(3, 2), log.entries.value.map { it.count })
        }

    @Test
    fun aFloodOfWarningsNeverPushesOutAnError() =
        runTest {
            val log = log()
            log.record("the one that explains it", LogLevel.Error)
            repeat(JournalLimits.MAX_ENTRIES + 50) { log.record("warning $it", LogLevel.Warning) }
            advanceUntilIdle()
            assertEquals(JournalLimits.MAX_ENTRIES, log.entries.value.size)
            assertTrue(log.entries.value.any { it.message == "the one that explains it" })
        }

    @Test
    fun aLongMessageIsCut() =
        runTest {
            val log = log()
            log.record("x".repeat(JournalLimits.MAX_MESSAGE + 500))
            advanceUntilIdle()
            assertEquals(
                JournalLimits.MAX_MESSAGE,
                log.entries.value
                    .single()
                    .message.length,
            )
        }

    @Test
    fun onlyTheNewestEntriesAreKept() =
        runTest {
            val log = log()
            repeat(JournalLimits.MAX_ENTRIES + 25) {
                log.record("problem $it")
                clock.advance(JournalLimits.REPEAT_WINDOW_MILLIS)
            }
            advanceUntilIdle()
            assertEquals(JournalLimits.MAX_ENTRIES, log.entries.value.size)
            assertEquals(
                "problem ${JournalLimits.MAX_ENTRIES + 24}",
                log.entries.value
                    .first()
                    .message,
            )
        }

    @Test
    fun aNewLogReadsWhatTheLastRunWrote() =
        runTest {
            val first = log()
            first.record("kept", LogLevel.Warning)
            clock.advance(10_000)
            first.record("kept", LogLevel.Warning)
            clock.advance(10_000)
            first.record("later")
            advanceUntilIdle()

            val second = log()
            advanceUntilIdle()
            assertEquals(listOf("later", "kept"), second.entries.value.map { it.message })
            val kept = second.entries.value.last()
            assertEquals(2, kept.count)
            assertEquals(LogLevel.Warning, kept.level)
            assertEquals(clock.start + 10_000, kept.lastSeenEpochMillis)
        }

    @Test
    fun entriesOlderThanAWeekAreDroppedOnLoad() =
        runTest {
            val first = log()
            first.record("old")
            advanceUntilIdle()
            clock.advance(JournalLimits.RETENTION_DAYS * 24L * 60 * 60 * 1000 + 1_000)
            first.record("new")
            advanceUntilIdle()

            val second = log()
            advanceUntilIdle()
            assertEquals(listOf("new"), second.entries.value.map { it.message })
            assertTrue("old" !in fileSystem.read(file) { readUtf8() })
        }

    @Test
    fun aDamagedLineIsSkipped() =
        runTest {
            fileSystem.createDirectories(file.parent!!)
            fileSystem.write(file) {
                writeUtf8("""{"t":${clock.start},"l":"error","m":"good"}""").writeUtf8("\n")
                writeUtf8("not json at all\n")
                writeUtf8("""{"t":"x"}""").writeUtf8("\n")
            }
            val log = log()
            advanceUntilIdle()
            assertEquals(listOf("good"), log.entries.value.map { it.message })
        }

    @Test
    fun aSourcesEntryKeepsItsTagThroughARelaunch() =
        runTest {
            val first = log()
            first.record("Extension \"asura\" failed: boom", LogLevel.Warning, "asura")
            first.record("The library could not do this.")
            advanceUntilIdle()
            assertEquals(listOf(null, "asura"), first.entries.value.map { it.source })

            val second = log()
            advanceUntilIdle()
            assertEquals(listOf(null, "asura"), second.entries.value.map { it.source })
        }

    @Test
    fun theSameMessageFromAnotherSourceDoesNotFold() =
        runTest {
            val log = log()
            log.record("failed", LogLevel.Warning, "a")
            log.record("failed", LogLevel.Warning, "b")
            log.record("failed", LogLevel.Warning, "b")
            advanceUntilIdle()
            assertEquals(listOf("b" to 2, "a" to 1), log.entries.value.map { it.source to it.count })
        }

    @Test
    fun clearEmptiesTheListAndTheFile() =
        runTest {
            val log = log()
            log.record("gone")
            advanceUntilIdle()
            assertTrue(fileSystem.exists(file))
            log.clear()
            assertTrue(log.entries.value.isEmpty())
            assertTrue(!fileSystem.exists(file))
            log.record("after")
            advanceUntilIdle()
            assertEquals(listOf("after"), log.entries.value.map { it.message })
        }

    @Test
    fun aCrashIsInTheFileWhenRecordCrashReturns() =
        runTest {
            val log = log()
            log.recordCrash("uncaught")
            assertTrue("uncaught" in fileSystem.read(file) { readUtf8() })
            assertEquals(
                "uncaught",
                log.entries.value
                    .single()
                    .message,
            )
        }

    @Test
    fun anUnwritableJournalStillKeepsTheRunInMemory() =
        runTest {
            // The journal's parent is a plain file, so no directory can be made beneath it.
            val blocked = directory / "blocked"
            fileSystem.write(blocked) { writeUtf8("x") }
            val stuck =
                run {
                    val dispatcher = StandardTestDispatcher(testScheduler)
                    val dispatchers =
                        object : DispatcherProvider {
                            override val io: CoroutineDispatcher = dispatcher
                            override val default: CoroutineDispatcher = dispatcher
                            override val main: CoroutineDispatcher = dispatcher
                        }
                    JournalErrorLog(
                        fileSystem,
                        blocked / "error_log.jsonl",
                        clock,
                        dispatchers,
                        CoroutineScope(SupervisorJob() + dispatcher),
                    )
                }
            stuck.record("still here")
            advanceUntilIdle()
            assertEquals(listOf("still here"), stuck.entries.value.map { it.message })
        }

    private class TickClock(
        val start: Long,
    ) : Clock {
        private var now = start

        fun advance(millis: Long) {
            now += millis
        }

        override fun now(): Instant = Instant.fromEpochMilliseconds(now)
    }
}
