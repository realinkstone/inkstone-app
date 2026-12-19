package moe.boundless.data.sources.fakes

import moe.boundless.core.webview.ScriptResult
import moe.boundless.data.sources.webview.BrowserVerifier
import moe.boundless.data.sources.webview.WebScriptRequest
import moe.boundless.data.sources.webview.WebViewScripts

/** A [WebViewScripts] that answers with [result] and records each request. */
internal class FakeWebViewScripts(
    var result: ScriptResult = ScriptResult.Failure("No web view is available."),
) : WebViewScripts {
    val requests = mutableListOf<WebScriptRequest>()

    override suspend fun run(request: WebScriptRequest): ScriptResult {
        requests += request
        return result
    }
}

/** A [BrowserVerifier] that returns at once and records each URL. */
internal class FakeBrowserVerifier : BrowserVerifier {
    val urls = mutableListOf<String>()

    override suspend fun verify(url: String) {
        urls += url
    }
}
