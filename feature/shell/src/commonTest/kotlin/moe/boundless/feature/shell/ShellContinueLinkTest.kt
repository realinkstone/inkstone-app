package moe.boundless.feature.shell

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.data.testing.testChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The `continue` cases of the Flutter `deep_link_handler_test`, and `liveContinueTarget`: `boundless://continue`. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellContinueLinkTest {
    private val series = SeriesRef(SRC, "m1")

    private fun ShellFixture.destination(): ShellDestination? = state.navRequest?.destination

    private fun TestScope.ready(vararg rows: HistoryRecord): ShellFixture {
        val shell = ShellFixture()
        shell.serveChapters()
        shell.read(*rows)
        return started(shell)
    }

    private fun TestScope.open(shell: ShellFixture): ShellDestination? {
        shell.send(ShellEvent.OpenLink("boundless://continue"))
        advanceUntilIdle()
        return shell.destination()
    }

    @Test
    fun `it resumes the newest record that nothing hides`() =
        runShellTest {
            val shell =
                ready(
                    record("hidden", at = 3_000, rating = ContentRating.Restricted),
                    record("m1", at = 2_000, number = 2.0),
                    record("older", at = 1_000),
                )

            assertEquals(ShellDestination.OpenChapter(ChapterRef(series, "c2")), open(shell))
        }

    @Test
    fun `it resumes the next chapter after a finished one`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, number = 2.0, progress = 0.99))

            assertEquals(ShellDestination.OpenChapter(ChapterRef(series, "c3")), open(shell))
        }

    @Test
    fun `it falls back to the Library tab when there is nothing to resume`() =
        runShellTest {
            val shell = ready()
            shell.send(ShellEvent.SelectTab(AppTab.History))
            advanceUntilIdle()

            assertEquals(ShellDestination.ShowTab(AppTab.Library), open(shell))
            assertEquals(AppTab.Library, shell.state.selected)
            assertEquals(emptyList(), shell.runtime.requested)
        }

    @Test
    fun `it falls back to the Library tab while incognito is on`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))
            shell.incognito.set(true)

            assertEquals(ShellDestination.ShowTab(AppTab.Library), open(shell))
        }

    @Test
    fun `it falls back to the Library tab when every record is hidden`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, rating = ContentRating.Restricted))

            assertEquals(ShellDestination.ShowTab(AppTab.Library), open(shell))
        }

    @Test
    fun `an uninstalled source opens the page of the title`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, source = "gone"))

            assertEquals(ShellDestination.OpenSeries(SeriesRef("gone", "m1")), open(shell))
        }

    @Test
    fun `a failing fetch opens the page of the title`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))
            shell.client.chaptersHandler = { Outcome.Failure(AppError.Network("The site did not answer.")) }

            assertEquals(ShellDestination.OpenSeries(series), open(shell))
        }

    @Test
    fun `an ambiguous chapter opens the page of the title`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000, number = null, chapter = "gone", label = "Special"))
            shell.client.chaptersHandler = {
                Outcome.Success(listOf(testChapter("x1", "Special", 0.0), testChapter("x2", "Special", 0.0)))
            }

            assertEquals(ShellDestination.OpenSeries(series), open(shell))
        }

    @Test
    fun `it reads the stores once and leaves nothing collecting`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))

            open(shell)

            assertEquals(0, shell.history.recordCollectors)
        }

    @Test
    fun `it waits for a store that answers inside five seconds`() =
        runShellTest {
            val shell = ShellFixture()
            shell.serveChapters()
            shell.read(record("m1", at = 1_000))
            val gate = CompletableDeferred<Unit>()
            shell.history.hold = gate
            started(shell)

            shell.send(ShellEvent.OpenLink("boundless://continue"))
            advanceTimeBy(4_900)
            runCurrent()
            assertNull(shell.destination())

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(ShellDestination.OpenChapter(ChapterRef(series, "c2")), shell.destination())
        }

    @Test
    fun `it gives up on a store that has not answered after five seconds and shows the Library`() =
        runShellTest {
            val shell = ShellFixture()
            shell.serveChapters()
            shell.read(record("m1", at = 1_000))
            shell.history.hold = CompletableDeferred()
            started(shell)

            shell.send(ShellEvent.OpenLink("boundless://continue"))
            advanceTimeBy(4_999)
            runCurrent()
            assertNull(shell.destination())

            advanceTimeBy(2)
            runCurrent()

            assertEquals(ShellDestination.ShowTab(AppTab.Library), shell.destination())
        }

    @Test
    fun `a link that arrived before the shell existed resumes once it starts`() =
        runShellTest {
            val links = AppLinkRequests()
            links.offer("boundless://continue")
            val shell = ShellFixture(links = links)
            shell.serveChapters()
            shell.read(record("m1", at = 1_000))

            started(shell)

            assertEquals(ShellDestination.OpenChapter(ChapterRef(series, "c2")), shell.destination())
        }

    @Test
    fun `a link while a resume runs is ignored`() =
        runShellTest {
            val shell = ready(record("m1", at = 1_000))
            val gate = CompletableDeferred<Unit>()
            shell.client.chaptersHandler = {
                gate.await()
                Outcome.Success(List(5) { testChapter("c${it + 1}", "Chapter ${it + 1}", (it + 1).toDouble()) })
            }

            shell.send(ShellEvent.OpenLink("boundless://continue"))
            advanceUntilIdle()
            shell.send(ShellEvent.OpenLink("boundless://continue"))
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, shell.client.chaptersCalls.size)
            assertEquals(ShellDestination.OpenChapter(ChapterRef(series, "c2")), shell.destination())
        }

    @Test
    fun `a link held on a gate finishes when the holder is cleared and publishes nothing`() =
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
            shell.send(ShellEvent.OpenLink("boundless://continue"))
            advanceUntilIdle()

            shell.leave()
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(true, finished)
            assertNull(shell.state.navRequest)
        }
}
