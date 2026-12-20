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
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.data.library.ReadState
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

/**
 * What a tap on the Continue Reading button does: the resume of design section 9. The button offers the newest record, the tap
 * fetches the live list and resolves the record against it, and anything that cannot end on a chapter ends on the title's page.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellContinueResumeTest {
    private val series = SeriesRef(SRC, "m1")

    private fun ShellFixture.destination(): ShellDestination? = state.navRequest?.destination

    private fun ShellFixture.opened(): ChapterRef? = (destination() as? ShellDestination.OpenChapter)?.chapter

    private fun TestScope.ready(
        vararg rows: HistoryRecord,
        shell: ShellFixture = ShellFixture(withButton),
    ): ShellFixture {
        shell.serveChapters()
        shell.read(*rows)
        return onPhone(shell)
    }

    private fun TestScope.tap(shell: ShellFixture) {
        shell.send(ShellEvent.ContinueReading)
        advanceUntilIdle()
    }

    @Test
    fun `a chapter in progress reopens that chapter`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, number = 2.0, progress = 0.4))

            tap(shell)

            assertEquals(ChapterRef(series, "c2"), shell.opened())
        }

    @Test
    fun `a finished chapter resumes the next one`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, number = 2.0, progress = 0.99))

            tap(shell)

            assertEquals(ChapterRef(series, "c3"), shell.opened())
        }

    @Test
    fun `a chapter marked read and left at its start resumes the next one`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, number = 2.0, progress = 0.0))
            shell.readMarks.set(series, ReadState(readChapterIds = setOf("c2")))

            tap(shell)

            assertEquals(ChapterRef(series, "c3"), shell.opened())
        }

    @Test
    fun `the last chapter finished stays on that chapter`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, number = 5.0, progress = 0.99))

            tap(shell)

            assertEquals(ChapterRef(series, "c5"), shell.opened())
        }

    @Test
    fun `a chapter that changed its id is found again by its number`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, number = 3.0, chapter = "old-id"))

            tap(shell)

            assertEquals(ChapterRef(series, "c3"), shell.opened())
        }

    @Test
    fun `the newest record of the title is the one resumed`() =
        runShellTest {
            val shell =
                ready(
                    record("m1", at = 2_000, number = 2.0, progress = 0.4),
                    record("m1", at = 1_000, number = 4.0, progress = 0.4),
                )

            tap(shell)

            assertEquals(ChapterRef(series, "c2"), shell.opened())
        }

    @Test
    fun `a chapter several chapters answer to opens the page of the title`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, number = null, chapter = "gone", label = "Special"))
            shell.client.chaptersHandler = {
                Outcome.Success(
                    listOf(testChapter("c1", "Chapter 1", 1.0), testChapter("x1", "Special", 0.0), testChapter("x2", "Special", 0.0)),
                )
            }

            tap(shell)

            assertEquals(ShellDestination.OpenSeries(series), shell.destination())
        }

    @Test
    fun `a chapter the source no longer lists opens the page of the title`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, number = 3.5, chapter = "gone", label = "Chapter 3.5"))

            tap(shell)

            assertEquals(ShellDestination.OpenSeries(series), shell.destination())
        }

    @Test
    fun `a failed chapter list opens the page of the title`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))
            shell.client.chaptersHandler = { Outcome.Failure(AppError.Network("The site did not answer.")) }

            tap(shell)

            assertEquals(ShellDestination.OpenSeries(series), shell.destination())
        }

    @Test
    fun `failed details open the page of the title`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))
            shell.client.detailsHandler = { Outcome.Failure(AppError.Network("The site did not answer.")) }

            tap(shell)

            assertEquals(ShellDestination.OpenSeries(series), shell.destination())
        }

    @Test
    fun `a source that will not load opens the page of the title`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))
            shell.runtime.loadFailures[SRC] = AppError.Source("The source could not start.")

            tap(shell)

            assertEquals(ShellDestination.OpenSeries(series), shell.destination())
        }

    @Test
    fun `a title with no chapters opens the page of the title`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))
            shell.client.chaptersHandler = { Outcome.Success(emptyList()) }

            tap(shell)

            assertEquals(ShellDestination.OpenSeries(series), shell.destination())
        }

    @Test
    fun `a source that is not installed opens the page of the title and fetches nothing`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, source = "gone"))

            tap(shell)

            assertEquals(ShellDestination.OpenSeries(SeriesRef("gone", "m1")), shell.destination())
            assertEquals(emptyList(), shell.runtime.requested)
        }

    @Test
    fun `a source that is switched off opens the page of the title and fetches nothing`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))
            shell.installed.setEnabled(SRC, false)
            advanceUntilIdle()

            tap(shell)

            assertEquals(ShellDestination.OpenSeries(series), shell.destination())
            assertEquals(emptyList(), shell.runtime.requested)
        }

    @Test
    fun `a source locked until restricted content is unlocked opens the page of the title`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))
            shell.installed.add(testInstalled(SRC, rating = SourceContentRating.Restricted))
            // Inkstone opens restricted content by default, so the lock is built on purpose.
            shell.content.set(ContentRules(ContentSettings(unrestrictedUnlocked = false)))
            advanceUntilIdle()

            tap(shell)

            assertEquals(ShellDestination.OpenSeries(series), shell.destination())
            assertEquals(emptyList(), shell.runtime.requested)
        }

    @Test
    fun `a title the rules hide on its live rating opens the page of the title and no chapter`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))
            shell.client.detailsHandler = { Outcome.Success(testManga(it, contentRating = ContentRating.Restricted)) }

            tap(shell)

            assertEquals(ShellDestination.OpenSeries(series), shell.destination())
        }

    @Test
    fun `a second tap while one resume runs is ignored`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))
            val gate = CompletableDeferred<Unit>()
            shell.client.chaptersHandler = {
                gate.await()
                Outcome.Success(List(5) { testChapter("c${it + 1}", "Chapter ${it + 1}", (it + 1).toDouble()) })
            }

            shell.send(ShellEvent.ContinueReading)
            advanceUntilIdle()
            shell.send(ShellEvent.ContinueReading)
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, shell.client.chaptersCalls.size)
            assertEquals(ChapterRef(series, "c2"), shell.opened())
        }

    @Test
    fun `a tap after the resume finished resumes again`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))
            tap(shell)
            val first = shell.state.navRequest
            shell.send(ShellEvent.NavHandled(first!!.id))

            tap(shell)

            assertNotEquals(first.id, shell.state.navRequest?.id)
            assertEquals(2, shell.client.chaptersCalls.size)
        }

    @Test
    fun `a failed resume lets the next tap through`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))
            shell.client.chaptersHandler = { Outcome.Failure(AppError.Network("The site did not answer.")) }
            tap(shell)
            shell.serveChapters()

            tap(shell)

            assertEquals(ChapterRef(series, "c2"), shell.opened())
        }

    @Test
    fun `a resume held on a gate finishes when the holder is cleared and publishes nothing`() =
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
            shell.send(ShellEvent.ContinueReading)
            advanceUntilIdle()

            shell.leave()
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(true, finished)
            assertNull(shell.state.navRequest)
        }

    @Test
    fun `the resume is a request the view clears`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))

            tap(shell)
            val request = shell.state.navRequest
            shell.send(ShellEvent.NavHandled(request!!.id))

            assertNull(shell.state.navRequest)
        }

    @Test
    fun `a tap with no button on screen does nothing`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000), shell = ShellFixture())

            tap(shell)

            assertNull(shell.state.navRequest)
            assertEquals(emptyList(), shell.runtime.requested)
        }
}
