package moe.boundless.data.sources.integration

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.commonModule
import moe.boundless.core.js.JsRuntime
import moe.boundless.core.js.JsRuntimeFactory
import moe.boundless.core.js.JsRuntimeOptions
import moe.boundless.core.model.SourceListing
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.network.HttpFetcher
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.core.testing.quickJsRuntimeFactory
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.SourceCatalogRepository
import moe.boundless.data.sources.install.RestrictedContentGate
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.runtime.SourceRuntime
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The variable that turns the sweep on: source ids separated by commas, `readers` for every comic and novel source, `sample:N` for N of them. */
private const val VARIABLE = "BOUNDLESS_LIVE_SOURCES"

/** Where the report goes, as text. Without it the report is printed. */
private const val REPORT = "BOUNDLESS_LIVE_REPORT"

/** The repository the sweep installs from. */
private const val REPOSITORY = "https://inkstone.web.app"

/** A real browser's agent, so a site does not meet the test's own. */
private const val BROWSER_AGENT =
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15"

private val CALL_BUDGET: Duration = 45.seconds

/**
 * A live sweep, off unless [VARIABLE] is set: installs sources from the real catalog into the production graph (the real
 * engine on QuickJS, the real host, the app's own transport on the real network) and runs the calls a reader makes (browse, the
 * first title's details and chapters, the first chapter's pages), one source at a time. It reports where each call's time went:
 * the network (as a span and as a sum), the script, and everything else, which is the app's own waiting (pacing, throttle pauses,
 * queueing, security checks) and its mapping.
 *
 * A security check is answered "needs a person" at once, so a site behind one reports as such and no time is spent on it. Run it
 * with `BOUNDLESS_LIVE_SOURCES=chikari,novelfire BOUNDLESS_LIVE_REPORT=/tmp/sweep.txt ./gradlew :data:sources:jvmTest --tests
 * '*LiveSourceSweepTest*'`.
 */
class LiveSourceSweepTest {
    @Test
    fun `a live sweep of the sources the environment names`() {
        val wanted = System.getenv(VARIABLE)?.takeIf { it.isNotBlank() } ?: return
        runBlocking {
            val sweep = Sweep()
            try {
                val lines = sweep.run(wanted)
                val text = lines.joinToString("\n")
                System.getenv(REPORT)?.let { File(it).writeText(text + "\n") } ?: println(text)
            } finally {
                sweep.close()
            }
        }
    }
}

/** One request the transport carried. */
private class Hit(
    val host: String,
    val status: Int?,
    val startedMs: Long,
    val endedMs: Long,
)

/** The app's own transport, with every exchange timed. */
private class TimedTransport(
    private val inner: HttpTransport,
) : HttpTransport {
    val hits = CopyOnWriteArrayList<Hit>()

    override suspend fun execute(request: TransportRequest): Outcome<TransportResponse> {
        val started = nowMs()
        val outcome = inner.execute(request)
        val host =
            request.url
                .substringAfter("://")
                .substringBefore('/')
                .substringBefore('?')
        hits += Hit(host, (outcome as? Outcome.Success)?.value?.status, started, nowMs())
        return outcome
    }

    override fun recycleConnections() = inner.recycleConnections()
}

/** The real QuickJS factory, with the time every evaluate takes added up. */
private class TimedRuntimeFactory(
    private val inner: JsRuntimeFactory,
    val evaluateNanos: AtomicLong,
) : JsRuntimeFactory {
    override suspend fun create(options: JsRuntimeOptions): Outcome<JsRuntime> =
        when (val created = inner.create(options)) {
            is Outcome.Success -> Outcome.Success(TimedRuntime(created.value, evaluateNanos))
            is Outcome.Failure -> created
        }
}

private class TimedRuntime(
    private val inner: JsRuntime,
    private val evaluateNanos: AtomicLong,
) : JsRuntime {
    override suspend fun evaluate(
        script: String,
        sourceName: String,
    ): Outcome<String?> {
        val started = System.nanoTime()
        try {
            return inner.evaluate(script, sourceName)
        } finally {
            evaluateNanos.addAndGet(System.nanoTime() - started)
        }
    }

    override suspend fun close() = inner.close()
}

private fun nowMs(): Long = System.nanoTime() / 1_000_000

/** The length of the union of the spans, so requests that overlap count once. */
private fun spanMs(hits: List<Hit>): Long {
    var total = 0L
    var end = Long.MIN_VALUE
    for (hit in hits.sortedBy { it.startedMs }) {
        val from = maxOf(hit.startedMs, end)
        if (hit.endedMs > from) total += hit.endedMs - from
        end = maxOf(end, hit.endedMs)
    }
    return total
}

private class Sweep {
    private val evaluateNanos = AtomicLong()
    private val log = ThreadSafeErrorLog()
    private val host = ScriptedWebViewHost(BROWSER_AGENT).apply { challengeResult = ChallengeResult(solved = false, needsPerson = true) }

    // The real network modules, built apart so the graph below can wrap the transport they make.
    private val network = koinApplication { modules(listOf(commonModule) + realNetworkModules()) }
    private val transport = TimedTransport(network.koin.get())

