package moe.boundless.feature.shell

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.data.testing.testChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** `OpenQuickRow`: a Continue Reading row resumes the title and an Updates row opens its page. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellQuickOpenRowsTest {
    private fun ShellFixture.destination(): ShellDestination? = state.navRequest?.destination

    private fun TestScope.ready(
        vararg rows: HistoryRecord,
        saved: List<String> = emptyList(),
    ): ShellFixture {
        val shell = ShellFixture(isMac = true)
        shell.serveChapters()
        shell.read(*rows)
        saved.forEach { shell.save(it, newCount = 3) }
        return started(shell)
    }

    private fun TestScope.tap(
        shell: ShellFixture,
        key: String,
    ) {
        shell.send(ShellEvent.OpenQuickRow(key))
        advanceUntilIdle()
    }

    private fun ShellFixture.readingKey(): String =
        state.quickOpen.continueReading
            .first()
            .key

    private fun ShellFixture.updateKey(): String =
        state.quickOpen.updates
            .first()
            .key

    @Test
    fun `a Continue Reading row resumes the title`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, number = 2.0))

            tap(shell, shell.readingKey())

            assertEquals(ShellDestination.OpenChapter(ChapterRef(SeriesRef(SRC, "m1"), "c2")), shell.destination())
        }

    @Test
    fun `a Continue Reading row of a finished chapter resumes the next one`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, number = 2.0, progress = 0.99))

            tap(shell, shell.readingKey())

            assertEquals(ShellDestination.OpenChapter(ChapterRef(SeriesRef(SRC, "m1"), "c3")), shell.destination())
        }

    @Test
    fun `a Continue Reading row resumes the newest record of its title`() =
        runShellTest {
            val shell = ready(record("m1", at = 2_000, number = 2.0), record("m1", at = 1_000, number = 4.0))

            tap(shell, shell.readingKey())

            assertEquals(ShellDestination.OpenChapter(ChapterRef(SeriesRef(SRC, "m1"), "c2")), shell.destination())
        }

    @Test
    fun `a Continue Reading row of a source that is not installed opens the page of the title`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, source = "gone"))

            tap(shell, shell.readingKey())

            assertEquals(ShellDestination.OpenSeries(SeriesRef("gone", "m1")), shell.destination())
        }

    @Test
    fun `a Continue Reading row with a failing fetch opens the page of the title`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))
            shell.client.chaptersHandler = { Outcome.Failure(AppError.Network("The site did not answer.")) }

            tap(shell, shell.readingKey())

            assertEquals(ShellDestination.OpenSeries(SeriesRef(SRC, "m1")), shell.destination())
        }

    @Test
    fun `an Updates row opens the page of the title and fetches nothing`() =
        runShellTest {
            val shell = ready(saved = listOf("a"))

            tap(shell, shell.updateKey())

            assertEquals(ShellDestination.OpenSeries(SeriesRef(SRC, "a")), shell.destination())
            assertEquals(emptyList(), shell.runtime.requested)
        }

    @Test
    fun `the two rows of a title in both sections do what their sections do`() =
        runShellTest {
            val shell = ready(record("a", at = 1_000, number = 2.0), saved = listOf("a"))

            tap(shell, shell.updateKey())
            assertEquals(ShellDestination.OpenSeries(SeriesRef(SRC, "a")), shell.destination())

            tap(shell, shell.readingKey())
            assertEquals(ShellDestination.OpenChapter(ChapterRef(SeriesRef(SRC, "a"), "c2")), shell.destination())
        }

    @Test
    fun `a row key nobody lists does nothing`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000), saved = listOf("a"))

            tap(shell, "continue-ext|nobody")
            tap(shell, "")

            assertNull(shell.state.navRequest)
            assertEquals(emptyList(), shell.runtime.requested)
        }

    @Test
    fun `a row whose title was hidden since does nothing`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, rating = ContentRating.Mature))
            shell.content.set(ContentRules(signedIn = true))
            advanceUntilIdle()
            val key = shell.readingKey()
            shell.content.set(ContentRules(signedIn = false))
            advanceUntilIdle()

            tap(shell, key)

            assertNull(shell.state.navRequest)
        }

    @Test
    fun `a second row tapped while one resume runs is ignored`() =
        runShellTest {
            val shell = ready(record("a", at = 2_000, number = 2.0), record("b", at = 1_000, number = 2.0))
            val gate = CompletableDeferred<Unit>()
            shell.client.chaptersHandler = {
                gate.await()
                Outcome.Success(List(5) { testChapter("c${it + 1}", "Chapter ${it + 1}", (it + 1).toDouble()) })
            }
            val first =
                shell.state.quickOpen.continueReading[0]
                    .key
            val second =
                shell.state.quickOpen.continueReading[1]
                    .key

            tap(shell, first)
            tap(shell, second)
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, shell.client.chaptersCalls.size)
            assertEquals(ShellDestination.OpenChapter(ChapterRef(SeriesRef(SRC, "a"), "c2")), shell.destination())
        }

    @Test
    fun `a row resume held on a gate finishes when the holder is cleared and publishes nothing`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))
            val gate = CompletableDeferred<Unit>()
            var finished = false
            shell.client.chaptersHandler = {
                try {
                    gate.await()
                    Outcome.Success(emptyList())
                } finally {
                    finished = true
                }
            }
            tap(shell, shell.readingKey())

            shell.leave()
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(true, finished)
            assertNull(shell.state.navRequest)
        }

    @Test
    fun `a row tapped off a Mac does nothing`() =
        runShellTest {
            val shell = started(ShellFixture())
            shell.read(record("m1", at = 1_000))

            tap(shell, "continue-ext|m1")

            assertNull(shell.state.navRequest)
        }
}
