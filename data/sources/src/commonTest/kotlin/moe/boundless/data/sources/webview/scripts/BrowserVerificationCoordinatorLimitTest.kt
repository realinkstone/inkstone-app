package moe.boundless.data.sources.webview.scripts

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.LogLevel
import moe.boundless.data.sources.SourceLimits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** The three minute limit of a sheet, and what happens when the callers waiting for one stop waiting. */
@OptIn(ExperimentalCoroutinesApi::class)
class BrowserVerificationCoordinatorLimitTest {
    @Test
    fun `the limit of a sheet is three minutes`() {
        assertEquals(3.minutes, SourceLimits.browserVerification)
    }

    @Test
    fun `a sheet is closed after three minutes and its callers return`() =
        runTest {
            val h = VerifierHarness(this)
            val first = h.ask(PAGE_A)
            val second = h.ask(PAGE_A)

            advanceTimeBy(3.minutes - 1.milliseconds)
            runCurrent()
            assertFalse(first.isCompleted)
            assertFalse(h.host.pages[0].cancelled)

            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertTrue(first.isCompleted)
            assertTrue(second.isCompleted)
            assertTrue(h.host.pages[0].cancelled)
        }

    @Test
    fun `a sheet the reader closed in time is not cancelled when the limit passes`() =
        runTest {
            val h = VerifierHarness(this)
            val call = h.ask(PAGE_A)

            advanceTimeBy(2.minutes)
            h.host.closePage(0)
            runCurrent()
            advanceTimeBy(5.minutes)
            runCurrent()

            assertTrue(call.isCompleted)
            assertFalse(h.host.pages[0].cancelled)
        }

    @Test
    fun `the limit of a page counts from when the reader is shown it`() =
        runTest {
            val h = VerifierHarness(this)
            h.ask(PAGE_A)
            val queued = h.ask(PAGE_B)
            advanceTimeBy(100.seconds)
            h.host.closePage(0)
            runCurrent()

            advanceTimeBy(3.minutes - 1.milliseconds)
            runCurrent()
            assertFalse(queued.isCompleted)

            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertTrue(queued.isCompleted)
            assertTrue(h.host.pages[1].cancelled)
        }

    @Test
    fun `a page that waits for its turn is shown after the one in front of it times out`() =
        runTest {
            val h = VerifierHarness(this)
            h.ask(PAGE_A)
            val queued = h.ask(PAGE_B)

            advanceTimeBy(3.minutes)
            runCurrent()

            assertEquals(listOf(PAGE_A, PAGE_B), h.shown)
            assertFalse(queued.isCompleted)
        }

    @Test
    fun `a close reported after the limit does not close the next sheet`() =
        runTest {
            val h = VerifierHarness(this)
            h.ask(PAGE_A)
            val next = h.ask(PAGE_B)
            advanceTimeBy(3.minutes)
            runCurrent()

            h.host.closePage(0)
            runCurrent()

            assertFalse(next.isCompleted)
            assertFalse(h.host.pages[1].cancelled)
        }

    @Test
    fun `a host that throws while closing the page is logged and the queue moves on`() =
        runTest {
            val h = VerifierHarness(this)
            h.spy.cancelFails = IllegalStateException("window gone")
            val first = h.ask(PAGE_A)
            val next = h.ask(PAGE_B)

            advanceTimeBy(3.minutes)
            runCurrent()

            assertTrue(first.isCompleted)
            assertEquals(
                LogLevel.Warning,
                h.log.entries
                    .single()
                    .level,
            )
            assertEquals(listOf(PAGE_A, PAGE_B), h.shown)
            h.spy.cancelFails = null
            h.host.closePage(1)
            runCurrent()
            assertTrue(next.isCompleted)
        }

    @Test
    fun `one caller cancelling leaves the sheet for the others`() =
        runTest {
            val h = VerifierHarness(this)
            val leaving = h.ask(PAGE_A)
            val staying = h.ask(PAGE_A)

            leaving.cancelAndJoin()
            runCurrent()

            assertFalse(h.host.pages[0].cancelled)
            h.host.closePage(0)
            runCurrent()
            assertTrue(staying.isCompleted)
        }

    @Test
    fun `the last caller cancelling closes the sheet and shows the next page`() =
        runTest {
            val h = VerifierHarness(this)
            val only = h.ask(PAGE_A)
            val next = h.ask(PAGE_B)

            only.cancelAndJoin()
            runCurrent()

            assertTrue(h.host.pages[0].cancelled)
            assertEquals(listOf(PAGE_A, PAGE_B), h.shown)
            h.host.closePage(1)
            runCurrent()
            assertTrue(next.isCompleted)
        }

    @Test
    fun `the last caller of a page that is still waiting cancelling means it is never shown`() =
        runTest {
            val h = VerifierHarness(this)
            val front = h.ask(PAGE_A)
            val waiting = h.ask(PAGE_B)

            waiting.cancelAndJoin()
            h.host.closePage(0)
            runCurrent()

            assertTrue(front.isCompleted)
            assertEquals(listOf(PAGE_A), h.shown)
        }

    @Test
    fun `a page asked for again after its only caller left is shown again`() =
        runTest {
            val h = VerifierHarness(this)
            val first = h.ask(PAGE_A)
            first.cancelAndJoin()
            runCurrent()

            val second = h.ask(PAGE_A)

            assertEquals(listOf(PAGE_A, PAGE_A), h.shown)
            advanceTimeBy(3.minutes)
            runCurrent()
            assertTrue(second.isCompleted)
        }
}
