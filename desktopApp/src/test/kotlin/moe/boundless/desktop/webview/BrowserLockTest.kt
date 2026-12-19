package moe.boundless.desktop.webview

import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.ScriptRequest
import moe.boundless.core.webview.ScriptResult
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The lock of the app ends what the host has open in other windows. */
class BrowserLockTest {
    private val owner = Any()

    private class Rig {
        val scheduler = ManualScheduler()
        val pages = FakePages { _, _ -> Evaluation(null) }
        val host = DesktopWebViewHost(pages, scheduler, AGENT, { true }, RecordingErrorLog())
    }

    @AfterTest
    fun unlock() = BrowserLock.set(owner, false)

    @Test
    fun `locking the app closes the page of the reader and tells the caller once`() {
        val rig = Rig()
        var closed = 0
        rig.host.showPage(URL) { closed++ }
        rig.scheduler.settle()
        BrowserLock.set(owner, true)
        rig.scheduler.settle()
        assertEquals(1, closed)
        assertTrue(
            rig.pages.pages
                .single()
                .closed,
        )
    }

    @Test
    fun `locking the app fails a check in flight and asks for a retry`() {
        val rig = Rig()
        var result: ChallengeResult? = null
        rig.host.solveChallenge(ChallengeRequest(URL, ORIGIN, AGENT)) { result = it }
        rig.scheduler.settle()
        BrowserLock.set(owner, true)
        rig.scheduler.settle()
        val ended = assertNotNull(result)
        assertFalse(ended.solved)
        assertTrue(ended.needsPerson)
        assertTrue(
            rig.pages.pages
                .single()
                .closed,
        )
    }

    @Test
    fun `locking the app fails a script with a retry message`() {
        val rig = Rig()
        var result: ScriptResult? = null
        rig.host.runScript(ScriptRequest(null, URL, ORIGIN, "run()", false, AGENT), FakeChallengeSolver()) { result = it }
        rig.scheduler.settle()
        BrowserLock.set(owner, true)
        rig.scheduler.settle()
        val failure = assertIs<ScriptResult.Failure>(result)
        assertTrue(failure.message.contains("retry"))
    }

    @Test
    fun `a request made while the app is locked opens no window`() {
        val rig = Rig()
        BrowserLock.set(owner, true)
        var closed = 0
        rig.host.showPage(URL) { closed++ }
        rig.scheduler.settle()
        assertEquals(1, closed)
        assertTrue(rig.pages.pages.isEmpty())
    }

    private companion object {
        const val AGENT = "Mozilla/5.0 Test Chrome/152.0.0.0"
        const val ORIGIN = "https://a.example"
        const val URL = "https://a.example/x"
    }
}
