package moe.boundless.desktop.webview

import moe.boundless.core.webview.ChallengePage
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The security check of the host, driven with a page the test scripts and a clock the test winds. */
class CheckRunTest {
    private class Rig(
        visible: Boolean = true,
        answer: (FakePage, String) -> Evaluation,
    ) {
        val scheduler = ManualScheduler()
        val pages = FakePages(answer)
        val errors = RecordingErrorLog()
        val host = DesktopWebViewHost(pages, scheduler, AGENT, { visible }, errors)
        var result: ChallengeResult? = null

        fun solve(request: ChallengeRequest = ChallengeRequest(URL, ORIGIN, AGENT)) = host.solveChallenge(request) { result = it }
    }

    @Test
    fun `a page that is not a check clears at once and reports its markup, cookies and agent`() {
        val rig = Rig { _, script -> readerOf(script, title = "Home", length = 5000) }
        rig.solve()
        rig.scheduler.settle()
        rig.pages.pages
            .single()
            .cookies = listOf(BrowserCookie("cf_clearance", "abc", 1_900_000_000_000), BrowserCookie("theme", "dark", null))

        rig.scheduler.advance(ChallengePage.POLL_MILLIS)

        val result = assertNotNull(rig.result)
        assertTrue(result.solved)
        assertEquals("<html>asked page</html>", result.html)
        assertEquals("cf_clearance=abc; theme=dark", result.cookieHeader)
        assertEquals(AGENT, result.userAgent)
        assertEquals(1_900_000_000_000, result.cookieExpiresAtEpochMillis)
        assertFalse(result.needsPerson)
        assertTrue(
            rig.pages.pages
                .single()
                .closed,
        )
    }

    @Test
    fun `the probe goes in before the page loads`() {
        val rig = Rig { _, script -> readerOf(script, title = "Home", length = 5000) }
        rig.solve()
        rig.scheduler.settle()

        assertEquals(
            listOf("documentStart", "load $URL"),
            rig.pages.pages
                .single()
                .log,
        )
        assertEquals(
            listOf(PageScripts.PROBE),
            rig.pages.pages
                .single()
                .documentStartScripts,
        )
    }

    @Test
    fun `a check that shows Just a moment is waited out and then clears`() {
        var reads = 0
        val rig = Rig { _, script -> readerOf(script, title = if (reads++ < 3) "Just a moment..." else "Home", length = 5000) }
        rig.solve()
        rig.scheduler.settle()

        rig.scheduler.advance(ChallengePage.POLL_MILLIS * 3)
        assertNull(rig.result)
        rig.scheduler.advance(ChallengePage.POLL_MILLIS)

        assertTrue(assertNotNull(rig.result).solved)
    }

    @Test
    fun `a check that never clears ends as needing a person when no browser may open`() {
        val rig = Rig { _, script -> readerOf(script, title = "Just a moment...", length = 100) }
        rig.solve(ChallengeRequest(URL, ORIGIN, AGENT, mayOpenBrowser = false))
        rig.scheduler.settle()

        rig.scheduler.advance(ChallengePage.HIDDEN_BUDGET_MILLIS + ChallengePage.POLL_MILLIS)

        val result = assertNotNull(rig.result)
        assertFalse(result.solved)
        assertTrue(result.needsPerson)
        assertNull(
            rig.pages.pages
                .single()
                .shownAs,
        )
        assertTrue(
            rig.pages.pages
                .single()
                .closed,
        )
    }

    @Test
    fun `a check that never clears opens a window for the reader and finishes when they close it`() {
        val rig = Rig { _, script -> readerOf(script, title = "Just a moment...", length = 100) }
        rig.solve()
        rig.scheduler.settle()

        rig.scheduler.advance(ChallengePage.HIDDEN_BUDGET_MILLIS + ChallengePage.POLL_MILLIS)

        val page = rig.pages.pages.single()
        assertNull(rig.result)
        assertEquals(WindowKind.Check, page.shownAs?.kind)
        assertEquals("a.example", page.shownAs?.host)
        assertEquals(WebViewText.CHECK_INSTRUCTION, page.hintShown)
        assertFalse(page.closed)

        page.listener.onWindowClosed()
        rig.scheduler.settle()

        val result = assertNotNull(rig.result)
        assertFalse(result.solved)
        assertTrue(result.needsPerson)
        assertTrue(page.closed)
    }

    @Test
    fun `a check the reader finishes in the window clears by itself`() {
        var cleared = false
        val rig =
            Rig {
                _,
                script,
                ->
                readerOf(script, title = if (cleared) "Home" else "Just a moment...", length = if (cleared) 5000 else 100)
            }
        rig.solve()
        rig.scheduler.settle()
        rig.scheduler.advance(ChallengePage.HIDDEN_BUDGET_MILLIS + ChallengePage.POLL_MILLIS)
        assertNotNull(
            rig.pages.pages
                .single()
                .shownAs,
        )

        cleared = true
        rig.scheduler.advance(ChallengePage.POLL_MILLIS)

        assertTrue(assertNotNull(rig.result).solved)
    }

