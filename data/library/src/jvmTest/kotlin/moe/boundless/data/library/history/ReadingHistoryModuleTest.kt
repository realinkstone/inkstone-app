package moe.boundless.data.library.history

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.commonModule
import moe.boundless.core.database.databaseModule
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.library.ReadingRecorder
import moe.boundless.data.library.RecordResult
import moe.boundless.data.library.libraryModule
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

/** The library module binds the history and the recorder to one object over the one database, with no extra binding. */
class ReadingHistoryModuleTest {
    private val series = SeriesRef("src", "a")

    @Test
    fun `the module binds the real history and recorder`() {
        val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }

        assertIs<SqlReadingHistory>(app.koin.get<ReadingHistory>())
        assertIs<SqlReadingHistory>(app.koin.get<ReadingRecorder>())
        app.close()
    }

    @Test
    fun `one object stands behind both contracts for the whole app`() {
        val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }

        assertSame<Any>(app.koin.get<ReadingHistory>(), app.koin.get<ReadingRecorder>())
        assertSame(app.koin.get<ReadingHistory>(), app.koin.get<ReadingHistory>())
        app.close()
    }

    @Test
    fun `a chapter recorded through the graph is read back through it`() =
        runTest {
            val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }
            val recorder = app.koin.get<ReadingRecorder>()
            val history = app.koin.get<ReadingHistory>()

            assertEquals(RecordResult.Recorded, recorder.record(session(series, "c1", number = 1.0, progress = 0.4)).value())
            recorder.addReadingTime(ChapterRef(series, "c1"), 9_000L, sourceAlwaysIncognito = false).value()

            assertEquals(0.4, history.positionOf(ChapterRef(series, "c1"))?.progressFraction)
            assertEquals(9_000L, history.totalTimeReadMs.first())
            assertEquals(listOf("c1"), history.records.first().map { it.chapterId })
            app.close()
        }

    @Test
    fun `the incognito switch of the graph stops the recorder`() =
        runTest {
            val app = koinApplication { modules(commonModule, databaseModule, libraryModule) }
            val recorder = app.koin.get<ReadingRecorder>()

            app.koin.get<IncognitoSession>().set(true)

            assertEquals(RecordResult.Incognito, recorder.record(session(series, "c1")).value())
            assertEquals(
                emptyList(),
                app.koin
                    .get<ReadingHistory>()
                    .records
                    .first(),
            )
            app.close()
        }
}
