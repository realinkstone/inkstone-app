package moe.boundless.desktop.platform

import kotlinx.coroutines.runBlocking
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.PlainImageRequestResolver
import moe.boundless.core.model.export.ImageKind
import moe.boundless.data.local.folders.FolderEntry
import moe.boundless.data.local.folders.PathFolderAccess
import moe.boundless.data.testing.FakeImageDescrambleGateway
import moe.boundless.desktop.downloads.SkiaImageTranscoder
import moe.boundless.desktop.images.DesktopImageLoader
import moe.boundless.desktop.images.LocalImageFiles
import moe.boundless.desktop.local.PdfBoxRasterizer
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.common.PDRectangle
import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.io.path.deleteRecursively
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class PlatformEdgesTest {
    private fun inFolder(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("boundless-edges")
        try {
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }

    private fun png(
        file: Path,
        alpha: Boolean,
        width: Int = 40,
        height: Int = 60,
    ) {
        val image = BufferedImage(width, height, if (alpha) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        if (alpha) g.composite = java.awt.AlphaComposite.Clear
        g.color = Color(30, 120, 200)
        g.fillRect(0, 0, width, height)
        if (alpha) {
            g.composite = java.awt.AlphaComposite.SrcOver
            g.color = Color(200, 40, 40, 255)
            g.fillRect(0, 0, width / 2, height)
        }
        g.dispose()
        ImageIO.write(image, "png", file.toFile())
    }

    @Test
    fun `a picture with transparency becomes a png for an epub and a jpeg on white for a pdf`() =
        inFolder { root ->
            val source = root.resolve("page.png").also { png(it, alpha = true) }
            val transcoder = SkiaImageTranscoder()

            val epub = transcoder.transcode(source.toOkioPath(), root.resolve("epub.out").toOkioPath(), opaque = false)
            assertEquals(ImageKind.Png, epub?.kind)
            assertEquals(40, epub?.width)
            assertEquals(60, epub?.height)
            assertEquals(0x89, root.resolve("epub.out").readBytes()[0].toInt() and 0xFF)

            val pdf = transcoder.transcode(source.toOkioPath(), root.resolve("pdf.out").toOkioPath(), opaque = true)
            assertEquals(ImageKind.Jpeg, pdf?.kind)
            val head = root.resolve("pdf.out").readBytes()
            assertEquals(0xFF, head[0].toInt() and 0xFF)
            assertEquals(0xD8, head[1].toInt() and 0xFF)
        }

    @Test
    fun `an opaque picture is a jpeg whatever the target`() =
        inFolder { root ->
            val source = root.resolve("page.png").also { png(it, alpha = false) }
            val result = SkiaImageTranscoder().transcode(source.toOkioPath(), root.resolve("out").toOkioPath(), opaque = false)
            assertEquals(ImageKind.Jpeg, result?.kind)
        }

    @Test
    fun `bytes that are no picture are skipped and not thrown`() =
        inFolder { root ->
            val source = root.resolve("page.bin").also { it.writeBytes(ByteArray(64) { 7 }) }
            assertNull(SkiaImageTranscoder().transcode(source.toOkioPath(), root.resolve("out").toOkioPath(), opaque = false))
            assertNull(
                SkiaImageTranscoder().transcode(root.resolve("missing").toOkioPath(), root.resolve("out").toOkioPath(), opaque = false),
            )
        }

    private fun pdf(
        file: Path,
        pages: Int,
    ) {
        PDDocument().use { document ->
            repeat(pages) { document.addPage(PDPage(PDRectangle.A4)) }
            document.save(file.toFile())
        }
    }

    @Test
    fun `a pdf is counted and a page is drawn as a jpeg no larger than asked`() =
        inFolder { root ->
            val file = root.resolve("book.pdf").also { pdf(it, pages = 3) }
            val rasterizer = PdfBoxRasterizer()
            runBlocking {
                assertEquals(3, rasterizer.pageCount(file.toOkioPath()))
                val bytes = assertNotNull(rasterizer.renderPage(file.toOkioPath(), 2, 600))
                assertEquals(0xFF, bytes[0].toInt() and 0xFF)
                val picture = assertNotNull(ImageIO.read(bytes.inputStream()))
                assertEquals(600, maxOf(picture.width, picture.height))
                assertNull(rasterizer.renderPage(file.toOkioPath(), 4, 600))
                assertNull(rasterizer.renderPage(file.toOkioPath(), 0, 600))
            }
        }

    @Test
    fun `a file that is no pdf answers null`() =
        inFolder { root ->
            val file = root.resolve("not.pdf").also { it.writeText("this is not a pdf") }
            runBlocking {
                assertNull(PdfBoxRasterizer().pageCount(file.toOkioPath()))
                assertNull(PdfBoxRasterizer().renderPage(file.toOkioPath(), 1, 300))
            }
        }

    @Test
    fun `a file address is read as the path it names`() {
        assertEquals(Path.of("/tmp/a b.jpg"), LocalImageFiles.fileOf("file:///tmp/a b.jpg"))
        if (HostOs.current == HostOs.Windows) {
            val expected = Path.of("C:\\Users\\me\\cover.jpg")
            assertEquals(expected, LocalImageFiles.fileOf("file://C:\\Users\\me\\cover.jpg"))
            assertEquals(expected, LocalImageFiles.fileOf("file:///C:/Users/me/cover.jpg"))
        }
        assertNull(LocalImageFiles.fileOf("https://example.com/cover.jpg"))
        assertNull(LocalImageFiles.fileOf("cover.jpg"))
    }

    @Test
    fun `a cover that is a file is drawn where it lies`() =
        inFolder { root ->
            val cover = root.resolve("cover.png").also { png(it, alpha = false, width = 120, height = 180) }
            val loader = DesktopImageLoader(PlainImageRequestResolver, FakeImageDescrambleGateway(), root.resolve("cache"))
            try {
                val bitmap = runBlocking { loader.load(ImageRef("file://$cover", "local"), 200) }
                assertNotNull(bitmap)
                assertEquals(120, bitmap.width)
                assertEquals(180, bitmap.height)
                assertTrue(
                    !Files.exists(root.resolve("cache")) || Files.list(root.resolve("cache")).use {
                        it.count()
                    } == 0L,
                    "a local picture is not copied",
                )
            } finally {
                loader.close()
            }
        }

    @Test
    fun `a missing cover file is a placeholder and not an error`() =
        inFolder { root ->
            val loader = DesktopImageLoader(PlainImageRequestResolver, FakeImageDescrambleGateway(), root.resolve("cache"))
            try {
                assertNull(runBlocking { loader.load(ImageRef("file://" + root.resolve("none.png"), "local"), 200) })
            } finally {
                loader.close()
            }
        }

    @Test
    fun `a watched folder is listed where it lies and its grant names its real path`() =
        inFolder { root ->
            val library = root.resolve("Manga").also { Files.createDirectories(it.resolve("Berserk")) }
            root.resolve("Manga/Berserk/ch1.cbz").writeBytes(ByteArray(4))
            val grant = DesktopFolderBackend.grantOf(library)
            assertEquals("Manga", grant.name)
            assertEquals(library.toRealPath().toString(), grant.displayPath)

            val listing = runBlocking { PathFolderAccess(FileSystem.SYSTEM, grant.uri.toPath()).list() }
            val names = listing.entries.map(FolderEntry::relPath).toSet()
            assertTrue("Berserk" in names)
            assertTrue("Berserk/ch1.cbz" in names)
        }

    @Test
    fun `the notification area does nothing on a machine without one`() {
        val notifier = TrayNotifier(onOpen = {})
        // A headless run has no tray: every call returns and none throws.
        notifier.showProgress("Downloading")
        notifier.notify("Done", "1 chapter downloaded.")
        notifier.clear()
    }

    @Test
    fun `the download network reads the adapters of this machine`() {
        val network = DesktopDownloadNetwork()
        val read = runBlocking { network.refresh() }
        assertNotNull(read)
        val fake =
            DesktopDownloadNetwork(adapters = {
                listOf(LinkInfo("Intel(R) Wi-Fi 6", isUp = true, isLoopback = false, isVirtual = false, hasAddress = true))
            })
        assertEquals(moe.boundless.core.model.reader.NetworkClass.Wifi, runBlocking { fake.refresh() })
    }
}
