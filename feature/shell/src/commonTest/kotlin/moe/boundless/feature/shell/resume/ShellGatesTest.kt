package moe.boundless.feature.shell.resume

import app.cash.turbine.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibraryContentPreferences
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.shell.SRC
import moe.boundless.feature.shell.record
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** The gate of the Library surface from its three stores: live for a collector, once with a wait for a link. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellGatesTest {
    private val content = FakeContentAccess()
    private val actions = FakeLibraryContentPreferences()
    private val sources = FakeInstalledSourceRepository(listOf(testInstalled(SRC)))
    private val gates = ShellGates(content, actions, sources)

    @Test
    fun `the gate follows the rules the actions and the installed sources`() =
        runTest {
            gates.flow.test {
                assertEquals(ContentAction.Blur, awaitItem().actionOf(SRC, ContentRating.Mature))

                actions.setAction(ContentRating.Restricted, ContentAction.Show)
                assertEquals(ContentAction.Show, awaitItem().actionOf(SRC, ContentRating.Restricted))

                // Inkstone opens restricted content by default, so the lock is built on purpose.
                content.set(ContentRules(ContentSettings(unrestrictedUnlocked = false)))
                assertEquals(ContentAction.Hide, awaitItem().actionOf(SRC, ContentRating.Restricted))

                actions.setAction(ContentRating.Mature, ContentAction.Show)
                assertEquals(ContentAction.Show, awaitItem().actionOf(SRC, ContentRating.Mature))

                sources.setRatingOverride(SRC, SourceContentRating.Restricted)
                assertEquals(ContentAction.Hide, awaitItem().actionOf(SRC, null))
            }
        }

    @Test
    fun `a change that moves no decision gives no new gate`() =
        runTest {
            gates.flow.test {
                awaitItem()

                sources.add(testInstalled("other"))
                sources.setPinned("other", true)
                content.set(ContentRules())

                expectNoEvents()
            }
        }

    @Test
    fun `the current gate is read once from the stores`() =
        runTest {
            content.set(ContentRules(signedIn = true))

            val gate = gates.current(5.seconds)

            assertFalse(gate.hides(record("a", at = 1, rating = ContentRating.Mature)))
            assertTrue(gate.hides(record("a", at = 1, rating = ContentRating.Restricted)))
        }

    @Test
    fun `a store that does not answer is read as a fresh install after the wait`() =
        runTest {
            val silent =
                object : InstalledSourceRepository by sources {
                    override val installed: Flow<List<InstalledSource>> = flow { CompletableDeferred<Unit>().await() }
                }
            val waiting = ShellGates(content, actions, silent)
            content.set(ContentRules(signedIn = true))

            var gate: ShellGate? = null
            val job = launch { gate = waiting.current(5.seconds) }
            advanceTimeBy(4_999)
            runCurrent()
            assertNull(gate)

            advanceTimeBy(1)
            runCurrent()

            // The reader signed in, but the sources did not answer: rules and actions came from their stores, there is no floor.
            assertEquals(ContentAction.Blur, gate?.actionOf(SRC, ContentRating.Mature))
            job.join()
        }

    @Test
    fun `rules that did not answer read as signed out with the stock actions`() =
        runTest {
            val silent =
                object : ContentAccess {
                    override val rules: Flow<ContentRules> = flow { CompletableDeferred<Unit>().await() }
                }
            val waiting = ShellGates(silent, FakeLibraryContentPreferences(LibraryContentSettings()), sources)

            var gate: ShellGate? = null
            val job = launch { gate = waiting.current(5.seconds) }
            advanceTimeBy(5_000)
            runCurrent()

            assertEquals(ShellGate.Stock.rules, gate?.rules)
            job.join()
        }
}
