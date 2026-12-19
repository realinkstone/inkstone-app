package moe.boundless.data.sources.webview.scripts

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import moe.boundless.core.common.Cancellable
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.ScriptRequest
import moe.boundless.core.webview.ScriptResult
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.webview.WebScriptRequest
import moe.boundless.data.sources.webview.WebViewScripts
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The one [WebViewScripts]: port of the Flutter `WebViewScriptRunner`. A real web view is heavy and in practice serves one
 * reader waiting on one chapter, so a call waits behind the one running instead of opening a second page. The queue is
 * first in, first out, and a call that fails or times out never holds the next one back.
 *
 * Each run hands the host the source's script behind [WebViewShim], and the host answers once. The timeout is the
 * request's own and starts when the run starts, not while the call waits its turn. When it expires the answer is
 * `timed out after <ms>ms` and the host is cancelled, so its page closes. A caller that is cancelled while it runs stops
 * the host the same way, and one that is cancelled while it waits never reaches the host.
 *
 * A success is kept for [SourceLimits.webViewScriptCacheTtl] under every input that changes what the page does. A failure
 * is never kept, so a transient error is not made sticky. The cache is read when the call is made, as in Dart: a call
 * that waits behind an identical one still runs on its own. An entry past its life is dropped the next time the runner
 * looks, so nothing is held for long after its last use.
 *
 * Never fails: a missing host, a host that throws, a timeout and a script error all come back as [ScriptResult.Failure].
 */
internal class WebViewScriptRunner(
    private val webView: WebViewHostRegistry,
    private val challenges: ChallengeSolver,
    private val errorLog: ErrorLog,
    private val clock: Clock,
) : WebViewScripts {
    /** Fair, so calls run in the order they were made. */
    private val oneAtATime = Mutex()
    private val cacheLock = Mutex()
    private val cache = mutableMapOf<CacheKey, CacheEntry>()

    override suspend fun run(request: WebScriptRequest): ScriptResult {
        val key =
            CacheKey(
                request.sourceId,
                request.html,
                request.url,
                request.baseUrl,
                request.script,
                request.runBeforePageScripts,
                request.allowedHosts,
            )
        cached(key)?.let { return it }
        val result = oneAtATime.withLock { runOnHost(request) }
        if (result is ScriptResult.Value) keep(key, result)
        return result
    }

    /** Every input that changes what the page does. The timeout is left out on purpose: it only decides how long to wait. */
    private data class CacheKey(
        val sourceId: String,
        val html: String?,
        val url: String?,
        val baseUrl: String,
        val script: String,
        val runBeforePageScripts: Boolean,
        val allowedHosts: List<String>?,
    )

    private class CacheEntry(
        val result: ScriptResult.Value,
        val storedAt: Instant,
    )

    private suspend fun cached(key: CacheKey): ScriptResult.Value? =
        cacheLock.withLock {
            dropExpired()
            cache[key]?.result
        }

    private suspend fun keep(
        key: CacheKey,
        result: ScriptResult.Value,
    ) {
        cacheLock.withLock {
            dropExpired()
            cache[key] = CacheEntry(result, clock.now())
        }
    }

    /** Past its life means strictly older than the life, so an entry exactly that old still answers. */
    private fun dropExpired() {
        val now = clock.now()
        cache.entries.removeAll { now - it.value.storedAt > SourceLimits.webViewScriptCacheTtl }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun runOnHost(request: WebScriptRequest): ScriptResult {
        val reported = CompletableDeferred<ScriptResult>()
        var handle: Cancellable? = null
        try {
            val host = webView.host
            val hostRequest =
                ScriptRequest(
                    html = request.html,
                    url = request.url,
                    baseUrl = request.baseUrl,
                    script = hostGuard(request.allowedHosts) + WebViewShim.SOURCE + "\n" + request.script,
                    runBeforePageScripts = request.runBeforePageScripts,
                    userAgent = host.userAgent,
                    allowedHosts = request.allowedHosts,
                )
            // The first answer wins: a host that calls back twice, or after the timeout, changes nothing.
            handle = host.runScript(hostRequest, challenges) { result -> reported.complete(result) }
            val result = withTimeoutOrNull(request.timeoutMillis) { reported.await() }
            if (result != null) return result
            stop(handle)
            return ScriptResult.Failure("timed out after ${request.timeoutMillis}ms")
        } catch (cancelled: CancellationException) {
            stop(handle)
            throw cancelled
        } catch (failure: Exception) {
            stop(handle)
            errorLog.record("The web view could not run a script: ${failure.message.orEmpty()}".trim(), LogLevel.Error)
            return ScriptResult.Failure("The web view could not run the script.")
        }
    }

    /**
     * A first line that ends the script when the page it lands on is not on the allowlist, whatever the host does about
     * navigation. A page with no host (`about:blank`, `data:`) passes.
     */
    private fun hostGuard(hosts: List<String>?): String {
        hosts ?: return ""
        val list = Json.encodeToString(ListSerializer(String.serializer()), hosts.map { it.lowercase() })
        return "if(location.hostname&&!$list.some(function(p){var h=location.hostname.toLowerCase().replace(/\\.\$/,'');" +
            "return p.slice(0,2)==='*.'?h.slice(-(p.length-1))===p.slice(1):h===p;}))" +
            "throw new Error('host not allowed');\n"
    }

    /** Tells the host nobody waits any more. A host that throws while stopping is logged and cannot hold the queue. */
    @Suppress("TooGenericExceptionCaught")
    private fun stop(handle: Cancellable?) {
        try {
            handle?.cancel()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            errorLog.record("The web view could not stop a script: ${failure.message.orEmpty()}".trim(), LogLevel.Warning)
        }
    }
}
