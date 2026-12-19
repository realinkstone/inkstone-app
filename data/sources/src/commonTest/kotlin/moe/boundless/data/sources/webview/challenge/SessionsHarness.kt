package moe.boundless.data.sources.webview.challenge

import moe.boundless.core.common.Cancellable
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.webview.BrowserDataClearedCallback
import moe.boundless.core.webview.WebViewHost
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.fakes.FakeChallengeSessionStore
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.fakes.FakeWebViewHost
import moe.boundless.data.sources.http.SourceHttpClient

/** A host that writes a note when it is asked to clear its data, so a test can prove when that happens. */
internal class NotingHost(
    private val inner: FakeWebViewHost,
    private val notes: MutableList<String>,
) : WebViewHost by inner {
    override fun clearBrowserData(callback: BrowserDataClearedCallback): Cancellable {
        notes += "browser"
        return inner.clearBrowserData(callback)
    }
}

/** An HTTP client that writes a note when its response cache is emptied. */
internal class NotingHttp(
    private val inner: FakeSourceHttpClient,
    private val notes: MutableList<String>,
) : SourceHttpClient by inner {
    override fun invalidateAll() {
        notes += "cache"
        inner.invalidateAll()
    }
}

/** `DefaultSourceSessions` over a fake store, host and HTTP client. [notes] records the order of the three steps of `forgetAll`. */
internal class SessionsHarness {
    val notes = mutableListOf<String>()
    val clock = FakeClock()
    val store = FakeChallengeSessionStore { clock.now().toEpochMilliseconds() }
    val fakeHost = FakeWebViewHost("Device/2.0")
    val registry = WebViewHostRegistry().also { it.host = NotingHost(fakeHost, notes) }
    val http = FakeSourceHttpClient()
    val sessions = DefaultSourceSessions(NotingSessions(store, notes), registry, NotingHttp(http, notes), clock)
}
