package moe.boundless.desktop.platform

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MacUpdateTest {
    private val directory: Path = Files.createTempDirectory("boundless-mac-update")
    private val dmg = ByteArray(200_000) { (it % 247).toByte() }
    private val keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    private val publicKey =
        Base64.getEncoder().encodeToString(
            keys.public.encoded
                .takeLast(32)
                .toByteArray(),
        )
    private var server: HttpServer? = null

    @AfterTest
    fun stop() {
        server?.stop(0)
        directory.toFile().deleteRecursively()
    }

    private fun sign(bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(
            Signature
                .getInstance("Ed25519")
                .apply {
                    initSign(keys.private)
                    update(bytes)
                }.sign(),
        )

    private fun item(
        build: String,
        url: String,
        signature: String?,
        minimum: String = "14.0",
    ) = """<item><title>Version 4.0.0</title><sparkle:version>$build</sparkle:version>
        <sparkle:shortVersionString>4.0.0</sparkle:shortVersionString><sparkle:minimumSystemVersion>$minimum</sparkle:minimumSystemVersion>
        <sparkle:hardwareRequirements>arm64</sparkle:hardwareRequirements>
        <enclosure url="$url" ${if (signature != null) "sparkle:edSignature=\"$signature\"" else ""} length="${dmg.size}" type="application/octet-stream"/></item>"""

    private fun feed(vararg items: String) =
        """<?xml version="1.0" encoding="utf-8"?><rss version="2.0" xmlns:sparkle="http://www.andymatuschak.org/xml-namespaces/sparkle">
        <channel><title>Boundless</title>${items.joinToString("")}</channel></rss>"""

    // The appcast and the disk image served from this machine. [served] is what the download really sends.
    private fun serve(
        build: String = "188",
        signature: String? = sign(dmg),
        served: ByteArray = dmg,
    ): String {
        val http = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server = http
        val base = "http://127.0.0.1:${http.address.port}"
        http.createContext("/appcast.xml") { exchange ->
            val body = feed(item("187", "$base/old.dmg", "x"), item(build, "$base/Boundless-4.0.0.dmg", signature)).toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        http.createContext("/Boundless-4.0.0.dmg") { exchange ->
            exchange.sendResponseHeaders(200, served.size.toLong())
            exchange.responseBody.use { it.write(served) }
        }
        http.start()
        return "$base/appcast.xml"
    }

    private fun installer(
        feed: String,
        current: String = "187",
        stage: (Path, Path) -> Path? = { _, _ -> null },
    ) = MacUpdateInstaller(
        directory = directory,
        userAgent = "BoundlessReader/test",
        currentBuild = current,
        bundle = directory.resolve("Boundless.app"),
        feed = feed,
        publicKey = publicKey,
        osVersion = "15.1",
        arch = "aarch64",
        stage = stage,
    )

    @Test
    fun `a newer build whose signature holds is downloaded and offered`() {
        val progress = mutableListOf<Float?>()

        val outcome = runBlocking { installer(serve()).prepare { progress += it } }

        val ready = assertNotNull(outcome as? InstallerOutcome.Ready)
        assertEquals("Boundless-4.0.0.dmg", ready.file.fileName.toString())
        assertEquals(dmg.size.toLong(), Files.size(ready.file))
        assertEquals(1f, progress.last())
    }

    @Test
    fun `the staged app is what is offered when staging works`() {
        val staged = directory.resolve("staged/Boundless.app")

        val outcome = runBlocking { installer(serve(), stage = { _, _ -> staged }).prepare() }

        assertEquals(InstallerOutcome.Ready(staged), outcome)
    }

    @Test
    fun `a download that is not the signed file is deleted and never offered`() {
        val outcome = runBlocking { installer(serve(served = dmg.copyOf().also { it[10] = 99 })).prepare() }

        assertEquals(InstallerOutcome.Mismatch, outcome)
        assertFalse(Files.exists(directory.resolve("Boundless-4.0.0.dmg")))
        assertFalse(Files.exists(directory.resolve("Boundless-4.0.0.dmg.part")))
    }

    @Test
    fun `a build signed with another key is refused`() {
        val other = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        val forged =
            Base64.getEncoder().encodeToString(
                Signature
                    .getInstance("Ed25519")
                    .apply {
                        initSign(other.private)
                        update(dmg)
                    }.sign(),
            )

        assertEquals(InstallerOutcome.Mismatch, runBlocking { installer(serve(signature = forged)).prepare() })
    }

    @Test
    fun `a build without a signature is not downloaded`() {
        assertEquals(InstallerOutcome.NoChecksum, runBlocking { installer(serve(signature = null)).prepare() })
        assertFalse(Files.exists(directory.resolve("Boundless-4.0.0.dmg.part")))
    }

    @Test
    fun `nothing is offered when the app is on the newest build`() {
        assertEquals(InstallerOutcome.NoInstaller, runBlocking { installer(serve(), current = "188").prepare() })
    }

    @Test
    fun `the feed of the SwiftUI app reads`() {
        val xml =
            feed(
                item("187", "https://github.com/BoundlessReader/BoundlessReader/releases/download/v3.7.0/b.dmg", "sig"),
                item("186", "https://github.com/x/old.dmg", "sig2"),
            )

        val items = Appcast.items(xml)

        assertEquals(listOf("187", "186"), items.map { it.build })
        assertEquals("4.0.0", items.first().version)
        assertEquals("sig", items.first().signature)
        assertTrue(items.first().arm64Only)
        assertEquals("14.0", items.first().minimumSystem)
        assertTrue(Appcast.items("not a feed").isEmpty())
        assertTrue(Appcast.items("<!DOCTYPE x [<!ENTITY a \"b\">]><rss/>").isEmpty())
    }

    @Test
    fun `the newest build is picked only when it is newer and this Mac can run it`() {
        val items = Appcast.items(feed(item("188", "https://github.com/a", "s"), item("187", "https://github.com/b", "s")))

        assertEquals("188", Appcast.newest(items, "187", "15.1", "aarch64")?.build)
        assertNull(Appcast.newest(items, "188", "15.1", "aarch64"))
        assertNull(Appcast.newest(items, "187", "13.6", "aarch64"))
        assertNull(Appcast.newest(items, "187", "15.1", "x86_64"))
        assertTrue(Appcast.compareVersions("4.0.10", "4.0.9") > 0)
        assertEquals(0, Appcast.compareVersions("4", "4.0"))
    }

    @Test
    fun `a signature has to be whole to count`() {
        val file = directory.resolve("f.bin").also { Files.write(it, dmg) }

        assertTrue(EdSignature.verify(file, sign(dmg), publicKey))
        assertFalse(EdSignature.verify(file, sign(dmg.copyOf(10)), publicKey))
        assertFalse(EdSignature.verify(file, "not base64!", publicKey))
        assertFalse(EdSignature.verify(file, Base64.getEncoder().encodeToString(ByteArray(10)), publicKey))
        assertFalse(EdSignature.verify(file, sign(dmg), "AAAA"))
    }

    @Test
    fun `the swap script puts the new app in place of the old and opens it`() {
        if (HostOs.current == HostOs.Windows) return
        val old = directory.resolve("Applications/Boundless.app").also { Files.createDirectories(it) }
        Files.writeString(old.resolve("v"), "old")
        val staged = directory.resolve("Applications/.Boundless-update/Boundless.app").also { Files.createDirectories(it) }
        Files.writeString(staged.resolve("v"), "new")
        val script = directory.resolve("swap.sh").also { Files.writeString(it, MacAppSwap.SCRIPT) }
        val opened = directory.resolve("opened.txt")
        val opener =
            directory.resolve("open.sh").also {
                Files.writeString(it, "#!/bin/sh\necho \"$1\" > '$opened'\n")
                it.toFile().setExecutable(true)
            }
        val gone = ProcessBuilder("/usr/bin/true").start().also { it.waitFor() }.pid()

        val code =
            ProcessBuilder(
                "/bin/sh",
                script.toString(),
                gone.toString(),
                old.toString(),
                staged.toString(),
                opener.toString(),
            ).start().waitFor()

        assertEquals(0, code)
        assertEquals("new", Files.readString(old.resolve("v")))
        assertFalse(Files.exists(directory.resolve("Applications/Boundless.app.previous")))
        assertFalse(Files.exists(staged.parent))
        assertEquals(old.toString(), Files.readString(opened).trim())
    }

    @Test
    fun `the swap script puts the old app back when the new one cannot move in`() {
        if (HostOs.current == HostOs.Windows) return
        val old = directory.resolve("Applications/Boundless.app").also { Files.createDirectories(it) }
        Files.writeString(old.resolve("v"), "old")
        val script = directory.resolve("swap.sh").also { Files.writeString(it, MacAppSwap.SCRIPT) }
        val gone = ProcessBuilder("/usr/bin/true").start().also { it.waitFor() }.pid()

        ProcessBuilder(
            "/bin/sh",
            script.toString(),
            gone.toString(),
            old.toString(),
            directory.resolve("missing.app").toString(),
            "/usr/bin/true",
        ).start()
            .waitFor()

        assertEquals("old", Files.readString(old.resolve("v")))
        assertFalse(Files.exists(directory.resolve("Applications/Boundless.app.previous")))
    }

    @Test
    fun `the running app is found from the launcher path and a development run has none`() {
        val app = directory.resolve("Boundless.app").also { Files.createDirectories(it.resolve("Contents/MacOS")) }
        val properties =
            java.util.Properties().apply {
                setProperty(
                    "jpackage.app-path",
                    app.resolve("Contents/MacOS/Boundless").toString(),
                )
            }

        assertEquals(app, MacAppSwap.currentBundle(properties))
        assertNull(MacAppSwap.currentBundle(java.util.Properties()))
    }
}
