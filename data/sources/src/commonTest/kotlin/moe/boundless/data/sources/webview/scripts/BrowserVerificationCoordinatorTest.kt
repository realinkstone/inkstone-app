package moe.boundless.data.sources.webview.scripts

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.webview.NoWebViewHost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which page the reader sees, who waits for it, and what a close does. */
@OptIn(ExperimentalCoroutinesApi::class)
class BrowserVerificationCoordinatorTest {
    @Test
    fun `a request shows the page and returns when the reader closes it`() =
        runTest {
            val h = VerifierHarness(this)
            val call = h.ask(PAGE_A)

            assertEquals(listOf(PAGE_A), h.shown)
            assertFalse(call.isCompleted)

            h.host.closePage(0)
            runCurrent()
            assertTrue(call.isCompleted)
        }

    @Test
    fun `a second request for the same page waits on the same sheet`() =
        runTest {
            val h = VerifierHarness(this)
            val first = h.ask(PAGE_A)
            val second = h.ask(PAGE_A)

            assertEquals(listOf(PAGE_A), h.shown)

            h.host.closePage(0)
            runCurrent()
            assertTrue(first.isCompleted)
            assertTrue(second.isCompleted)
        }

    @Test
    fun `a request for another page waits until the first is closed`() =
        runTest {
            val h = VerifierHarness(this)
            val first = h.ask(PAGE_A)
            val second = h.ask(PAGE_B)

            assertEquals(listOf(PAGE_A), h.shown)
            assertFalse(second.isCompleted)

            h.host.closePage(0)
            runCurrent()
            assertTrue(first.isCompleted)
            assertFalse(second.isCompleted)
            assertEquals(listOf(PAGE_A, PAGE_B), h.shown)

            h.host.closePage(1)
            runCurrent()
            assertTrue(second.isCompleted)
        }

    @Test
    fun `pages are shown in the order they were asked for`() =
        runTest {
            val h = VerifierHarness(this)
            val calls = listOf(PAGE_A, PAGE_B, "https://c.example/check").map { h.ask(it) }

            repeat(3) {
                h.host.closePage(it)
                runCurrent()
            }

            assertEquals(listOf(PAGE_A, PAGE_B, "https://c.example/check"), h.shown)
            assertTrue(calls.all { it.isCompleted })
        }

    @Test
    fun `a request for a page that is waiting for its turn joins that sheet`() =
        runTest {
            val h = VerifierHarness(this)
            h.ask(PAGE_A)
            val queued = h.ask(PAGE_B)
            val joined = h.ask(PAGE_B)

            h.host.closePage(0)
            runCurrent()
            assertEquals(listOf(PAGE_A, PAGE_B), h.shown)

            h.host.closePage(1)
            runCurrent()
            assertTrue(queued.isCompleted)
            assertTrue(joined.isCompleted)
        }

    @Test
    fun `a page asked for again after it was closed is shown again`() =
        runTest {
            val h = VerifierHarness(this)
            val first = h.ask(PAGE_A)
            h.host.closePage(0)
            runCurrent()
            first.await()

            val second = h.ask(PAGE_A)

            assertEquals(listOf(PAGE_A, PAGE_A), h.shown)
            h.host.closePage(1)
            runCurrent()
            second.await()
        }

    @Test
    fun `a host that closes the page at once returns the caller`() =
        runTest {
            val h = VerifierHarness(this)
            h.registry.host = NoWebViewHost

            val call = h.ask(PAGE_A)

            assertTrue(call.isCompleted)
        }

    @Test
    fun `a host that reports the close twice is heard once`() =
        runTest {
            val h = VerifierHarness(this)
            val first = h.ask(PAGE_A)
            val second = h.ask(PAGE_B)

            h.host.closePage(0)
            h.host.closePage(0)
            runCurrent()

            assertTrue(first.isCompleted)
            assertFalse(second.isCompleted)
            assertFalse(h.host.pages[1].cancelled)
        }

    @Test
    fun `a close reported by a sheet that was replaced does not close the one in front of the reader`() =
        runTest {
            val h = VerifierHarness(this)
            val first = h.ask(PAGE_A)
            first.cancelAndJoin()
            runCurrent()
            val second = h.ask(PAGE_A)

            h.host.closePage(0)
            runCurrent()

            assertFalse(second.isCompleted)
            h.host.closePage(1)
            runCurrent()
            assertTrue(second.isCompleted)
        }

    @Test
    fun `a host that cannot show the page returns the caller and is logged`() =
        runTest {
            val h = VerifierHarness(this)
            h.spy.showFails = IllegalStateException("no window")

            val call = h.ask(PAGE_A)

            assertTrue(call.isCompleted)
            assertTrue(
                "no window" in
                    h.log.entries
                        .single()
                        .message,
            )
        }

    @Test
    fun `a page that could not be shown does not stop the next one`() =
        runTest {
            val h = VerifierHarness(this)
            h.spy.showFails = IllegalStateException("no window")
            val failed = h.ask(PAGE_A)
            h.spy.showFails = null

            val next = h.ask(PAGE_B)

            assertTrue(failed.isCompleted)
            assertEquals(listOf(PAGE_B), h.shown)
            h.host.closePage(0)
            runCurrent()
            assertTrue(next.isCompleted)
        }
}
