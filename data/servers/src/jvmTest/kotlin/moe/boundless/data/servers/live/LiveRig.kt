package moe.boundless.data.servers.live

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.DefaultDispatcherProvider
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.core.testing.FakeSecretStore
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.ReadMarkChange
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadOrigin
import moe.boundless.data.library.ReadState
import moe.boundless.data.library.RemoteMark
import moe.boundless.data.local.PdfRasterizer
import moe.boundless.data.local.localDataModule
import moe.boundless.data.servers.DefaultServerAuth
import moe.boundless.data.servers.DefaultServerRepository
import moe.boundless.data.servers.ServerAuthKind
import moe.boundless.data.servers.ServerBuiltInSource
import moe.boundless.data.servers.ServerConfig
import moe.boundless.data.servers.ServerConfigStore
import moe.boundless.data.servers.ServerConnectionTester
import moe.boundless.data.servers.ServerDraft
import moe.boundless.data.servers.ServerKind
import moe.boundless.data.servers.ServerSecrets
import moe.boundless.data.servers.ServerTestResult
import moe.boundless.data.servers.ServerTransports
import moe.boundless.data.servers.kavita.KavitaSessions
import moe.boundless.data.servers.komga.BooksSeen
import moe.boundless.data.servers.pusherOf
import moe.boundless.data.servers.sync.FinishedSeen
import moe.boundless.data.servers.sync.PendingProgress
import moe.boundless.data.servers.sync.PendingProgressStore
import moe.boundless.data.servers.sync.ServerSyncCoordinator
import moe.boundless.data.sources.runtime.BookResolver
import moe.boundless.data.sources.runtime.ServerAuth
import moe.boundless.data.sources.runtime.SourceClient
import okio.FileSystem
import okio.Path
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.time.Clock

/**
 * The opt in tests that talk to real servers. They run only when the address and the login of a server are in the environment
 * (see docs/design/servers.md), so the normal suite stays hermetic.
 */
internal object LiveEnv {
    fun get(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }

    /** Runs [body] only when every variable of [names] is set; otherwise the test passes without doing anything. */
    fun <T : Any> whenSet(
        vararg names: String,
        body: suspend (Map<String, String>) -> T,
    ) {
        val values = names.associateWith { get(it) }
        if (values.values.any { it == null }) {
            println("skipped, not set: " + names.filter { values[it] == null })
            return
        }
        runBlocking { body(values.mapValues { it.value!! }) }
    }
}

internal class MemoryConfigStore : ServerConfigStore {
    val state = MutableStateFlow<List<ServerConfig>>(emptyList())
    override val configs: Flow<List<ServerConfig>> = state

    override suspend fun update(change: (List<ServerConfig>) -> List<ServerConfig>) {
        state.value = change(state.value)
    }
}

internal class MemoryPending : PendingProgressStore {
    var saved: List<PendingProgress> = emptyList()

    override suspend fun load() = saved

    override suspend fun save(list: List<PendingProgress>) {
        saved = list
    }
}

internal class RecordingMarks : ReadMarks {
    val bus = MutableSharedFlow<ReadMarkChange>(extraBufferCapacity = 16)
    val applied = mutableListOf<Pair<SeriesRef, List<RemoteMark>>>()
    override val changes: Flow<ReadMarkChange> = bus

    override suspend fun applyRemote(
        series: SeriesRef,
        marks: List<RemoteMark>,
    ): Outcome<Int> {
        applied += series to marks
        return Outcome.Success(marks.size)
    }

    override fun observe(series: SeriesRef): Flow<ReadState> = flowOf(ReadState.None)

    override suspend fun markRead(
        series: SeriesRef,
        chapterIds: Collection<String>,
        origin: ReadOrigin,
    ) = Outcome.Success(0)

    override suspend fun markUnread(
        series: SeriesRef,
        chapterIds: Collection<String>,
    ) = Outcome.Success(0)

    override suspend fun markAllUnread(series: Collection<SeriesRef>) = Outcome.Success(0)

    override suspend fun prune(
        series: SeriesRef,
        liveChapterIds: Set<String>,
    ) = Outcome.Success(0)
}

/** Checks the downloaded file is a PDF and counts its pages, so the resolver's PDF path runs without a native library. */
internal class CountingPdf : PdfRasterizer {
    var lastBytes = 0L

    override suspend fun pageCount(file: Path): Int? {
        val bytes = FileSystem.SYSTEM.read(file) { readByteArray() }
        lastBytes = bytes.size.toLong()
        if (!bytes.decodeToString(0, 5).startsWith("%PDF")) return null
        return Regex("/Type\\s*/Page(?!s)").findAll(bytes.decodeToString()).count()
    }

    override suspend fun renderPage(
        file: Path,
        pageNumber: Int,
        maxDimension: Int,
    ): ByteArray? = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
}

internal class Fetched(
    val status: Int,
    val contentType: String?,
    val bytes: ByteArray,
)

