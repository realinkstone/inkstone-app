package moe.boundless.desktop.platform

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateInstallerTest {
    private val directory: Path = Files.createTempDirectory("boundless-update-test")
    private val installerBytes = ByteArray(300_000) { (it % 251).toByte() }
    private val installerHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(installerBytes))
    private var server: HttpServer? = null

    @AfterTest
    fun stop() {
        server?.stop(0)
        directory.toFile().deleteRecursively()
    }

    // A release served from this machine: the MSI, and a checksum file with the given line, or no checksum file at all.
    private fun serve(sumLine: String?): String {
        val http = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server = http
        val base = "http://127.0.0.1:${http.address.port}"
        val msi = """{"name":"Boundless-3.5.200.msi","browser_download_url":"$base/Boundless-3.5.200.msi","size":${installerBytes.size}}"""
        val sums = """{"name":"SHA256SUMS.txt","browser_download_url":"$base/SHA256SUMS.txt","size":100}"""
        val assets = if (sumLine != null) "$msi,$sums" else msi
        http.createContext("/release") { exchange ->
            val body = """{"tag_name":"v3.5.200","assets":[$assets]}""".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        http.createContext("/Boundless-3.5.200.msi") { exchange ->
            exchange.sendResponseHeaders(200, installerBytes.size.toLong())
            exchange.responseBody.use { it.write(installerBytes) }
        }
        http.createContext("/SHA256SUMS.txt") { exchange ->
            val body = (sumLine ?: "").toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        http.start()
        return "$base/release"
    }

    private fun installer(api: String) = UpdateInstaller(directory, "BoundlessReader/test", api)

    @Test
    fun `an installer whose checksum matches is kept and offered`() {
        val api = serve("$installerHash *Boundless-3.5.200.msi\n")
        val progress = mutableListOf<Float?>()

        val outcome = runBlocking { installer(api).prepare { progress += it } }

        val ready = assertNotNull(outcome as? InstallerOutcome.Ready)
        assertTrue(Files.isRegularFile(ready.file))
        assertEquals(installerBytes.size.toLong(), Files.size(ready.file))
        assertEquals(1f, progress.last())
    }

    @Test
    fun `an installer that does not match its checksum is deleted and never offered`() {
        val api = serve("${"0".repeat(64)}  Boundless-3.5.200.msi\n")

        val outcome = runBlocking { installer(api).prepare() }

        assertEquals(InstallerOutcome.Mismatch, outcome)
        assertFalse(Files.exists(directory.resolve("Boundless-3.5.200.msi")))
        assertFalse(Files.exists(directory.resolve("Boundless-3.5.200.msi.part")))
    }

    @Test
    fun `a release without a checksum file is not downloaded`() {
        val outcome = runBlocking { installer(serve(null)).prepare() }

        assertEquals(InstallerOutcome.NoChecksum, outcome)
        assertFalse(Files.exists(directory.resolve("Boundless-3.5.200.msi")))
    }

    @Test
    fun `a checksum file that does not list the installer is no checksum`() {
        val outcome = runBlocking { installer(serve("$installerHash  other-file.zip\n")).prepare() }

        assertEquals(InstallerOutcome.NoChecksum, outcome)
    }

    @Test
    fun `the msi is preferred to a setup program and the checksum file is found`() {
        val json =
            """{"assets":[
                {"name":"Boundless-Setup.exe","browser_download_url":"https://github.com/x/Boundless-Setup.exe","size":5},
                {"name":"Boundless-3.5.200.msi","browser_download_url":"https://github.com/x/Boundless-3.5.200.msi","size":9},
                {"name":"SHA256SUMS.txt","browser_download_url":"https://github.com/x/SHA256SUMS.txt","size":1}]}"""

        val release = assertNotNull(ReleaseInstallers.pick(json))

        assertEquals("Boundless-3.5.200.msi", release.installer.name)
        assertEquals("SHA256SUMS.txt", release.sums?.name)
    }

    @Test
    fun `a release with no installer, or text that is not a release, picks nothing`() {
        assertNull(ReleaseInstallers.pick("""{"assets":[{"name":"app.apk","browser_download_url":"https://github.com/x/app.apk"}]}"""))
        assertNull(ReleaseInstallers.pick("not json"))
    }

    @Test
    fun `the checksum lines read in text mode, binary mode and with a folder`() {
        val hash = "a".repeat(64)

        val sums = ReleaseInstallers.parseSums("$hash  one.msi\n${"B".repeat(64)} *dist/two.exe\nnot a checksum line\n")

        assertEquals(hash, sums["one.msi"])
        assertEquals("b".repeat(64), sums["two.exe"])
        assertEquals(2, sums.size)
    }

    @Test
    fun `only secure addresses on github or the release host are trusted`() {
        val api = UpdateInstaller.LATEST_RELEASE_API

        assertTrue(ReleaseInstallers.isTrustedAddress("https://github.com/BoundlessReader/Boundless/releases/download/v1/a.msi", api))
        assertTrue(ReleaseInstallers.isTrustedAddress("https://objects.githubusercontent.com/a.msi", api))
        assertFalse(ReleaseInstallers.isTrustedAddress("http://github.com/a.msi", api))
        assertFalse(ReleaseInstallers.isTrustedAddress("https://github.com.evil.example/a.msi", api))
        assertFalse(ReleaseInstallers.isTrustedAddress("https://example.com/a.msi", api))
        assertFalse(ReleaseInstallers.isTrustedAddress("file:///C:/a.msi", api))
    }

    @Test
    fun `a setup program starts through the shell so elevation can prompt, and an msi through msiexec`() {
        val setup = Path.of("C:\\Users\\a b\\Boundless Setup.exe")
        assertEquals(listOf("cmd.exe", "/c", "start", "", setup.toString()), InstallerLauncher.commandFor(setup))
        val msi = Path.of("update.MSI")
        assertEquals(listOf("msiexec.exe", "/i", msi.toString()), InstallerLauncher.commandFor(msi))
    }
}
