package moe.boundless.core.webview

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.common.Cancellable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class NoWebViewHostTest {
    @Test
    fun `with no browser a check is never solved`() {
        var result: ChallengeResult? = null

        NoWebViewHost.solveChallenge(ChallengeRequest("https://a.example", "https://a.example", "Agent")) { result = it }

        assertFalse(result!!.solved)
    }

    @Test
    fun `with no browser a script reports a failure`() {
        var result: ScriptResult? = null
        val solver =
            object : ChallengeSolver {
                override val pendingOrigins: StateFlow<Set<String>> = MutableStateFlow(emptySet())

                override fun solve(
                    request: ChallengeRequest,
                    callback: ChallengeCallback,
                ): Cancellable {
                    callback.onResult(ChallengeResult(solved = false))
                    return Cancellable { }
                }
            }

        NoWebViewHost.runScript(ScriptRequest(null, "https://a.example", "https://a.example", "", false, "Agent"), solver) { result = it }

        assertIs<ScriptResult.Failure>(result)
    }

    @Test
    fun `with no browser a shown page closes at once`() {
        var closed = false

        NoWebViewHost.showPage("https://a.example") { closed = true }

        assertTrue(closed)
    }

    @Test
    fun `with no browser a login captures nothing`() {
        var result: LoginResult? = null

        NoWebViewHost.captureLogin(LoginRequest("https://a.example", "https://a.example", "Agent")) { result = it }

        assertFalse(result!!.captured)
    }

    @Test
    fun `with no browser there is nothing to clear so clearing succeeds`() {
        var cleared: Boolean? = null

        NoWebViewHost.clearBrowserData { cleared = it }

        assertEquals(true, cleared)
    }

    @Test
    fun `the registry starts with no browser and keeps the one installed`() {
        val registry = WebViewHostRegistry()
        assertSame(NoWebViewHost, registry.host)

        val other =
            object : WebViewHost by NoWebViewHost {
                override val userAgent: String = "Other/1.0"
            }
        registry.host = other

        assertEquals("Other/1.0", registry.host.userAgent)
    }
}
