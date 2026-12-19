package moe.boundless.data.sources.engine

import moe.boundless.core.common.DefaultDispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.js.JsRuntime
import moe.boundless.core.js.JsRuntimeFactory
import moe.boundless.core.js.JsRuntimeOptions
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.core.testing.quickJsRuntimeFactory
import moe.boundless.data.sources.fakes.FakeBrowserVerifier
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeImageDescrambler
import moe.boundless.data.sources.fakes.FakeRateLanes
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.fakes.FakeSourceStateStore
import moe.boundless.data.sources.fakes.FakeWebViewScripts
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertIs

/** A real runtime that remembers whether it was closed and counts the evaluates that came after. */
internal class RecordingRuntime(
    private val inner: JsRuntime,
) : JsRuntime {
    private val closedFlag = AtomicBoolean(false)
    private val lateEvaluates = AtomicInteger()

    val isClosed: Boolean get() = closedFlag.get()
    val evaluatesAfterClose: Int get() = lateEvaluates.get()

    override suspend fun evaluate(
        script: String,
        sourceName: String,
    ): Outcome<String?> {
        if (closedFlag.get()) lateEvaluates.incrementAndGet()
        return inner.evaluate(script, sourceName)
    }

    override suspend fun close() {
        closedFlag.set(true)
        inner.close()
    }
}

/** Wraps the real QuickJS factory so a test can see each runtime an engine made. */
internal class RecordingRuntimeFactory(
    private val inner: JsRuntimeFactory = quickJsRuntimeFactory(),
    /** Used instead of the engine's own options, for a test that needs a short evaluate timeout. */
    private val options: JsRuntimeOptions? = null,
) : JsRuntimeFactory {
    val runtimes = CopyOnWriteArrayList<RecordingRuntime>()

    override suspend fun create(options: JsRuntimeOptions): Outcome<JsRuntime> =
        when (val created = inner.create(this.options ?: options)) {
            is Outcome.Success -> Outcome.Success(RecordingRuntime(created.value).also { runtimes += it })
            is Outcome.Failure -> created
        }
}

/** The real engine on real QuickJS with the frozen fakes behind it, for the end to end tests. */
internal class RealEngineHarness(
    val policy: FakeHostPolicy = FakeHostPolicy(),
    val http: FakeSourceHttpClient = FakeSourceHttpClient(),
    val state: FakeSourceStateStore = FakeSourceStateStore(),
    handlers: List<HostChannelHandler> = testHandlers(),
    runtimeOptions: JsRuntimeOptions? = null,
) {
    val log = InMemoryErrorLog()
    val console = RecordingConsoleSink()
    val runtimes = RecordingRuntimeFactory(options = runtimeOptions)
    private val services =
        HostServices(
            http = http,
            rateLanes = FakeRateLanes(),
            stateStore = state,
            descrambler = FakeImageDescrambler(),
            scripts = FakeWebViewScripts(),
            verifier = FakeBrowserVerifier(),
            hostPolicy = policy,
            errorLog = log,
        )
    private val loader = JsSourceEngineLoader(runtimes, services, handlers, DefaultDispatcherProvider, FakeClock(), console)

    suspend fun load(
        code: String,
        id: String = "test-source",
        name: String = "Test Source",
        settings: Map<String, String> = emptyMap(),
    ): Outcome<SourceEngine> = loader.load(SourceEngineSpec(id, name, code, settings))

    suspend fun loadOk(
        code: String,
        id: String = "test-source",
        name: String = "Test Source",
        settings: Map<String, String> = emptyMap(),
    ): SourceEngine = assertIs<Outcome.Success<SourceEngine>>(load(code, id, name, settings)).value
}

/** The JavaScript fixtures of the Dart engine tests. */
internal object EngineSources {
    private const val OTHER_METHODS =
        """
        async getMangaDetails(mangaId) { return { mangaInfo: {} }; }
        async getChapters(mangaId) { return []; }
        async getChapterDetails(mangaId, chapterId) { return { pages: [] }; }
        """

    /** Asks for `https://<feed>/probe`. */
    val probe: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            await App.createRequestManager({}).schedule({ url: 'https://' + request.feed + '/probe', headers: {} });
            return { results: [], metadata: null };
          }
          $OTHER_METHODS
        };
        """

    /** Asks for `https://<feed>/probe` and returns the status it got. */
    val statusProbe: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            const response = await App.createRequestManager({}).schedule({ url: 'https://' + request.feed + '/probe' });
            return { results: [], metadata: { status: response.status } };
          }
          $OTHER_METHODS
        };
        """

    val login: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            const manager = App.createRequestManager({});
            const response = await manager.schedule(App.createRequest({
              url: 'https://example.com/login',
              method: 'POST',
              headers: { 'Content-Type': 'application/json' },
              body: JSON.stringify({ user: request.title }),
            }));
            return { results: [], metadata: { status: response.status, echoed: response.data } };
          }
          $OTHER_METHODS
        };
        """

    val state: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            if (request.action === 'store') {
              await App.createSourceStateManager().store('session', request.value);
              return { results: [], metadata: null };
            }
            const value = await App.createSourceStateManager().retrieve('session');
            return { results: [], metadata: { session: value === undefined ? null : value } };
          }
          $OTHER_METHODS
        };
        """

    val settings: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            return { results: [], metadata: { serverUrl: App.getSourceSetting('serverUrl') ?? null } };
          }
          $OTHER_METHODS
        };
        """

    val cryptoJs: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            const plaintext = CryptoJS.AES.decrypt(request.ciphertext, request.password).toString(CryptoJS.enc.Utf8);
            return { results: [], metadata: { plaintext: plaintext, md5: CryptoJS.MD5('hello').toString() } };
          }
          $OTHER_METHODS
        };
        """

    /** Fires a request and returns without waiting for it, so the call ends while the request is pending. */
    val fireAndForget: String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) {
            App.createRequestManager({}).schedule({ url: 'https://example.com/slow', headers: {} }).catch(function () {});
            return { results: [], metadata: null };
          }
          $OTHER_METHODS
        };
        """

    /** A source with extra methods after the required four. */
    fun withMethods(extra: String): String =
        """
        module.exports.Source = class {
          async getSearchResults(request, metadata) { return { results: [] }; }
          $OTHER_METHODS
          $extra
        };
        """
}
