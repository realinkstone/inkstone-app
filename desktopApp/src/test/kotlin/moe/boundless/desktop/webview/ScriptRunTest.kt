package moe.boundless.desktop.webview

import moe.boundless.core.webview.ChallengePage
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.ScriptRequest
import moe.boundless.core.webview.ScriptResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A script in a page out of sight, driven with a page the test scripts and a clock the test winds. */
class ScriptRunTest {
    private class Rig {
        val scheduler = ManualScheduler()
        var title = "Home"
        var titleAnswer: () -> Evaluation = { Evaluation(title) }
        var reports = ""
        var scriptReply = Evaluation(null)
        val pages =
            FakePages { _, script ->
                when (script) {
                    PageScripts.TITLE -> titleAnswer()
                    PageScripts.DRAIN -> Evaluation(reports.ifEmpty { "[]" })
                    SCRIPT -> scriptReply
                    else -> Evaluation(null)
                }
            }
        val errors = RecordingErrorLog()
        val host = DesktopWebViewHost(pages, scheduler, AGENT, { true }, errors)
        val solver = FakeChallengeSolver()
        var result: ScriptResult? = null

        fun run(request: ScriptRequest = request()) = host.runScript(request, solver) { result = it }

        val page: FakePage get() = pages.pages.single()

        fun loaded() {
            page.listener.onLoaded(URL)
            scheduler.settle()
        }
    }

    @Test
    fun `the script runs once the page has loaded and its report is the result`() {
        val rig = Rig()
        rig.run()
        rig.scheduler.settle()
        assertEquals(listOf("documentStart", "load $URL"), rig.page.log)
        assertEquals(listOf(PageScripts.POST_DEFINITION), rig.page.documentStartScripts)
        assertFalse(SCRIPT in rig.page.evaluated)

        rig.loaded()
        assertEquals(1, rig.page.evaluated.count { it == SCRIPT })
        rig.reports = """[["result","{\"a\":1}"]]"""
        rig.scheduler.advance(DRAIN)

        assertEquals(ScriptResult.Value("""{"a":1}"""), rig.result)
        assertTrue(rig.page.closed)
    }

    @Test
    fun `a page that loads again does not run the script twice`() {
        val rig = Rig()
        rig.run()
        rig.scheduler.settle()

        rig.loaded()
        rig.loaded()
        rig.loaded()

        assertEquals(1, rig.page.evaluated.count { it == SCRIPT })
    }

    @Test
    fun `a script for before the page's own scripts goes in with the start of the document and is not run again`() {
        val rig = Rig()
        rig.run(request(beforePage = true))
        rig.scheduler.settle()
        rig.loaded()

        assertEquals(listOf("${PageScripts.POST_DEFINITION}\n$SCRIPT"), rig.page.documentStartScripts)
        assertFalse(SCRIPT in rig.page.evaluated)
    }

    @Test
    fun `markup is loaded as a page of its base address`() {
        val rig = Rig()
        rig.run(ScriptRequest("<p>hi</p>", null, ORIGIN, SCRIPT, false, AGENT))
        rig.scheduler.settle()

        assertEquals(listOf("documentStart", "loadHtml $ORIGIN"), rig.page.log)
    }

    @Test
    fun `an error the script reports fails the run with its text`() {
        val rig = Rig()
        rig.run()
        rig.scheduler.settle()
        rig.loaded()

        rig.reports = """[["error","boom"]]"""
        rig.scheduler.advance(DRAIN)

        assertEquals(ScriptResult.Failure("boom"), rig.result)
    }

    @Test
    fun `the first report wins`() {
        val rig = Rig()
        rig.run()
        rig.scheduler.settle()
        rig.loaded()

        rig.reports = """[["result","1"],["error","late"]]"""
        rig.scheduler.advance(DRAIN)

        assertEquals(ScriptResult.Value("1"), rig.result)
    }

    @Test
    fun `a script that does not parse fails the run at once`() {
        val rig = Rig()
        rig.scriptReply = Evaluation(null, "SyntaxError: Unexpected token")
        rig.run()
        rig.scheduler.settle()

        rig.loaded()

        assertEquals(ScriptResult.Failure("SyntaxError: Unexpected token"), rig.result)
    }

    @Test
    fun `a page that cannot be loaded fails the run`() {
        val rig = Rig()
        rig.run()
        rig.scheduler.settle()

        rig.page.listener.onLoadFailed(URL, "ERR_CONNECTION_REFUSED")
        rig.scheduler.settle()

        assertEquals(ScriptResult.Failure("The page could not be loaded."), rig.result)
    }

