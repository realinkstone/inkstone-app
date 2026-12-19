package moe.boundless.desktop.ui.browse

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.PlainImageRequestResolver
import moe.boundless.core.model.SearchTag
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.core.model.design.BrowseStart
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.core.security.desktopSecretStore
import moe.boundless.data.metadata.MetadataRepository
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.testing.FakeImageDescrambleGateway
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.desktop.app.desktopModules
import moe.boundless.desktop.app.desktopReportHeader
import moe.boundless.desktop.images.DesktopImageLoader
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.ui.series.FakeMetadata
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
 * The object graph of the app over a real folder with two installed sources that answer from memory. The first, Alpha Scans, lists
 * thirty titles of ten to a page in two feeds and declares genres; every cover is a picture served from a loopback address, so the
 * grid is drawn with real art. Everything else is real (the database, the library, the preferences), so a test drives the Browse tab
 * the way a person does and then reads what was written. No network is touched.
 */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
internal class BrowseWorld(
    layout: BrowseLayout = BrowseLayout.TopBar,
    /**
     * A store to keep the preferences in instead of the file. The file store replaces its file by renaming a temporary one, which
     * Windows refuses now and then while a scanner holds the file, and that failure is the machine's and not the test's, so a test
     * that must not depend on it passes [MemoryPreferences].
     */
    preferences: DataStore<Preferences>? = null,
) : AutoCloseable {
    val root: Path = Files.createTempDirectory("boundless-browse")
    val paths = DesktopPaths(root.resolve("Boundless"))
    val alpha = FakeSourceClient("alpha", feeds = listOf(SourceFeed("recent", "Recent"), SourceFeed("popular", "Popular")))
    val beta = FakeSourceClient("beta")
    private val runtime = FakeSourceRuntime()
    val installed =
        FakeInstalledSourceRepository(listOf(testInstalled("alpha", "Alpha Scans"), testInstalled("beta", "Beta Reader")))
    private val server: HttpServer = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    val koin: Koin
    val images: DesktopImageLoader

    init {
        server.createContext("/cover") { exchange ->
            val body =
                cover(
                    exchange.requestURI.path
                        .substringAfterLast('/')
                        .substringBefore('.'),
                )
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val base = "http://127.0.0.1:${server.address.port}/cover"
        val pages = List(PAGES) { page -> List(PAGE_SIZE) { index -> title(base, page * PAGE_SIZE + index + 1) } }
        alpha.servePages(pages)
        alpha.tagsResult = Outcome.Success(listOf(SearchTag("action", "Action"), SearchTag("drama", "Drama")))
        beta.searchHandler = { Outcome.Success(SourceSearchPage(List(2) { title(base, 100 + it) }, null)) }
        runtime.clients["alpha"] = alpha
        runtime.clients["beta"] = beta

        listOf(paths.dataDirectory, paths.preferencesDirectory, paths.logsDirectory, paths.cacheDirectory, paths.downloadsDirectory)
            .forEach { Files.createDirectories(it) }
        val modules =
            desktopModules(paths, desktopSecretStore(paths.dataDirectory), desktopReportHeader()) +
                module {
                    single<SourceRuntime> { runtime }
                    single<InstalledSourceRepository> { installed }
                    // A title page opened from a catalog looks the title up in the databases: no request may leave a test.
                    single<MetadataRepository> { FakeMetadata() }
                    if (preferences != null) single<DataStore<Preferences>> { preferences }
                }
        koin = koinApplication { modules(modules) }.koin
        runBlocking { koin.get<AppearancePreferences>().update { it.copy(browseLayout = layout, browseStart = BrowseStart.Sources) } }
        images = DesktopImageLoader(PlainImageRequestResolver, FakeImageDescrambleGateway(), paths.cacheDirectory.resolve("images"))
    }

    private fun title(
        base: String,
        number: Int,
    ) = testManga(
        mangaId = "m$number",
        title = "Series $number",
        image = "$base/m$number.png",
        chapterCount = number,
        status = if (number % 3 == 0) "completed" else "ongoing",
    )

    // A cover is a gradient of its own color with the number of the title across it, so a screenshot of the grid is readable.
    private fun cover(id: String): ByteArray {
        val hue = (id.filter { it.isDigit() }.toIntOrNull() ?: 0) * HUE_STEP % 1f
        val image = BufferedImage(COVER_WIDTH, COVER_HEIGHT, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.paint =
            GradientPaint(
                0f,
                0f,
                Color.getHSBColor(hue, 0.55f, 0.75f),
                COVER_WIDTH.toFloat(),
                COVER_HEIGHT.toFloat(),
                Color.getHSBColor((hue + 0.12f) % 1f, 0.7f, 0.35f),
            )
        g.fillRect(0, 0, COVER_WIDTH, COVER_HEIGHT)
        g.color = Color(255, 255, 255, 235)
        g.font = Font("SansSerif", Font.BOLD, 150)
        g.drawString(id.filter { it.isDigit() }, 60, 480)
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

    internal companion object {
        const val PAGES = 3
        const val PAGE_SIZE = 10
        private const val COVER_WIDTH = 400
        private const val COVER_HEIGHT = 600
        private const val HUE_STEP = 0.137f
        private const val DELETE_TRIES = 5
        private const val DELETE_WAIT_MILLIS = 200L
    }
}

/** The preferences kept in memory: every store of the app reads and writes through it as it would through the file, with no disk. */
internal class MemoryPreferences : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    private val lock = Mutex()

    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        lock.withLock { transform(state.value).also { state.value = it } }
}