/** One saved server over the real transport, with the parts the app binds around it. */
internal class LiveRig(
    private val kind: ServerKind,
    private val url: String,
    private val authKind: ServerAuthKind,
    private val user: String?,
    private val secret: String,
    private val pin: String? = null,
) {
    val secretStore = FakeSecretStore()
    val secrets = ServerSecrets(secretStore)
    val transports = ServerTransports()
    val sessions = KavitaSessions()
    val configStore = MemoryConfigStore()
    val errors = InMemoryErrorLog()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val repository = DefaultServerRepository(configStore, secrets, transports, { id }, scope) { sessions.forget(it) }
    val marks = RecordingMarks()
    val sync =
        ServerSyncCoordinator(
            servers = repository,
            readMarks = marks,
            pending = MemoryPending(),
            pusher = pusherOf(secrets, transports, sessions),
            errorLog = errors,
            clock = Clock.System,
            scope = scope,
        )

    /** Starts the queue and waits until it listens for read marks, since a mark sent before that is lost. */
    suspend fun startSync() {
        sync.start()
        marks.bus.subscriptionCount.first { it > 0 }
    }

    val auth: DefaultServerAuth = DefaultServerAuth(repository, secrets, transports, sessions)
    private val source =
        ServerBuiltInSource(
            repository,
            secrets,
            transports,
            sessions,
            finished = { config -> FinishedSeen { id, books -> sync.pullFinished(config, id, books) } },
            seen = { config -> BooksSeen { id, books -> sync.pull(config, id, books) } },
        )
    private val http = HttpClient.newHttpClient()
    private val id =
        "live" +
            kotlin.random.Random
                .nextBytes(4)
                .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    lateinit var config: ServerConfig
        private set

    val draft: ServerDraft get() = ServerDraft(kind, url, "Live", authKind, user, pin)

    /** Tests the server, then saves it, as the add screen does. */
    suspend fun connect(): ServerConfig {
        val result = ServerConnectionTester().test(draft, secret)
        val connected = result as? ServerTestResult.Connected ?: error("not connected: $result")
        config = (repository.add(draft, secret, connected) as Outcome.Success).value
        return config
    }

    fun client(): SourceClient = source.clientFor(config.sourceId) ?: error("no client")

    /** A picture or file as the image loader fetches it: login and address from the auth seam, then a plain HTTP request. */
    suspend fun fetchAsLoader(address: String): Fetched {
        val headers = auth.headersFor(config.sourceId, address) ?: emptyMap()
        val target = if (headers.isNotEmpty()) auth.urlFor(config.sourceId, address) else address
        return fetch(target, headers)
    }

    fun fetch(
        address: String,
        headers: Map<String, String> = emptyMap(),
        method: String = "GET",
        body: String? = null,
    ): Fetched {
        val builder = HttpRequest.newBuilder(URI(address))
        headers.forEach { (k, v) -> builder.header(k, v) }
        val publisher = if (body == null) HttpRequest.BodyPublishers.noBody() else HttpRequest.BodyPublishers.ofString(body)
        if (body != null) builder.header("Content-Type", "application/json")
        val answer = http.send(builder.method(method, publisher).build(), HttpResponse.BodyHandlers.ofByteArray())
        return Fetched(answer.statusCode(), answer.headers().firstValue("content-type").orElse(null), answer.body())
    }

    /**
     * The real book resolver of the app graph, over this server's auth seam. Koin keeps a singleton inside the module value, and
     * `localDataModule` is one shared value, so the graph is built once and reaches the rig that asked last.
     */
    val books: BookResolver
        get() {
            val counting = CountingPdf()
            pdf = counting
            SharedBooks.auth = auth
            SharedBooks.pdf = counting
            return SharedBooks.resolver
        }
    var pdf: CountingPdf? = null
        private set
}

/** The one book resolver graph of the test JVM; it asks whichever rig is current. */
internal object SharedBooks {
    var auth: ServerAuth = ServerAuth.None
    var pdf: PdfRasterizer = CountingPdf()

    private val forwardingAuth =
        object : ServerAuth {
            override suspend fun headersFor(
                sourceId: String,
                url: String,
            ) = auth.headersFor(sourceId, url)

            override suspend fun urlFor(
                sourceId: String,
                url: String,
            ) = auth.urlFor(sourceId, url)

            override fun transportFor(sourceId: String) = auth.transportFor(sourceId)
        }

    private val forwardingPdf =
        object : PdfRasterizer {
            override suspend fun pageCount(file: Path) = pdf.pageCount(file)

            override suspend fun renderPage(
                file: Path,
                pageNumber: Int,
                maxDimension: Int,
            ) = pdf.renderPage(file, pageNumber, maxDimension)
        }

    val resolver: BookResolver by lazy {
        koinApplication {
            modules(
                localDataModule,
                module {
                    single<HttpTransport> {
                        object : HttpTransport {
                            override suspend fun execute(request: TransportRequest): Outcome<TransportResponse> =
                                error("a server book must not use the plain transport")

                            override fun recycleConnections() = Unit
                        }
                    }
                    single<ServerAuth> { forwardingAuth }
                    single<Clock> { Clock.System }
                    single<DispatcherProvider> { DefaultDispatcherProvider }
                    single<ErrorLog> { InMemoryErrorLog() }
                    single<PdfRasterizer> { forwardingPdf }
                },
            )
        }.koin.get<BookResolver>()
    }
}

/** True for the first bytes of a PNG, JPEG or GIF picture. */
internal fun looksLikePicture(bytes: ByteArray): Boolean =
    bytes.size > 8 &&
        (
            (bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte()) ||
                (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) ||
                (bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte())
        )

/** Decodes the picture with the JDK, so a truncated or wrong file fails. */
internal fun decodes(bytes: ByteArray): Boolean =
    javax.imageio.ImageIO
        .read(java.io.ByteArrayInputStream(bytes))
        ?.let { it.width > 0 && it.height > 0 } == true

/** The value of a success; a failure fails the test with the sentence the reader would show. */
internal fun <T> Outcome<T>.get(): T =
    when (this) {
        is Outcome.Success -> value
        is Outcome.Failure -> error("failed: ${error.message}")
    }