    @Test
    fun `a check that never clears does not open a window for a reader who cannot see the app`() {
        val rig = Rig(visible = false) { _, script -> readerOf(script, title = "Just a moment...", length = 100) }
        rig.solve()
        rig.scheduler.settle()

        rig.scheduler.advance(ChallengePage.HIDDEN_BUDGET_MILLIS + ChallengePage.POLL_MILLIS)

        val result = assertNotNull(rig.result)
        assertTrue(result.needsPerson)
        assertNull(
            rig.pages.pages
                .single()
                .shownAs,
        )
    }

    @Test
    fun `a page that never loads does not need a person`() {
        val rig = Rig { _, _ -> Evaluation(null, "no page") }
        rig.solve()
        rig.scheduler.settle()

        rig.pages.pages
            .single()
            .listener
            .onLoadFailed(URL, "ERR_NAME_NOT_RESOLVED")
        rig.scheduler.settle()

        val result = assertNotNull(rig.result)
        assertFalse(result.solved)
        assertFalse(result.needsPerson)
    }

    @Test
    fun `a page that never loads gives up quickly, since no check ever showed`() {
        val rig = Rig(visible = false) { _, _ -> Evaluation(null, "no page") }
        rig.solve()
        rig.scheduler.settle()

        rig.scheduler.advance(ChallengePage.QUIET_BUDGET_MILLIS + ChallengePage.POLL_MILLIS)

        val result = assertNotNull(rig.result)
        assertFalse(result.solved)
        assertFalse(result.needsPerson)
    }

    @Test
    fun `a check that asks for a person is given only a short grace`() {
        var first = true
        val rig =
            Rig(visible = false) { _, script ->
                val events = if (first) listOf("interactiveBegin") else emptyList()
                first = false
                readerOf(script, title = "Just a moment...", length = 100, events = events)
            }
        rig.solve()
        rig.scheduler.settle()

        rig.scheduler.advance(ChallengePage.INTERACTIVE_GRACE_MILLIS + ChallengePage.POLL_MILLIS * 2)

        val result = assertNotNull(rig.result)
        assertTrue(result.needsPerson)
    }

    @Test
    fun `a browser that stops is a check not solved, and the error is kept`() {
        val rig = Rig { _, script -> readerOf(script, title = "Just a moment...", length = 100) }
        rig.solve()
        rig.scheduler.settle()

        rig.pages.pages
            .single()
            .listener
            .onFailed("The browser engine stopped.")
        rig.scheduler.settle()

        assertFalse(assertNotNull(rig.result).solved)
        assertTrue(
            rig.errors.lines
                .single()
                .contains("The browser engine stopped."),
        )
        assertTrue(
            rig.pages.pages
                .single()
                .closed,
        )
    }

    @Test
    fun `a handle cancelled closes the page and reports nothing`() {
        val rig = Rig { _, script -> readerOf(script, title = "Just a moment...", length = 100) }
        val handle = rig.solve()
        rig.scheduler.settle()

        handle.cancel()
        rig.scheduler.advance(ChallengePage.HIDDEN_BUDGET_MILLIS * 2)

        assertNull(rig.result)
        assertTrue(
            rig.pages.pages
                .single()
                .closed,
        )
    }

    @Test
    fun `the page browses as the agent asked for only when it is not the browser's own`() {
        val own = Rig { _, script -> readerOf(script, title = "Home", length = 5000) }
        own.solve()
        own.scheduler.settle()
        val other = Rig { _, script -> readerOf(script, title = "Home", length = 5000) }
        other.solve(ChallengeRequest(URL, ORIGIN, "Saved/1.0"))
        other.scheduler.settle()

        assertNull(
            own.pages.pages
                .single()
                .spec.userAgent,
        )
        assertEquals(
            "Saved/1.0",
            other.pages.pages
                .single()
                .spec.userAgent,
        )
    }

    @Test
    fun `markup of another page is not handed back as the answer`() {
        val rig =
            Rig { _, script ->
                when (script) {
                    PageScripts.COLLECT -> Evaluation("""{"h":"<html>other</html>","u":"$AGENT","l":"https://a.example/other"}""")
                    else -> readerOf(script, title = "Home", length = 5000)
                }
            }
        rig.solve()
        rig.scheduler.settle()

        rig.scheduler.advance(ChallengePage.POLL_MILLIS)

        val result = assertNotNull(rig.result)
        assertTrue(result.solved)
        assertNull(result.html)
    }

    private companion object {
        const val AGENT = "Mozilla/5.0 Test Chrome/152.0.0.0"
        const val ORIGIN = "https://a.example"
        const val URL = "https://a.example/x"

        fun readerOf(
            script: String,
            title: String,
            length: Int,
            events: List<String> = emptyList(),
        ): Evaluation =
            when (script) {
                PageScripts.SNAPSHOT -> Evaluation("""{"t":"$title","l":$length,"e":[${events.joinToString(",") { "\"$it\"" }}]}""")
                PageScripts.COLLECT -> Evaluation("""{"h":"<html>asked page</html>","u":"$AGENT","l":"$URL"}""")
                else -> Evaluation(null)
            }
    }
}
