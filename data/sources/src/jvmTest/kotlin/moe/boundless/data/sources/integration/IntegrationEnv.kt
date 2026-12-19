package moe.boundless.data.sources.integration

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.commonModule
import moe.boundless.core.database.databaseModule
import moe.boundless.core.js.JsRuntimeFactory
import moe.boundless.core.js.jsModule
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceListing
import moe.boundless.core.network.HttpFetcher
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.UserAgentQualifier
import moe.boundless.core.network.networkModule
import moe.boundless.core.preferences.preferencesModule
import moe.boundless.core.security.SecretStore
import moe.boundless.core.security.securityModule
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.core.webview.webViewHostModule
import moe.boundless.data.sources.SourceCatalogRepository
import moe.boundless.data.sources.engine.RecordingRuntimeFactory
import moe.boundless.data.sources.engine.policy.installedHostPolicyModule
import moe.boundless.data.sources.engine.realTime
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.sourcesDataModule
import moe.boundless.data.sources.state.InstalledSourceStore
import moe.boundless.data.sources.state.SourceSettingsRepository
import okio.ByteString.Companion.encodeUtf8
import org.koin.core.Koin
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The repository every integration test publishes to. */
internal const val REPO_URL = "https://repo.example/repo"

/**
 * The modules a composition root lists to run sources (design section 20, step 1), with [network] in place of the
 * platform's own. The preferences module is listed because the install lock reads the saved unlock flag.
 *
 * `installedHostPolicyModule` is listed by hand because `sourcesDataModule` binds no `HostPolicy` yet: the engine includes
 * an empty `hostPolicyModule`, since `EngineModuleTest` binds a fake policy and would be replaced by a real one. Once that
 * module includes the real binding, this line is redundant and harmless.
 */
internal fun sourcesCompositionRoot(network: List<Module>): List<Module> =
    listOf(commonModule, jsModule, databaseModule, securityModule, webViewHostModule, preferencesModule) +
        network +
        listOf(sourcesDataModule, installedHostPolicyModule)

/** The app's own network modules, as a composition root lists them. They need a user agent string. */
internal fun realNetworkModules(): List<Module> =
    listOf(
        networkModule,
        module { single(UserAgentQualifier) { "BoundlessIntegrationTest/1.0" } },
    )

/** One source a test publishes to its repository. */
internal data class PublishedSource(
    val id: String,
    val code: String,
    val name: String = id,
    val version: String = "1.0.0",
    val hosts: List<String> = emptyList(),
    /** `mature` or `adult` as a manifest spells it, or null for a safe source. */
    val rating: String? = null,
    val settingsSchema: JsonArray = JsonArray(emptyList()),
    /** What the repository really serves, when a test wants it to differ from the code the digest was taken over. */
    val served: String? = null,
) {
    /** The lower case hex SHA-256 a repository publishes for [code]. */
    val sha256: String get() = code.encodeUtf8().sha256().hex()
}

/**
 * The real object graph of the source engine, built from the same modules a composition root lists, with only the edges
 * replaced: the network (a [FakeNetwork]), the error log (so a test can read it), the JavaScript runtime factory (the real
 * QuickJS one, wrapped to see each runtime close) and the web view host (a [ScriptedWebViewHost]). The database, the
 * secret store, the stores, the installer, the HTTP client, the challenge coordinator, the engine and the runtime are the
 * production classes. Tests drive it through the same contracts a screen would.
 */
internal class IntegrationEnv {
    val network = FakeNetwork()
    val log = ThreadSafeErrorLog()
    val runtimes = RecordingRuntimeFactory()
    val webView = ScriptedWebViewHost()
    private val published = LinkedHashMap<String, PublishedSource>()

    private val app =
        koinApplication {
            modules(
                sourcesCompositionRoot(
                    listOf(
                        module {
                            single<HttpTransport> { network }
                            single<HttpFetcher> { network }
                        },
                    ),
                ) +
                    module {
                        single<ErrorLog> { log }
                        single<JsRuntimeFactory> { runtimes }
                    },
            )
        }
    val koin: Koin = app.koin

    val runtime: SourceRuntime = koin.get()
    val installer: SourceInstaller = koin.get()
    val catalog: SourceCatalogRepository = koin.get()
    val sources: InstalledSourceStore = koin.get()
    val settings: SourceSettingsRepository = koin.get()
    val secrets: SecretStore = koin.get()

    init {
        koin.get<WebViewHostRegistry>().host = webView
    }

    /** Serves [source] and lists it in the repository's manifest, replacing an earlier publication of the same id. */
    fun publish(source: PublishedSource) {
        published[source.id] = source
        network.serve("$REPO_URL/${source.id}/index.js", source.served ?: source.code)
        network.serve("$REPO_URL/versioning.json", manifest())
    }

    /** The listing the catalog reads out of the published manifest, through the real fetcher seam and parser. */
    suspend fun listing(id: String): SourceListing = catalog.fetchSources(REPO_URL).ok().first { it.id == id }

    /** Publishes [source] and installs it the way a reader does: read the catalog, then install a listing. */
    suspend fun install(source: PublishedSource): InstalledSource {
        publish(source)
        return installer.install(REPO_URL, listing(source.id)).ok()
    }

    /** The client for an installed source, which loads its engine on real QuickJS the first time. */
    suspend fun client(id: String): SourceClient = runtime.clientFor(id).ok()

    /** Drops every loaded engine, closes every runtime and the container. */
    suspend fun close() {
        sources.installed.first().forEach { runtime.invalidate(it.id) }
        runtimes.runtimes.forEach { it.close() }
        app.close()
    }

    private fun manifest(): String =
        buildJsonObject {
            putJsonArray("sources") {
                published.values.forEach { source ->
                    add(
                        buildJsonObject {
                            put("id", source.id)
                            put("name", source.name)
                            put("version", source.version)
                            put("sha256", source.sha256)
                            source.rating?.let { put("contentRating", it) }
                            putJsonArray("hosts") { source.hosts.forEach { add(it) } }
                            put("settingsSchema", source.settingsSchema)
                        },
                    )
                }
            }
        }.toString()
}

/** Runs [block] on real threads and real time against a fresh [IntegrationEnv], and tears the environment down after. */
internal fun integrationTest(block: suspend CoroutineScope.(IntegrationEnv) -> Unit) =
    realTime {
        val env = IntegrationEnv()
        try {
            block(env)
        } finally {
            env.close()
        }
    }

/** The value of a success. */
internal fun <T> Outcome<T>.ok(): T = assertIs<Outcome.Success<T>>(this).value

/** The error of a failure. */
internal fun Outcome<*>.error() = assertIs<Outcome.Failure>(this).error

/**
 * Waits until [check] holds, for state that a fire and forget message sets on another thread, such as the rate limit a
 * source declares while it loads. Fails the test when it still does not hold after [timeout].
 */
internal suspend fun eventually(
    timeout: Duration = 5.seconds,
    check: () -> Boolean,
) {
    val held = withTimeoutOrNull(timeout) { while (!check()) delay(POLL) } != null
    assertTrue(held, "the condition did not hold within $timeout")
}

private val POLL = 10.milliseconds
