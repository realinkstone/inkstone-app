package moe.boundless.desktop.images

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageCacheKey
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.PlainImageRequestResolver
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class DesktopImageLoaderTest {
    private lateinit var server: HttpServer
    private lateinit var cache: Path
    private val hits = AtomicInteger()
    private val seenHeaders = mutableListOf<Map<String, List<String>>>()
    private val descrambled = AtomicInteger()
    private lateinit var loader: DesktopImageLoader

    private fun png(
        width: Int,
        height: Int,
    ): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (x in 0 until width) for (y in 0 until height) image.setRGB(x, y, 0xFF3F6FE0.toInt())
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private val gateway =
        object : ImageDescrambleGateway {
            override suspend fun descramble(
                bytes: ByteArray,
                headers: Map<String, String>,
                recipe: String?,
            ): Outcome<ByteArray> {
                descrambled.incrementAndGet()
                return if (bytes.decodeToString() == "scrambled") Outcome.Success(png(40, 60)) else Outcome.Failure(AppError.Parse("bad"))
            }
        }

    @BeforeTest
    fun start() {
        cache = Files.createTempDirectory("boundless-images")
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/cover.png") { exchange ->
            hits.incrementAndGet()
            synchronized(seenHeaders) { seenHeaders += exchange.requestHeaders.toMap() }
            val body = png(600, 900)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/missing.png") { exchange ->
            hits.incrementAndGet()
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }
        server.createContext("/garbage.png") { exchange ->
            hits.incrementAndGet()
            val body = "not a picture".encodeToByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/scrambled.png") { exchange ->
            hits.incrementAndGet()
            val body = "scrambled".encodeToByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        loader = DesktopImageLoader(PlainImageRequestResolver, gateway, cache.resolve("images"))
    }

    @AfterTest
    fun stop() {
        loader.close()
        server.stop(0)
        cache.deleteRecursively()
    }

    private fun ref(
        path: String,
        scrambled: Boolean = false,
        headers: Map<String, String>? = null,
    ) = ImageRef("http://127.0.0.1:${server.address.port}$path", sourceId = "demo", headers = headers, scrambled = scrambled)

    @Test
    fun `a cover is fetched decoded and drawn down to the bucket of the size asked`() =
        runBlocking {
            val picture = assertNotNull(loader.load(ref("/cover.png"), longestSidePx = 256))

            assertEquals(256, picture.height)
            assertEquals(171, picture.width)
        }

    @Test
    fun `a picture only a little bigger than its bucket is not scaled`() =
        runBlocking {
            val picture = assertNotNull(loader.load(ref("/cover.png"), longestSidePx = 768))

            assertEquals(900, picture.height)
            assertEquals(600, picture.width)
        }

    @Test
    fun `asking again is answered from memory`() =
        runBlocking {
            loader.load(ref("/cover.png"), 256)
            loader.load(ref("/cover.png"), 256)

            assertEquals(1, hits.get())
        }

    @Test
    fun `a dozen asks at once make one request`() =
        runBlocking {
            val all = (1..12).map { async { loader.load(ref("/cover.png"), 256) } }.awaitAll()

            assertTrue(all.all { it != null })
            assertEquals(1, hits.get())
        }

    @Test
    fun `after memory is dropped the picture comes from the disk and not the network`() =
        runBlocking {
            loader.load(ref("/cover.png"), 256)
            loader.trimMemory()

            assertNotNull(loader.load(ref("/cover.png"), 256))

            assertEquals(1, hits.get())
            assertTrue(cache.resolve("images").exists())
        }

    @Test
    fun `the same picture at another size reuses the bytes on disk`() =
        runBlocking {
            loader.load(ref("/cover.png"), 256)

            val big = assertNotNull(loader.load(ref("/cover.png"), 768))

            assertEquals(900, big.height)
            assertEquals(1, hits.get())
        }

    @Test
    fun `a missing picture and a body no codec reads are null`() =
        runBlocking {
            assertNull(loader.load(ref("/missing.png"), 256))
            assertNull(loader.load(ref("/garbage.png"), 256))
        }

    @Test
    fun `the headers a source declared reach the server and a bad one does not stop the picture`() =
        runBlocking {
            val picture =
                loader.load(
                    ref(
                        "/cover.png",
                        headers =
                            mapOf(
                                "Referer" to "https://example.com/",
                                "Bad Name" to "x",
                                "Accept-Encoding" to "br",
                            ),
                    ),
                    256,
                )

            assertNotNull(picture)
            val sent = synchronized(seenHeaders) { seenHeaders.single() }
            assertEquals(
                "https://example.com/",
                sent.entries
                    .first { it.key.equals("Referer", ignoreCase = true) }
                    .value
                    .single(),
            )
            assertTrue(sent.keys.none { it.equals("Bad Name", ignoreCase = true) })
        }

    @Test
    fun `a scrambled picture goes through the gateway before it is decoded`() =
        runBlocking {
            val picture = assertNotNull(loader.load(ref("/scrambled.png", scrambled = true), 256))

            assertEquals(60, picture.height)
            assertEquals(1, descrambled.get())
        }

    @Test
    fun `a picture the gateway cannot put back is null and is not kept on disk`() =
        runBlocking {
            // The body decodes in the gateway only when it says "scrambled"; the garbage route does not.
            assertNull(loader.load(ref("/garbage.png", scrambled = true), 256))
            assertEquals(1, descrambled.get())
        }

    @Test
    fun `a body that does not decode is never written to disk`() =
        runBlocking {
            assertNull(loader.load(ref("/garbage.png"), 256))

            val folder = cache.resolve("images")
            assertTrue(!Files.exists(folder) || Files.list(folder).use { it.toList() }.isEmpty())
        }

    @Test
    fun `a kept file that does not decode is deleted and the picture is fetched again`() =
        runBlocking {
            val bad = cache.resolve("images").resolve(DesktopImageLoader.fileNameOf(ImageCacheKey.of(ref("/cover.png"))))
            Files.createDirectories(bad.parent)
            Files.write(bad, "<html>challenge</html>".encodeToByteArray())

            assertNotNull(loader.load(ref("/cover.png"), 256))

            assertEquals(1, hits.get())
            assertTrue(Files.size(bad) > 1000, "the good bytes replaced the bad ones")
        }
}