    @Test
    fun `a browser that stops fails the run and the error is kept`() {
        val rig = Rig()
        rig.run()
        rig.scheduler.settle()

        rig.page.listener.onFailed("The browser engine stopped.")
        rig.scheduler.settle()

        assertEquals(ScriptResult.Failure("browser engine stopped"), rig.result)
        assertEquals(1, rig.errors.lines.size)
    }

    @Test
    fun `a script that never reports ends at the backstop`() {
        val rig = Rig()
        rig.run()
        rig.scheduler.settle()
        rig.loaded()

        rig.scheduler.advance(BACKSTOP)

        assertEquals(ScriptResult.Failure("The web view timed out."), rig.result)
        assertTrue(rig.page.closed)
    }

    @Test
    fun `a page behind a check is cleared by the solver and reloaded, then the script runs`() {
        val rig = Rig()
        rig.title = "Just a moment..."
        rig.solver.result = ChallengeResult(solved = true)
        rig.run()
        rig.scheduler.settle()
        rig.loaded()

        rig.scheduler.advance(QUICK_WAIT)
        assertEquals(1, rig.solver.requests.size)
        assertEquals(
            URL,
            rig.solver.requests
                .single()
                .url,
        )
        assertEquals(
            ORIGIN,
            rig.solver.requests
                .single()
                .origin,
        )
        assertEquals(
            AGENT,
            rig.solver.requests
                .single()
                .userAgent,
        )
        assertFalse(SCRIPT in rig.page.evaluated)

        rig.title = "Home"
        rig.solver.answerAll()
        rig.scheduler.settle()
        assertEquals(2, rig.page.log.count { it == "load $URL" })
        rig.loaded()

        assertEquals(1, rig.page.evaluated.count { it == SCRIPT })
    }

    @Test
    fun `a page still behind a check after the solver ran fails the run`() {
        val rig = Rig()
        rig.title = "Just a moment..."
        rig.solver.result = ChallengeResult(solved = false)
        rig.run()
        rig.scheduler.settle()
        rig.loaded()

        rig.scheduler.advance(QUICK_WAIT)
        rig.solver.answerAll()
        rig.scheduler.settle()

        assertEquals(ScriptResult.Failure("security check not cleared"), rig.result)
        assertFalse(SCRIPT in rig.page.evaluated)
    }

    @Test
    fun `a page that is between documents is looked at again rather than run into`() {
        val rig = Rig()
        val answers = ArrayDeque(listOf(Evaluation(null, "Cannot find context"), Evaluation("Home")))
        rig.titleAnswer = { answers.removeFirst() }
        rig.run()
        rig.scheduler.settle()

        rig.loaded()
        assertFalse(SCRIPT in rig.page.evaluated)
        rig.scheduler.advance(ChallengePage.POLL_MILLIS)

        assertEquals(1, rig.page.evaluated.count { it == SCRIPT })
    }

    @Test
    fun `a handle cancelled closes the page, withdraws from the solver and reports nothing`() {
        val rig = Rig()
        rig.title = "Just a moment..."
        val handle = rig.run()
        rig.scheduler.settle()
        rig.loaded()
        rig.scheduler.advance(QUICK_WAIT)

        handle.cancel()
        rig.scheduler.advance(BACKSTOP)

        assertNull(rig.result)
        assertTrue(rig.page.closed)
        assertTrue(rig.solver.cancelled)
    }

    @Test
    fun `no result of a finished run changes it`() {
        val rig = Rig()
        rig.run()
        rig.scheduler.settle()
        rig.loaded()
        rig.reports = """[["result","1"]]"""
        rig.scheduler.advance(DRAIN)

        rig.reports = """[["error","later"]]"""
        rig.scheduler.advance(BACKSTOP)

        assertIs<ScriptResult.Value>(rig.result)
    }

    private companion object {
        const val AGENT = "Mozilla/5.0 Test Chrome/152.0.0.0"
        const val ORIGIN = "https://a.example"
        const val URL = "https://a.example/p"
        const val SCRIPT = "run()"
        const val DRAIN = 120L
        const val QUICK_WAIT = 10_000L + ChallengePage.POLL_MILLIS
        const val BACKSTOP = 180_000L

        fun request(beforePage: Boolean = false) = ScriptRequest(null, URL, ORIGIN, SCRIPT, beforePage, AGENT)
    }
}
