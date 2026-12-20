package moe.boundless.desktop.update

import app.inkstone.ui.app.update.InstallStart
import app.inkstone.ui.app.update.UpdateAction
import app.inkstone.ui.app.update.UpdateProblem
import app.inkstone.ui.app.update.UpdateTarget
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import moe.boundless.core.model.updates.UpdateAsset
import moe.boundless.desktop.platform.HostOs
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import java.util.Base64
import java.util.HexFormat
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Sha256Test {
    private val directory: Path = Files.createTempDirectory("inkstone-sha-test")

    @AfterTest
    fun clean() {
        directory.toFile().deleteRecursively()
    }

    @Test
    fun aFileHashesToTheKnownDigest() {
        val file = directory.resolve("abc.txt")
        Files.writeString(file, "abc")
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Sha256.of(file))
        assertTrue(Sha256.matches(file, "BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD"))
    }

    @Test
    fun aChangedOrMissingFileDoesNotMatch() {
        val file = directory.resolve("abc.txt")
        Files.writeString(file, "abd")
        assertFalse(Sha256.matches(file, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"))
        assertFalse(Sha256.matches(directory.resolve("gone.msi"), "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"))
    }
}

class DesktopUpdatePlatformTest {
    private val directory: Path = Files.createTempDirectory("inkstone-update-test")
    private val bytes = ByteArray(300_000) { (it % 251).toByte() }
    private val sum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
    private val served = AtomicInteger()
    private var server: HttpServer? = null

    @AfterTest
    fun stop() {
        server?.stop(0)
        directory.toFile().deleteRecursively()
    }

    private fun serve(): UpdateAsset {
        val http = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server = http
        http.createContext("/inkstone-v0.2.0-windows-x64.msi") { exchange ->
            served.incrementAndGet()
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        http.start()
        val name = "inkstone-v0.2.0-windows-x64.msi"
        return UpdateAsset(name, "http://127.0.0.1:${http.address.port}/$name", bytes.size.toLong())
    }

    private fun platform() = DesktopUpdatePlatform(directory, UpdateTarget.Windows, NoHandOff, "Inkstone-test", trusted = { true })

    @Test
    fun aDownloadThatMatchesItsChecksumIsKept() =
        runBlocking {
            val asset = serve()
            val progress = mutableListOf<Float?>()
            val file = Path.of(platform().download(asset, sum) { progress += it })
            assertEquals(directory.resolve(asset.name), file)
            assertEquals(sum, Sha256.of(file))
            assertEquals(1f, progress.last())
            assertFalse(Files.exists(directory.resolve(asset.name + ".part")))
        }

    @Test
    fun aDownloadThatDoesNotMatchIsDeleted() {
        val asset = serve()
        val wrong = sum.replaceFirst(sum[0], if (sum[0] == '0') '1' else '0')
        assertFailsWith<UpdateProblem> { runBlocking { platform().download(asset, wrong) {} } }
        Files.list(directory).use { assertEquals(0, it.count()) }
    }

    @Test
    fun aFileVerifiedEarlierIsNotDownloadedAgain() =
        runBlocking {
            val asset = serve()
            platform().download(asset, sum) {}
            platform().download(asset, sum) {}
            assertEquals(1, served.get())
        }

    @Test
    fun onlyGithubAddressesAreFetchedByDefault() {
        val asset = serve()
        val strict = DesktopUpdatePlatform(directory, UpdateTarget.Windows, NoHandOff, "Inkstone-test")
        assertFailsWith<java.io.IOException> { runBlocking { strict.download(asset, sum) {} } }
        assertEquals(0, served.get())
    }

    @Test
    fun cleaningKeepsOnlyTheReadyFile() {
        val keep = directory.resolve("inkstone-v0.2.0-windows-x64.msi")
        Files.writeString(keep, "new")
        Files.writeString(directory.resolve("inkstone-v0.1.5-windows-x64.msi"), "old")
        Files.writeString(directory.resolve("install.log"), "log")
        platform().clean(keep.toString())
        Files.list(directory).use { assertEquals(listOf(keep), it.toList()) }
        platform().clean(null)
        Files.list(directory).use { assertEquals(0, it.count()) }
    }

    @Test
    fun aMissingFileIsReportedSoItIsFetchedAgain() =
        runBlocking {
            assertEquals(InstallStart.Missing, platform().install(directory.resolve("gone.msi").toString()))
        }

    @Test
    fun aNameCannotLeaveTheUpdateFolder() {
        assertEquals("evil.msi", DesktopUpdatePlatform.fileName("../../evil.msi"))
        assertEquals("evil.msi", DesktopUpdatePlatform.fileName("..\\..\\evil.msi"))
        assertFailsWith<IllegalArgumentException> { DesktopUpdatePlatform.fileName("..") }
    }

    private object NoHandOff : UpdateHandOff {
        override val action: UpdateAction = UpdateAction.Restart

        override fun start(file: Path): InstallStart = InstallStart.Failed
    }
}

class DesktopUpdateTargetTest {
    @Test
    fun eachSystemTakesItsOwnFile() {
        assertEquals(UpdateTarget.Windows, DesktopAppUpdates.target(HostOs.Windows, "amd64"))
        assertEquals(UpdateTarget.Mac(appleSilicon = true), DesktopAppUpdates.target(HostOs.MacOs, "aarch64"))
        assertEquals(UpdateTarget.Mac(appleSilicon = false), DesktopAppUpdates.target(HostOs.MacOs, "x86_64"))
        assertEquals(UpdateTarget.Linux("amd64"), DesktopAppUpdates.target(HostOs.Linux, "amd64"))
        assertEquals(UpdateTarget.Linux("arm64"), DesktopAppUpdates.target(HostOs.Linux, "aarch64"))
        assertNull(DesktopAppUpdates.target(HostOs.Linux, "riscv64"))
    }

    @Test
    fun onlyTheDebInstallUnderOptUpdatesOnLinux() {
        assertTrue(DesktopAppUpdates.isDebInstall(Paths.get("/opt/inkstone/bin/Inkstone")))
        assertFalse(DesktopAppUpdates.isDebInstall(Paths.get("/home/me/Inkstone/bin/Inkstone")))
    }
}

class WindowsUpdateScriptTest {
    @Test
    fun singleQuotesOfEveryKindAreDoubled() {
        assertEquals("'C:\\Users\\O''Brien\\x.msi'", WindowsUpdateScript.quote("C:\\Users\\O'Brien\\x.msi"))
        assertEquals("'a\u2019\u2019b'", WindowsUpdateScript.quote("a\u2019b"))
    }

    @Test
    fun theHelperWaitsInstallsQuietlyAndReopens() {
        val helper =
            WindowsUpdateScript.helper(
                pid = 4242,
                msi = Paths.get("C:\\Users\\me\\AppData\\Local\\Inkstone\\cache\\app-update\\inkstone-v0.2.0-windows-x64.msi"),
                exe = Paths.get("C:\\Users\\me\\AppData\\Local\\Inkstone\\Inkstone.exe"),
                log = Paths.get("C:\\Temp\\install.log"),
                systemRoot = "C:\\Windows",
            )
        assertTrue("\$appPid = 4242" in helper)
        assertTrue("Get-Process -Id \$appPid" in helper)
        assertTrue("/qn /norestart" in helper)
        assertTrue("\$msiexec = 'C:\\Windows\\System32\\msiexec.exe'" in helper)
        // The MSI decides its own folder, so the library beside a 0.1.0 install is never touched.
        assertFalse("INSTALLDIR" in helper)
        // The new app is looked for in the new folder before the old one, and only after msiexec has finished.
        val install = helper.indexOf("\$msiexec -ArgumentList")
        val registry = helper.indexOf("CurrentVersion\\Uninstall\\*")
        val programs = helper.indexOf("'Programs\\Inkstone\\Inkstone.exe'")
        val old = helper.indexOf("\$candidates += \$oldExe")
        assertTrue(install in 0 until registry && registry < programs && programs < old)
        assertTrue("Start-Process -FilePath \$candidate" in helper)
    }

    @Test
    fun theLauncherStartsTheHelperOutsideThisProcess() {
        val launcher = WindowsUpdateScript.launcher("C:\\Windows\\System32\\WindowsPowerShell\\v1.0\\powershell.exe", "Write-Output 1")
        assertTrue("Win32_Process" in launcher)
        assertTrue("ShowWindow = [uint16]0" in launcher)
        assertTrue("-EncodedCommand ${WindowsUpdateScript.encode("Write-Output 1")}" in launcher)
        assertTrue(launcher.trimEnd().endsWith("exit 0"))
    }

    @Test
    fun anEncodedCommandIsUtf16Base64() {
        val encoded = WindowsUpdateScript.encode("Start-Sleep 1")
        assertEquals("Start-Sleep 1", String(Base64.getDecoder().decode(encoded), Charsets.UTF_16LE))
    }
}

class MacUpdateScriptTest {
    @Test
    fun theSwapScriptIsValidShell() {
        val sh = Paths.get("/bin/sh")
        if (!Files.isExecutable(sh)) return
        val script = Files.createTempFile("inkstone-swap", ".sh")
        try {
            Files.writeString(script, MacUpdateScript.SCRIPT)
            val check = ProcessBuilder(sh.toString(), "-n", script.toString()).redirectErrorStream(true).start()
            assertTrue(check.waitFor(10, TimeUnit.SECONDS))
            assertEquals(0, check.exitValue(), check.inputStream.readAllBytes().decodeToString())
        } finally {
            Files.deleteIfExists(script)
        }
    }

    @Test
    fun theSwapChecksTheSignatureAndOnlyUnquarantinesTheNewApp() {
        val script = MacUpdateScript.SCRIPT
        assertTrue("hdiutil attach -nobrowse -readonly" in script)
        assertTrue("codesign --verify --deep --strict" in script)
        assertTrue("xattr -dr com.apple.quarantine \"\$STAGE\"" in script)
        assertFalse("xattr -dr com.apple.quarantine \"\$APP\"" in script)
        assertTrue("/usr/bin/ditto" in script)
    }

    @Test
    fun aBundleInAReadOnlyPlaceFallsBackToTheDiskImage() {
        assertFalse(MacHandOff.canReplace(Paths.get("/System/Applications/Calculator.app")))
        assertFalse(MacHandOff.canReplace(Paths.get("/nowhere/Inkstone.app")))
    }
}
