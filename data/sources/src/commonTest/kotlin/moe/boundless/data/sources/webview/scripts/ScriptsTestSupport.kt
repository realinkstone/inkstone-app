package moe.boundless.data.sources.webview.scripts

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import moe.boundless.core.common.Cancellable
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.PageClosedCallback
import moe.boundless.core.webview.ScriptCallback
import moe.boundless.core.webview.ScriptRequest
import moe.boundless.core.webview.ScriptResult
import moe.boundless.core.webview.WebViewHost
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.fakes.FakeChallengeSolver
import moe.boundless.data.sources.fakes.FakeWebViewHost
import moe.boundless.data.sources.webview.WebScriptRequest

/** Every lane on one dispatcher, so a test decides when the verifier's coroutines run. */
internal class ScriptsTestDispatchers(
    dispatcher: CoroutineDispatcher,
) : DispatcherProvider {
    override val io: CoroutineDispatcher = dispatcher
    override val default: CoroutineDispatcher = dispatcher
    override val main: CoroutineDispatcher = dispatcher
}

/**
 * A [FakeWebViewHost] that also remembers the solver each script run was given, and can be told to throw from
 * `runScript`, from `showPage` and from the cancel of a script or a page.
 */
internal class SpyWebViewHost(
    val inner: FakeWebViewHost = FakeWebViewHost(),
) : WebViewHost by inner {
    val solvers = mutableListOf<ChallengeSolver>()
    var runFails: RuntimeException? = null
    var showFails: RuntimeException? = null
    var cancelFails: RuntimeException? = null

    override fun runScript(
        request: ScriptRequest,
        challenges: ChallengeSolver,
        callback: ScriptCallback,
    ): Cancellable {
        solvers += challenges
        runFails?.let { throw it }
        return failingOnCancel(inner.runScript(request, challenges, callback))
    }

    override fun showPage(
        url: String,
        callback: PageClosedCallback,
    ): Cancellable {
        showFails?.let { throw it }
        return failingOnCancel(inner.showPage(url, callback))
    }

    private fun failingOnCancel(handle: Cancellable) =
        Cancellable {
            handle.cancel()
            cancelFails?.let { throw it }
        }
}

/** The script runner over a spy host, a fake solver and a clock the test moves. */
internal class RunnerHarness {
    val clock = FakeClock()
    val log = InMemoryErrorLog()
    val solver = FakeChallengeSolver()
    val spy = SpyWebViewHost()
    val host: FakeWebViewHost get() = spy.inner
    val registry = WebViewHostRegistry().also { it.host = spy }
    val runner = WebViewScriptRunner(webView = registry, challenges = solver, errorLog = log, clock = clock)

    /** How many scripts the host has been asked to run so far, so a test can say "asked once more". */
    val hostCalls: Int get() = host.scripts.size
}

internal fun webScript(
    script: String = "run();",
    html: String? = "<html></html>",
    url: String? = null,
    baseUrl: String = "https://example.com",
    timeoutMillis: Long = 45_000,
    runBeforePageScripts: Boolean = false,
    sourceId: String = "",
    allowedHosts: List<String>? = null,
) = WebScriptRequest(
    html = html,
    url = url,
    baseUrl = baseUrl,
    script = script,
    timeoutMillis = timeoutMillis,
    runBeforePageScripts = runBeforePageScripts,
    sourceId = sourceId,
    allowedHosts = allowedHosts,
)

/** Starts a call and lets it reach the host or the queue. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.start(
    harness: RunnerHarness,
    request: WebScriptRequest = webScript(),
): Deferred<ScriptResult> {
    val call = async { harness.runner.run(request) }
    runCurrent()
    return call
}

/** Runs a call and has the host answer it, or returns at once when the cache answered and the host was not asked. */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun TestScope.runAnswered(
    harness: RunnerHarness,
    request: WebScriptRequest,
    answer: ScriptResult,
): ScriptResult {
    val index = harness.hostCalls
    val call = start(harness, request)
    if (harness.hostCalls > index) {
        harness.host.finishScript(index, answer)
        runCurrent()
    }
    return call.await()
}

internal fun testDispatchers(scheduler: TestCoroutineScheduler) = ScriptsTestDispatchers(StandardTestDispatcher(scheduler))

internal const val PAGE_A = "https://a.example/check"
internal const val PAGE_B = "https://b.example/check"

/** The verifier over a spy host, with the test scheduler running its queue and its limit. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class VerifierHarness(
    private val scope: TestScope,
) {
    val spy = SpyWebViewHost()
    val host get() = spy.inner
    val registry = WebViewHostRegistry().also { it.host = spy }
    val log = InMemoryErrorLog()
    val verifier = BrowserVerificationCoordinator(registry, testDispatchers(scope.testScheduler), log)

    /** A caller waiting for [url]. */
    fun ask(url: String) = scope.async { verifier.verify(url) }.also { scope.runCurrent() }

    /** The addresses the host was asked to show, in order. */
    val shown: List<String> get() = host.pages.map { it.request }
}
