package moe.boundless.desktop.ui.series

import com.sun.net.httpserver.HttpServer
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.PlainImageRequestResolver
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.security.desktopSecretStore
import moe.boundless.data.metadata.MetadataRepository
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.testing.FakeImageDescrambleGateway
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.desktop.app.desktopModules
import moe.boundless.desktop.app.desktopReportHeader
import moe.boundless.desktop.images.DesktopImageLoader
import moe.boundless.desktop.platform.DesktopPaths
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.io.path.deleteRecursively

/**
 * The object graph of the app over a real folder, with one installed source that answers from memory: a title with twelve chapters
 * and a cover served from a loopback address. Everything else is real (the database, the library, the read marks, the categories),
 * so a test drives a page the way a person does and then reads what was written. No network is touched.
 */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
internal class SeriesWorld(
    withSource: Boolean = true,
) : AutoCloseable {
    val root: Path = Files.createTempDirectory("boundless-series")
    val paths = DesktopPaths(root.resolve("Boundless"))
    val series = SeriesRef("alpha", "m1")
    val client = FakeSourceClient("alpha")

    /** What the databases say about the title. Empty: no database knows it, so the About card stays out and no request leaves the test. */
    val metadata = FakeMetadata()
    private val runtime = FakeSourceRuntime()
    private val installed =
        FakeInstalledSourceRepository(
            if (withSource) listOf(testInstalled("alpha", "Alpha Scans", website = "https://alpha.example")) else emptyList(),
        )
    private val server: HttpServer = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    val koin: Koin
    val images: DesktopImageLoader

    init {
        server.createContext("/cover.png") { exchange ->
            val body = cover()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val coverUrl = "http://127.0.0.1:${server.address.port}/cover.png"
        client.detailsHandler = {
            Outcome.Success(
                testManga(
                    "m1",
                    title = "The Demon King's Friend",
                    image = coverUrl,
                    summary = "A quiet clerk finds the throne of a fallen kingdom in his attic. ".repeat(6),
                    tags = listOf("Action", "Fantasy", "Comedy", "Slice of life", "Isekai", "Drama", "Romance"),
                    author = "A. Writer",
                    publisher = "Alpha Press",
                    status = "ongoing",
                    communityRating = 8.3,
                ),
            )
        }
        val now = System.currentTimeMillis()
        client.chaptersHandler = {
            Outcome.Success(
                List(12) { index ->
                    val number = index + 1
                    testChapter(
                        "c$number",
                        "Chapter $number",
                        number.toDouble(),
                        timeEpochMillis = now - (12 - number) * 86_400_000L,
                        scanlator = if (number % 2 == 0) "Alpha Group" else null,
                    )
                },
            )
        }
        runtime.clients["alpha"] = client

        listOf(paths.dataDirectory, paths.preferencesDirectory, paths.logsDirectory, paths.cacheDirectory, paths.downloadsDirectory)
            .forEach { Files.createDirectories(it) }
        val modules =
            desktopModules(paths, desktopSecretStore(paths.dataDirectory), desktopReportHeader()) +
                module {
                    single<SourceRuntime> { runtime }
                    single<InstalledSourceRepository> { installed }
                    single<MetadataRepository> { metadata }
                }
        koin = koinApplication { modules(modules) }.koin
        images = DesktopImageLoader(PlainImageRequestResolver, FakeImageDescrambleGateway(), paths.cacheDirectory.resolve("images"))
    }

    private fun cover(): ByteArray {
        val image = BufferedImage(600, 900, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.paint = GradientPaint(0f, 0f, Color(0x6A4C93), 600f, 900f, Color(0x1982C4))
        g.fillRect(0, 0, 600, 900)
        g.color = Color(255, 255, 255, 230)
        g.font = Font("SansSerif", Font.BOLD, 84)
        g.drawString("DEMON", 70, 420)
        g.drawString("KING", 70, 520)
        g.dispose()
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    override fun close() {
        images.close()
        koin.close()
        server.stop(0)
        repeat(DELETE_TRIES) { attempt ->
            if (runCatching { root.deleteRecursively() }.isSuccess) return
            if (attempt < DELETE_TRIES - 1) Thread.sleep(DELETE_WAIT_MILLIS)
        }
    }

    private companion object {
        const val DELETE_TRIES = 5
        const val DELETE_WAIT_MILLIS = 200L
    }
}
