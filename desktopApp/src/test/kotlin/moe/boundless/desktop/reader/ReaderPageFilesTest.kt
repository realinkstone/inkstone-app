package moe.boundless.desktop.reader

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.ImageRequest
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.images.PlainImageRequestResolver
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class ReaderPageFilesTest {
    private lateinit var server: HttpServer
    private lateinit var folder: Path
    private lateinit var files: ReaderPageFiles
    private val hits = AtomicInteger()
    private val descrambled = AtomicInteger()
    private val page = ReaderFixtures.page(300, 400, 1)

    private val gateway =
        object : ImageDescrambleGateway {
            override suspend fun descramble(
                bytes: ByteArray,
                headers: Map<String, String>,
                recipe: String?,
            ): Outcome<ByteArray> {
                descrambled.incrementAndGet()
                return if (bytes.decodeToString() == "scrambled") Outcome.Success(page) else Outcome.Failure(AppError.Parse("bad"))
            }
        }

    private fun url(path: String) = "http://127.0.0.1:${server.address.port}$path"

    @BeforeTest
    fun start() {
        folder = Files.createTempDirectory("reader-pages")
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/page") { exchange ->
            hits.incrementAndGet()
            exchange.sendResponseHeaders(200, page.size.toLong())
            exchange.responseBody.use { out ->
                // In two pieces, so a reader that counts the bytes sees more than one step.
                out.write(page, 0, page.size / 2)
                out.flush()
                out.write(page, page.size / 2, page.size - page.size / 2)
            }
        }
        server.createContext("/scrambled") { exchange ->
            hits.incrementAndGet()
            val body = "scrambled".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/missing") { exchange ->
            hits.incrementAndGet()
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }
        server.start()
        files = ReaderPageFiles(PlainImageRequestResolver, gateway, folder.resolve("pages"))
    }

    @AfterTest
    fun stop() {
        files.close()
        server.stop(0)
        folder.deleteRecursively()
    }

    @Test
    fun `a downloaded page is read from its file and nothing else happens`() =
        runBlocking {
            val file = folder.resolve("saved.png").also { Files.write(it, page) }

            val bytes = files.bytes(ImageRef("file://$file"))

            assertContentEquals(page, bytes)
            assertEquals(0, hits.get())
            assertEquals(false, folder.resolve("pages").exists())
        }

    @Test
    fun `a page is fetched once and then read from disk`() =
        runBlocking {
            val ref = ImageRef(url("/page"))

            val first = files.bytes(ref)
            val second = files.bytes(ref)

            assertContentEquals(page, first)
            assertContentEquals(page, second)
            assertEquals(1, hits.get())
            assertTrue(files.fileOf(ref).exists())
        }

    @Test
    fun `the progress of a fetch reaches the whole page`() =
        runBlocking {
            val steps = mutableListOf<PageFetchProgress>()

            files.bytes(ImageRef(url("/page"))) { steps += it }

            val last = steps.lastOrNull()
            assertEquals(page.size.toLong(), last?.loaded)
            assertEquals(page.size.toLong(), last?.total)
        }

    @Test
    fun `a page asked for twice at once is fetched once`() =
        runBlocking {
            val ref = ImageRef(url("/page"))

            val both = listOf(async { files.bytes(ref) }, async { files.bytes(ref) }).awaitAll()

            assertContentEquals(both[0], both[1])
            assertEquals(1, hits.get())
        }

    @Test
    fun `a page the host does not have is a server error`() =
        runBlocking {
            val failure = assertFailsWith<PageHttpException> { files.bytes(ImageRef(url("/missing"))) }

            assertEquals(404, failure.status)
            assertEquals(PageErrorKind.ServerError, PageErrorKind.of(failure))
        }

    @Test
    fun `a host that cannot be reached is no connection`() =
        runBlocking {
            val port = server.address.port
            server.stop(0)

            val failure = runCatching { files.bytes(ImageRef("http://127.0.0.1:$port/page")) }.exceptionOrNull()

            assertEquals(PageErrorKind.NoConnection, PageErrorKind.of(failure))
        }

    @Test
    fun `a scrambled page is put back in order before it is kept`() =
        runBlocking {
            val ref = ImageRef(url("/scrambled"), scrambled = true)

            val bytes = files.bytes(ref)
            val again = files.bytes(ref)

            assertContentEquals(page, bytes)
            assertContentEquals(page, again)
            assertEquals(1, descrambled.get())
            assertContentEquals(page, Files.readAllBytes(files.fileOf(ref)))
        }

    @Test
    fun `evicting a page makes the next ask fetch it again`() =
        runBlocking {
            val ref = ImageRef(url("/page"))
            files.bytes(ref)

            files.evict(ref)
            files.bytes(ref)

            assertEquals(2, hits.get())
        }

    @Test
    fun `warming keeps the page on disk and costs the next ask nothing`() =
        runBlocking {
            val ref = ImageRef(url("/page"))
            assertNull(files.cachedBytes(ref))

            assertIs<Outcome.Success<Unit>>(files.warm(ref))
            val cached = files.cachedBytes(ref)

            assertContentEquals(page, cached)
            assertEquals(1, hits.get())
        }

    @Test
    fun `warming a missing page is a failure and not a throw`() =
        runBlocking {
            val failed = files.warm(ImageRef(url("/missing")))

            val error = assertIs<Outcome.Failure>(failed).error
            assertTrue(error is AppError.Http, "$error")
        }

    @Test
    fun `the oldest pages go when the folder passes its limit`() =
        runBlocking {
            val small = ReaderPageFiles(PlainImageRequestResolver, gateway, folder.resolve("small"), limitBytes = { page.size * 2L })
            val refs = (0 until 6).map { ImageRef(url("/page?n=$it")) }

            for (ref in refs) small.bytes(ref)

            val left = Files.list(folder.resolve("small")).use { it.count() }
            assertTrue(left < refs.size, "$left of ${refs.size} pages left")
            small.close()
        }

    @Test
    fun `an unplanned exception ends the fetch with a failure and not a spinner that never stops`() =
        runBlocking {
            val broken =
                object : ImageRequestResolver {
                    override suspend fun resolve(ref: ImageRef): ImageRequest = throw IllegalStateException("boom")
                }
            val other = ReaderPageFiles(broken, gateway, folder.resolve("broken"))

            val failure = withTimeout(10_000) { runCatching { other.bytes(ImageRef(url("/page"))) }.exceptionOrNull() }

            assertIs<java.io.IOException>(failure)
            other.close()
        }
}