    private val app =
        koinApplication {
            modules(
                sourcesCompositionRoot(
                    listOf(
                        module {
                            single<HttpTransport> { transport }
                            single<HttpFetcher> { network.koin.get() }
                        },
                    ),
                ) +
                    module {
                        single<ErrorLog> { log }
                        single<JsRuntimeFactory> { TimedRuntimeFactory(quickJsRuntimeFactory(), evaluateNanos) }
                        single<RestrictedContentGate> { RestrictedContentGate { true } }
                    },
            )
        }
    private val installer: SourceInstaller = app.koin.get()
    private val catalog: SourceCatalogRepository = app.koin.get()
    private val runtime: SourceRuntime = app.koin.get()

    init {
        app.koin.get<WebViewHostRegistry>().host = host
    }

    suspend fun close() {
        app.close()
        network.close()
    }

    suspend fun run(wanted: String): List<String> {
        val listings = (catalog.fetchSources(REPOSITORY) as Outcome.Success).value
        val readers =
            listings.filter {
                it.medium == SourceMedium.Comics || it.medium == SourceMedium.Novel ||
                    it.medium == SourceMedium.Both
            }
        val chosen =
            when {
                wanted == "readers" -> readers
                wanted.startsWith("sample:") -> readers.shuffled(kotlin.random.Random(19)).take(wanted.substringAfter(':').toInt())
                else -> wanted.split(',').map { it.trim() }.mapNotNull { id -> listings.firstOrNull { it.id == id } }
            }
        val lines = mutableListOf<String>()
        lines +=
            "${chosen.size} sources, the app's own engine and host on QuickJS, the real network, a security check answered \"needs a person\""
        lines +=
            "stage columns: total ms | requests | network span ms | script ms | the rest ms (pacing, throttle pauses, queues, mapping) | result"
        for (listing in chosen) lines += sweepSource(listing)
        return lines
    }

    private suspend fun sweepSource(listing: SourceListing): List<String> {
        val out = mutableListOf<String>()
        out += "== ${listing.id} ${listing.version} ${listing.medium}"
        val installed = installer.install(REPOSITORY, listing)
        if (installed is Outcome.Failure) return out + "   install failed: ${installed.error.message}"
        val client =
            stage(out, "load") { runtime.clientFor(listing.id) }.let { (it as? Outcome.Success)?.value } ?: return out
        val browse = stage(out, "browse") { client.search(SourceSearchQuery()) }
        val first = (browse as? Outcome.Success)?.value?.results?.firstOrNull() ?: return out
        stage(out, "details") { client.details(first.mangaId) }
        val chapters = stage(out, "chapters") { client.chapters(first.mangaId) }
        val chapter = (chapters as? Outcome.Success)?.value?.firstOrNull() ?: return out
        stage(out, "pages") { client.chapterPages(first.mangaId, chapter.id, bypassCache = true) }
        return out
    }

    /** Runs one call, times it and reports where the time went. The call is given [CALL_BUDGET], and a source over it reports so. */
    private suspend fun <T> stage(
        out: MutableList<String>,
        name: String,
        block: suspend () -> Outcome<T>,
    ): Outcome<T>? {
        val mark = transport.hits.size
        val scriptBefore = evaluateNanos.get()
        val checksBefore = host.challenges.size
        val started = nowMs()
        val outcome = withTimeoutOrNull(CALL_BUDGET) { block() }
        val total = nowMs() - started
        val hits = transport.hits.drop(mark).filter { it.startedMs >= started }
        val span = spanMs(hits)
        val script = (evaluateNanos.get() - scriptBefore) / 1_000_000
        val rest = (total - span - script).coerceAtLeast(0)
        val statuses =
            hits
                .groupingBy { it.status ?: -1 }
                .eachCount()
                .entries
                .joinToString(" ") { "${it.key}x${it.value}" }
        val checks = host.challenges.size - checksBefore
        val result =
            when (outcome) {
                null -> "NO ANSWER in ${CALL_BUDGET.inWholeSeconds} s"
                is Outcome.Success -> "ok ${describe(outcome.value)}"
                is Outcome.Failure -> "FAILED ${outcome.error.message.take(110)}"
            }
        out +=
            "   ${name.padEnd(
                8,
            )} ${total.toString().padStart(6)} | ${hits.size.toString().padStart(3)} req | net ${span.toString().padStart(6)} | " +
            "js ${script.toString().padStart(
                5,
            )} | rest ${rest.toString().padStart(6)} | $statuses${if (checks > 0) " | $checks check(s)" else ""} | $result"
        return outcome
    }

    private fun describe(value: Any?): String =
        when (value) {
            is moe.boundless.core.model.SourceSearchPage -> "${value.results.size} titles"
            is List<*> -> "${value.size} items"
            is moe.boundless.core.model.ChapterContent -> "${value.pages.size} pages${value.text?.let { ", ${it.length} chars" }.orEmpty()}"
            is moe.boundless.core.model.SourceManga -> "details"
            else -> ""
        }
}
