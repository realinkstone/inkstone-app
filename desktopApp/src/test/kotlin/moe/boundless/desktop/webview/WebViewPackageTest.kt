package moe.boundless.desktop.webview

import com.sun.net.httpserver.HttpServer
import moe.boundless.desktop.platform.DesktopHttp
import moe.boundless.desktop.platform.HostOs
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The optional browser component: found on a release by the name of its zip, checked against the release's SHA256SUMS.txt before a
 * byte of it is unpacked, and unpacked only inside its own folder. A release is served from this machine.
 */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class WebViewPackageTest {
    private lateinit var folder: Path
    private lateinit var server: HttpServer
    private var base = ""

    /** What the served release holds: the bytes behind the zip's address, the sums file, and which releases list the zip. */
    private var zip = ByteArray(0)
    private var sums = ""
    private var latestHasPackage = true
    private var olderHasPackage = true
    private val requests = java.util.concurrent.CopyOnWriteArrayList<String>()

    @BeforeTest
    fun start() {
        folder = Files.createTempDirectory("boundless-webview")
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        base = "http://127.0.0.1:${server.address.port}"
        server.createContext("/repo/releases/latest") { exchange ->
            requests += exchange.requestURI.toString()
            reply(exchange, release(latestHasPackage))
        }
        server.createContext("/repo/releases") { exchange ->
            requests += exchange.requestURI.toString()
            reply(exchange, "[" + release(false) + "," + release(olderHasPackage) + "]")
        }
        server.createContext("/download/package") { exchange ->
            requests += exchange.requestURI.toString()
            reply(exchange, zip, "application/octet-stream")
        }
        server.createContext("/download/sums") { exchange -> reply(exchange, sums.toByteArray(), "text/plain") }
        server.start()
    }

    @AfterTest
    fun stop() {
        server.stop(0)
        folder.deleteRecursively()
    }

    private fun release(withPackage: Boolean): String {
        val assets =
            buildList {
                add("""{"name":"Boundless-3.4.171.msi","browser_download_url":"$base/download/installer","size":1}""")
                if (withPackage) {
                    add("""{"name":"${WebViewPackage.assetName()}","browser_download_url":"$base/download/package","size":${zip.size}}""")
                    add("""{"name":"SHA256SUMS.txt","browser_download_url":"$base/download/sums","size":${sums.length}}""")
                }
            }
        return """{"tag_name":"v3.4.171","assets":[${assets.joinToString(",")}]}"""
    }

    private fun reply(
        exchange: com.sun.net.httpserver.HttpExchange,
        text: String,
    ) = reply(exchange, text.toByteArray(), "application/json")

    private fun reply(
        exchange: com.sun.net.httpserver.HttpExchange,
        bytes: ByteArray,
        type: String,
    ) {
        exchange.responseHeaders.add("Content-Type", type)
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun browserZip(extra: Map<String, String> = emptyMap()): ByteArray {
        val files =
            mapOf(
                "libcef.dll" to "libcef",
                "jcef.dll" to "jcef",
                "chrome_elf.dll" to "elf",
                "jcef_helper.exe" to "helper",
                "build_meta.json" to """{"release_tag":"jcef-1+cef-152.0.6+g1+chromium-152.0.7977.83"}""",
                "locales/en-US.pak" to "pak",
            ) + extra
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { out ->
            files.forEach { (name, text) ->
                out.putNextEntry(ZipEntry(name))
                out.write(text.toByteArray())
                out.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun sha256(bytes: ByteArray): String = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun publish(
        bytes: ByteArray,
        sum: String = sha256(bytes),
    ) {
        zip = bytes
        sums = "$sum  ${WebViewPackage.assetName()}\n0000  Boundless-3.4.171.msi\n"
    }

    private fun download() = WebViewDownload(folder, "test", releaseApi = "$base/repo/releases/latest", client = DesktopHttp.client())

    @Test
    fun `the package is named for its Chromium, and the Chromium is the one the build packs`() {
        assertEquals("boundless-webview-152.0.7977.83-windows-x64.zip", WebViewPackage.assetName("152.0.7977.83"))
        assertEquals(WebViewPackage.CHROMIUM_MAJOR, WebViewPackage.CHROMIUM.substringBefore('.').toInt())
        assertTrue(WebViewPackage.CHROMIUM.matches(Regex("""\d+\.\d+\.\d+\.\d+""")), WebViewPackage.CHROMIUM)
    }

    @Test
    fun `a package whose checksum matches is unpacked into the component folder, and its progress is reported`() {
        publish(browserZip())
        val progress = mutableListOf<Float?>()

        val outcome = download().fetch { progress += it }

        val ready = assertIs<WebViewOutcome.Ready>(outcome)
        assertEquals(152, ready.bundle.chromiumMajor)
        assertEquals(folder.resolve("jcef"), ready.bundle.directory)
        assertTrue(folder.resolve("jcef/locales/en-US.pak").exists())
        assertFalse(folder.resolve(WebViewPackage.assetName() + ".part").exists(), "the download is not kept")
        assertEquals(1f, progress.last())
        assertNotNull(BrowserBundle.open(folder.resolve("jcef")))
    }

    @Test
    fun `a package that is not the one the release published is deleted and never unpacked`() {
        publish(browserZip(), sum = "0".repeat(64))

        val outcome = download().fetch { }

        assertIs<WebViewOutcome.Mismatch>(outcome)
        assertFalse(folder.resolve("jcef").exists())
        assertFalse(folder.resolve(WebViewPackage.assetName() + ".part").exists())
    }

    @Test
    fun `a package that names a file outside its folder is refused whole`() {
        val evil = browserZip(extra = mapOf("../escaped.txt" to "no"))
        publish(evil)

        val outcome = download().fetch { }

        val failed = assertIs<WebViewOutcome.Failed>(outcome)
        assertTrue("outside" in failed.reason, failed.reason)
        assertFalse(folder.resolve("../escaped.txt").normalize().exists())
        assertFalse(folder.resolve("jcef").exists())
        assertFalse(folder.resolve("jcef.new").exists(), "the half unpacked folder is removed")
    }

    @Test
    fun `a zip that is not a browser is refused after it was checked`() {
        val notBrowser = ByteArrayOutputStream()
        ZipOutputStream(notBrowser).use { out ->
            out.putNextEntry(ZipEntry("readme.txt"))
            out.write("hi".toByteArray())
            out.closeEntry()
        }
        publish(notBrowser.toByteArray())

        assertIs<WebViewOutcome.Failed>(download().fetch { })
        assertFalse(folder.resolve("jcef").exists())
    }

    @Test
    fun `a release without the package, or without its checksum, publishes nothing to run`() {
        publish(browserZip())
        latestHasPackage = false
        olderHasPackage = false

        assertIs<WebViewOutcome.NotPublished>(download().fetch { })
        assertFalse(folder.resolve("jcef").exists())
    }

    @Test
    fun `a newest release that predates the package falls back to an older one that carries it`() {
        publish(browserZip())
        latestHasPackage = false

        val outcome = download().fetch { }

        assertIs<WebViewOutcome.Ready>(outcome)
        assertTrue(requests.any { it.contains("per_page=") }, requests.toString())
    }

    @Test
    fun `an address outside the release host is never followed`() {
        publish(browserZip())
        // The release API is on one host; the assets point at another, which is not GitHub either.
        val elsewhere = WebViewDownload(folder, "test", releaseApi = "http://localhost:${server.address.port}/repo/releases/latest")

        val outcome = elsewhere.fetch { }

        // 127.0.0.1 and localhost are different hosts, so the asset addresses (127.0.0.1) are refused.
        assertIs<WebViewOutcome.Failed>(outcome)
        assertFalse(folder.resolve("jcef").exists())
    }

    @Test
    fun `the component asks for the download once however many pages wait, and says what it does`() {
        publish(browserZip())
        val notices = mutableListOf<String>()
        val component =
            WebViewComponent(download(), { synchronized(notices) { notices += it } }, moe.boundless.core.common.NoErrorLog)

        val first = component.ensure()
        component.ensure()
        val bundle = first.get(30, java.util.concurrent.TimeUnit.SECONDS)

        assertEquals(152, bundle.chromiumMajor)
        assertEquals(1, requests.count { it == "/download/package" })
        assertTrue(notices.first().startsWith("This PC has no Microsoft Edge or Google Chrome"), notices.toString())
        assertEquals(WebViewText.DOWNLOAD_READY, notices.last())
        // Once it is on disk, asking again fetches nothing. Only Windows looks for the component, so only there is it found.
        if (HostOs.current == HostOs.Windows) {
            assertNotNull(component.installed())
            component.ensure().get(5, java.util.concurrent.TimeUnit.SECONDS)
            assertEquals(1, requests.count { it == "/download/package" })
        }
    }

    @Test
    fun `a download that fails tells the reader why, fails the waiting pages, and can be tried again`() {
        publish(browserZip(), sum = "f".repeat(64))
        val notices = mutableListOf<String>()
        val component =
            WebViewComponent(download(), { synchronized(notices) { notices += it } }, moe.boundless.core.common.NoErrorLog)

        val failed = runCatching { component.ensure().get(30, java.util.concurrent.TimeUnit.SECONDS) }

        assertTrue(failed.isFailure)
        assertTrue(failed.exceptionOrNull()!!.cause is BrowserStartException, failed.exceptionOrNull().toString())
        assertEquals(WebViewText.CHECKSUM_FAILED, notices.last())
        // The next page that needs the browser starts a new attempt.
        publish(browserZip())
        assertEquals(152, component.ensure().get(30, java.util.concurrent.TimeUnit.SECONDS).chromiumMajor)
    }
}
