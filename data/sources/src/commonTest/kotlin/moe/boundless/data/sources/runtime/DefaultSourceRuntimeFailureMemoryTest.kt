package moe.boundless.data.sources.runtime

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.fakes.installedSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** A source that failed to load is not loaded again at once: 30 seconds, then 2 minutes, then 10 minutes between tries. */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultSourceRuntimeFailureMemoryTest {
    private val failure = Outcome.Failure(AppError.Source("Alpha failed to load: syntax error"))

    private fun RuntimeHarness.broken() {
        loader.fail("a", failure)
    }

    @Test
    fun `a failed load is answered from memory inside thirty seconds`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            h.broken()

            assertEquals(failure, h.runtime.clientFor("a"))
            advanceTimeBy(29.seconds)
            assertEquals(failure, h.runtime.clientFor("a"))
            assertEquals(failure, h.runtime.clientFor("a"))

            assertEquals(1, h.loader.loadsOf("a"))
        }

    @Test
    fun `the pause grows to two minutes and then ten`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            h.broken()
            h.runtime.clientFor("a")

            advanceTimeBy(31.seconds)
            h.runtime.clientFor("a")
            assertEquals(2, h.loader.loadsOf("a"))
            advanceTimeBy(119.seconds)
            h.runtime.clientFor("a")
            assertEquals(2, h.loader.loadsOf("a"))

            advanceTimeBy(2.seconds)
            h.runtime.clientFor("a")
            assertEquals(3, h.loader.loadsOf("a"))
            advanceTimeBy(9.minutes)
            h.runtime.clientFor("a")
            assertEquals(3, h.loader.loadsOf("a"))

            advanceTimeBy(2.minutes)
            h.runtime.clientFor("a")
            assertEquals(4, h.loader.loadsOf("a"))
            // The pause stays at ten minutes from here on.
            advanceTimeBy(9.minutes)
            h.runtime.clientFor("a")
            assertEquals(4, h.loader.loadsOf("a"))
        }

    @Test
    fun `invalidating the source clears the memory`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            h.broken()
            h.runtime.clientFor("a")
            h.loader.fail("a", null)

            h.runtime.invalidate("a")

            h.runtime.clientFor("a").value()
            assertEquals(2, h.loader.loadsOf("a"))
        }

    @Test
    fun `a new sha256 clears the memory`() =
        runTest {
            val h = RuntimeHarness(this)
            h.store.upsert(installedSource(id = "a").copy(sha256 = "one"), "code")
            h.broken()
            h.runtime.clientFor("a")
            assertEquals(failure, h.runtime.clientFor("a"))
            h.loader.fail("a", null)

            h.store.upsert(installedSource(id = "a").copy(sha256 = "two"), "code")
            h.runtime.clientFor("a").value()

            assertEquals(2, h.loader.loadsOf("a"))
        }

    @Test
    fun `a source that is not installed is not remembered as a failure`() =
        runTest {
            val h = RuntimeHarness(this)

            assertTrue(h.runtime.clientFor("a").error() is AppError.NotFound)
            h.install("a")

            h.runtime.clientFor("a").value()
            assertEquals(1, h.loader.loadsOf("a"))
        }

    @Test
    fun `one source failing does not hold back another`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            h.install("b")
            h.broken()
            h.runtime.clientFor("a")

            h.runtime.clientFor("b").value()

            assertEquals(1, h.loader.loadsOf("b"))
        }
}
