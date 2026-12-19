package moe.boundless.data.sources.engine.host

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.descramble.ImageDescrambler
import moe.boundless.data.sources.engine.EngineSources
import moe.boundless.data.sources.engine.HostServices
import moe.boundless.data.sources.engine.JsSourceEngineLoader
import moe.boundless.data.sources.engine.RecordingConsoleSink
import moe.boundless.data.sources.engine.RecordingRuntimeFactory
import moe.boundless.data.sources.engine.SourceEngine
import moe.boundless.data.sources.engine.SourceEngineSpec
import moe.boundless.data.sources.fakes.FakeBrowserVerifier
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeImageDescrambler
import moe.boundless.data.sources.fakes.FakeRateLanes
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.fakes.FakeSourceStateStore
import moe.boundless.data.sources.fakes.FakeWebViewScripts
import moe.boundless.data.sources.webview.BrowserVerifier
import moe.boundless.data.sources.webview.WebViewScripts
import kotlin.test.assertIs

/**
 * One thread at a time for every handler coroutine. The frozen fakes count and record with plain fields, so handlers that
 * really ran in parallel would lose counts, and what is under test is how replies pair up, not the thread pool.
 */
private object OneAtATime : DispatcherProvider {
    private val lane: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1)
    override val io: CoroutineDispatcher = lane
    override val default: CoroutineDispatcher = lane
    override val main: CoroutineDispatcher = lane
}

/** The real engine on real QuickJS with the real handlers, and the frozen fakes behind them so a test sees what they did. */
internal class HandlerEngineHarness(
    val policy: FakeHostPolicy = FakeHostPolicy(),
    val http: FakeSourceHttpClient = FakeSourceHttpClient(),
    val lanes: FakeRateLanes = FakeRateLanes(),
    val state: FakeSourceStateStore = FakeSourceStateStore(),
    val descrambler: ImageDescrambler = FakeImageDescrambler(),
    val scripts: WebViewScripts = FakeWebViewScripts(),
    val verifier: BrowserVerifier = FakeBrowserVerifier(),
) {
    val log = InMemoryErrorLog()
    val runtimes = RecordingRuntimeFactory()
    val fakeDescrambler: FakeImageDescrambler get() = descrambler as FakeImageDescrambler
    val fakeScripts: FakeWebViewScripts get() = scripts as FakeWebViewScripts
    val fakeVerifier: FakeBrowserVerifier get() = verifier as FakeBrowserVerifier
    private val dispatchers: DispatcherProvider = OneAtATime
    private val services = HostServices(http, lanes, state, descrambler, scripts, verifier, policy, log)
    private val loader =
        JsSourceEngineLoader(runtimes, services, defaultHostHandlers(dispatchers), dispatchers, FakeClock(), RecordingConsoleSink())

    suspend fun loadOk(
        code: String = HandlerSources.all,
        id: String = "test-source",
        name: String = "Test Source",
    ): SourceEngine = assertIs<Outcome.Success<SourceEngine>>(loader.load(SourceEngineSpec(id, name, code, emptyMap()))).value
}

/** A source with a method for each thing a handler can be asked, so a test reaches them through the real prelude. */
internal object HandlerSources {
    val all: String =
        EngineSources.withMethods(
            """
            async ask(url) { return await App.createRequestManager().schedule({ url: url }); }
            async askStatus(url) { return (await App.createRequestManager().schedule({ url: url })).status; }
            async caught(url) {
              try { await App.createRequestManager().schedule({ url: url }); } catch (e) { return { kind: e.kind, origin: e.origin || null, message: e.message }; }
            }
            async forged(channel, payload) {
              try { return { ok: await __ask(channel, payload) }; } catch (e) { return { kind: e.kind || null, message: e.message || null }; }
            }
            async paced() {
              const manager = App.createRequestManager({ rateLimit: { requestsPerSecond: 20 } });
              const pages = await Promise.all([1, 2, 3, 4].map((p) =>
                manager.schedule(App.createRequest({ url: 'https://example.com/p' + p, method: 'GET' }))));
              return { statuses: pages.map((r) => r.status) };
            }
            async many(count) {
              const manager = App.createRequestManager();
              const replies = await Promise.all(Array.from({ length: count }, (_, i) => manager.schedule({ url: 'https://example.com/p' + i })));
              return replies.map((r) => r.data);
            }
            async storeState(value) { await App.createSourceStateManager().store('session', value); return null; }
            async readState() {
              const value = await App.createSourceStateManager().retrieve('session');
              return { session: value === undefined ? null : value };
            }
            async image(url) {
              const response = await App.createRequestManager().schedule({ url: url });
              return await App.descrambleImage({ base64: response.data, headers: response.headers });
            }
            async descramble(options) { return await App.descrambleImage(options); }
            async verify(url) {
              const reply = await App.requestBrowserVerification({ url: url });
              return { reply: reply === undefined ? 'undefined' : reply };
            }
            async webView(options) { return await App.executeInWebView(options); }
            async webViewOrThrow(feed) {
              const result = await App.executeInWebView({
                url: 'https://' + feed + '/page',
                baseUrl: 'https://' + feed + '/',
                script: '',
                timeoutMs: 50,
                runBeforePageScripts: false,
              });
              if ('error' in result) throw new Error(result.error);
              return result;
            }
            async fireAndForgetEverything() {
              const manager = App.createRequestManager();
              manager.schedule({ url: 'https://example.com/slow' }).catch(function () {});
              App.descrambleImage({ base64: 'AAEC/w==' }).catch(function () {});
              App.requestBrowserVerification({ url: 'https://example.com/verify' }).catch(function () {});
              App.executeInWebView({ url: 'https://example.com/page', baseUrl: 'https://example.com/', script: '' }).catch(function () {});
              return null;
            }
            """.trimIndent(),
        )
}

internal fun Outcome<JsonElement?>.json(): JsonElement = assertIs<Outcome.Success<JsonElement?>>(this).value!!

internal fun Outcome<JsonElement?>.asText(): String = json().toString()

internal fun Outcome<JsonElement?>.field(name: String): JsonElement = json().jsonObject.getValue(name)
