package moe.boundless.kmp.benchmark

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * A loopback HTTP server inside the instrumentation process that serves the fixture of the reader benchmarks: a repository
 * manifest, one source and its generated pages and text (design 6.4). The app under test reaches it at 127.0.0.1, which only
 * the `benchmark` and `nonMinifiedRelease` builds allow in cleartext. One process runs one server and never stops it; the
 * process ending does.
 *
 * The source's code carries the server's address, and the app keeps an installed source between runs. So the server asks for
 * [PREFERRED_PORT] first, and a run that finds it taken gets a free one and has to clear the app's data once ([ReaderFixture]
 * says so when the journeys fail).
 */
internal class FixtureServer private constructor(
    private val socket: ServerSocket,
    sourceTemplate: String,
) {
    /** The port the server listens on. */
    val port: Int get() = socket.localPort

    /** The address pages and text are served under. */
    val origin: String get() = "http://${FixtureData.LOOPBACK_HOST}:$port"

    /** The repository address the journeys add. */
    val repoUrl: String get() = "$origin/repo"

    /** How many requests the server has answered, to tell an app that never reached it from one that did. */
    val requestCount: Int get() = served.get()

    private val served = AtomicInteger()
    private val workers = Executors.newCachedThreadPool { task -> Thread(task, "fixture-worker").also { it.isDaemon = true } }
    private val sourceBytes = FixtureData.sourceCode(sourceTemplate, origin).toByteArray(Charsets.UTF_8)
    private val manifestBytes = FixtureData.manifest(FixtureData.sha256Hex(sourceBytes)).toByteArray(Charsets.UTF_8)

    private fun start() {
        thread(isDaemon = true, name = "fixture-accept") {
            while (!socket.isClosed) {
                val client =
                    try {
                        socket.accept()
                    } catch (_: IOException) {
                        return@thread
                    }
                workers.execute { serve(client) }
            }
        }
    }

    // One request per connection, then the connection closes. A client that sends nothing or hangs up is dropped quietly.
    private fun serve(client: Socket) {
        try {
            client.use {
                it.soTimeout = READ_TIMEOUT_MS
                val reader = it.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                val requestLine = reader.readLine() ?: return
                while (true) {
                    val header = reader.readLine() ?: break
                    if (header.isEmpty()) break
                }
                val parts = requestLine.split(' ')
                val method = parts.getOrNull(0).orEmpty()
                val path = parts.getOrNull(1).orEmpty().substringBefore('?')
                served.incrementAndGet()
                val reply =
                    when {
                        method != "GET" && method != "HEAD" -> {
                            Reply(METHOD_NOT_ALLOWED, "Method Not Allowed", TEXT, ByteArray(0))
                        }

                        else -> {
                            route(path)?.let { body -> Reply(OK, "OK", body.type, body.bytes) }
                                ?: Reply(NOT_FOUND, "Not Found", TEXT, ByteArray(0))
                        }
                    }
                write(it.getOutputStream(), reply, headOnly = method == "HEAD")
            }
        } catch (_: IOException) {
            // The app closed the connection first, which is its right.
        }
    }

    private class Body(
        val type: String,
        val bytes: ByteArray,
    )

    private class Reply(
        val status: Int,
        val reason: String,
        val type: String,
        val bytes: ByteArray,
    )

    private fun route(path: String): Body? =
        when {
            path == "/repo/versioning.json" -> {
                Body(JSON, manifestBytes)
            }

            path == "/repo/${FixtureData.SOURCE_ID}/index.js" -> {
                Body(JAVASCRIPT, sourceBytes)
            }

            path.startsWith(COVER_PREFIX) -> {
                FixtureData.cover(path.removePrefix(COVER_PREFIX).removeSuffix(".jpg"))?.let { Body(JPEG, it) }
            }

            path.startsWith(COMIC_PREFIX) -> {
                comicPage(path.removePrefix(COMIC_PREFIX))?.let { Body(JPEG, it) }
            }

            path.startsWith(NOVEL_PREFIX) -> {
                FixtureData
                    .novelText(
                        path.removePrefix(NOVEL_PREFIX).removeSuffix(".txt"),
                    )?.let { Body(TEXT, it.toByteArray(Charsets.UTF_8)) }
            }

            else -> {
                null
            }
        }

    // `<chapter id>/<index>.jpg`: every chapter has the same 200 pages under its own addresses.
    private fun comicPage(rest: String): ByteArray? {
        val chapter = rest.substringBefore('/')
        val index = rest.substringAfter('/', "").removeSuffix(".jpg").toIntOrNull()
        return if (chapter in FixtureData.comicChapterIds && index != null) FixtureData.page(index) else null
    }

    private fun write(
        out: OutputStream,
        reply: Reply,
        headOnly: Boolean,
    ) {
        // The repository files are never cached, so a rebuilt fixture is seen at once; pictures and text may be, as a CDN's are.
        val cache = if (reply.type == JSON || reply.type == JAVASCRIPT) "no-store" else "public, max-age=3600"
        val head =
            "HTTP/1.1 ${reply.status} ${reply.reason}\r\n" +
                "Content-Type: ${reply.type}\r\n" +
                "Content-Length: ${reply.bytes.size}\r\n" +
                "Cache-Control: $cache\r\n" +
                "Connection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        if (!headOnly) out.write(reply.bytes)
        out.flush()
    }

    companion object {
        /** The port asked for first, so a source installed by an earlier run still finds the server. */
        const val PREFERRED_PORT = 38_417

        /** The instrumentation argument that moves the preferred port. */
        const val PORT_KEY = "fixturePort"

        private const val LOG_TAG = "FixtureServer"
        private const val ASSET = "fixture/fixture-source.js"
        private const val BACKLOG = 50
        private const val READ_TIMEOUT_MS = 15_000
        private const val OK = 200
        private const val NOT_FOUND = 404
        private const val METHOD_NOT_ALLOWED = 405
        private const val JSON = "application/json; charset=utf-8"
        private const val JAVASCRIPT = "application/javascript; charset=utf-8"
        private const val JPEG = "image/jpeg"
        private const val TEXT = "text/plain; charset=utf-8"
        private const val COVER_PREFIX = "/img/cover/"
        private const val COMIC_PREFIX = "/img/comic/"
        private const val NOVEL_PREFIX = "/text/novel/"

        @Volatile
        private var running: FixtureServer? = null

        /** The process's server, started on the first call: the fixture drawn, the port bound and the accept loop running. */
        fun shared(): FixtureServer =
            running ?: synchronized(this) {
                running ?: begin().also { running = it }
            }

        private fun begin(): FixtureServer {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val template =
                instrumentation.context.assets
                    .open(ASSET)
                    .use { it.readBytes().toString(Charsets.UTF_8) }
            FixtureData.warm()
            val preferred = InstrumentationRegistry.getArguments().getString(PORT_KEY)?.toIntOrNull() ?: PREFERRED_PORT
            val server = FixtureServer(bind(preferred), template)
            server.start()
            Log.i(LOG_TAG, "Serving the fixture at ${server.repoUrl}")
            return server
        }

        private fun bind(preferred: Int): ServerSocket {
            val loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
            return try {
                ServerSocket(preferred, BACKLOG, loopback)
            } catch (_: IOException) {
                Log.w(LOG_TAG, "Port $preferred is taken, using a free one; a source installed earlier will not find the server")
                ServerSocket(0, BACKLOG, loopback)
            }
        }
    }
}
