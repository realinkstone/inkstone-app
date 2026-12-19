package moe.boundless.desktop.platform

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.time.Duration
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.io.path.isDirectory

/** One release of the Sparkle appcast: the build Sparkle compares, the file and the signature that vouches for it. */
internal data class AppcastItem(
    val build: String,
    val version: String,
    val url: String,
    val signature: String?,
    val length: Long,
    val minimumSystem: String?,
    val arm64Only: Boolean,
)

/**
 * The Sparkle appcast the SwiftUI Mac app updated from, read by the Compose Mac app too, so the last SwiftUI release updates straight
 * into it. Reading is pure (a string in, items out) so it is tested without a network.
 */
internal object Appcast {
    const val FEED = "https://raw.githubusercontent.com/realinkstone/inkstone-app/main/appcast.xml"

    /**
     * The public EdDSA key of the appcast, base64 of the 32 key bytes. Empty until Inkstone has its own signing key: an empty key
     * verifies nothing, so no update is installed.
     */
    const val PUBLIC_KEY = ""

    private const val SPARKLE = "http://www.andymatuschak.org/xml-namespaces/sparkle"

    /** The items of the feed [xml], in the order they are listed. Text that is not a feed gives none. */
    fun items(xml: String): List<AppcastItem> =
        runCatching {
            val factory = DocumentBuilderFactory.newInstance()
            factory.isNamespaceAware = true
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            val document = factory.newDocumentBuilder().parse(xml.byteInputStream())
            val nodes = document.getElementsByTagName("item")
            (0 until nodes.length).mapNotNull { index -> itemOf(nodes.item(index) as Element) }
        }.getOrDefault(emptyList())

    private fun itemOf(item: Element): AppcastItem? {
        fun text(name: String): String? =
            item
                .getElementsByTagNameNS(SPARKLE, name)
                .item(0)
                ?.textContent
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        val enclosure = item.getElementsByTagName("enclosure").item(0) as? Element ?: return null
        val url = enclosure.getAttribute("url").takeIf { it.isNotBlank() } ?: return null
        val build = text("version") ?: enclosure.getAttributeNS(SPARKLE, "version").takeIf { it.isNotBlank() } ?: return null
        return AppcastItem(
            build = build,
            version = text("shortVersionString") ?: build,
            url = url,
            signature = enclosure.getAttributeNS(SPARKLE, "edSignature").takeIf { it.isNotBlank() },
            length = enclosure.getAttribute("length").toLongOrNull() ?: 0L,
            minimumSystem = text("minimumSystemVersion"),
            arm64Only = text("hardwareRequirements")?.contains("arm64") == true,
        )
    }

    /**
     * The newest item that is newer than [currentBuild] and that this Mac can run: its system is new enough ([osVersion]) and, when it
     * wants Apple silicon, so is the processor ([arch]). Null when the app is current.
     */
    fun newest(
        items: List<AppcastItem>,
        currentBuild: String,
        osVersion: String,
        arch: String,
    ): AppcastItem? =
        items
            .filter { compareVersions(it.build, currentBuild) > 0 }
            .filter { it.minimumSystem == null || compareVersions(osVersion, it.minimumSystem) >= 0 }
            .filter { !it.arm64Only || arch == "aarch64" || arch == "arm64" }
            .maxWithOrNull { a, b -> compareVersions(a.build, b.build) }

    /** Dotted numbers compared part by part, as Sparkle compares builds (`187` against `188`, `4.0.1` against `4.0.10`). */
    fun compareVersions(
        a: String,
        b: String,
    ): Int {
        val left = a.split('.').map { it.toLongOrNull() ?: 0L }
        val right = b.split('.').map { it.toLongOrNull() ?: 0L }
        for (index in 0 until maxOf(left.size, right.size)) {
            val order = (left.getOrElse(index) { 0L }).compareTo(right.getOrElse(index) { 0L })
            if (order != 0) return order
        }
        return 0
    }
}

/** The EdDSA (ed25519) check of a download, with the key and the signature as Sparkle publishes them in base64. */
internal object EdSignature {
    // The fixed front of an X.509 SubjectPublicKeyInfo for a raw 32 byte ed25519 key, which is how the JDK takes a public key.
    private val spkiPrefix = byteArrayOf(0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00)
    private const val KEY_BYTES = 32
    private const val SIGNATURE_BYTES = 64
    private const val BUFFER_BYTES = 64 * 1024

    /** True when [signature] (base64) is the signature of the whole of [file] under [publicKey] (base64). Anything malformed is false. */
    fun verify(
        file: Path,
        signature: String,
        publicKey: String = Appcast.PUBLIC_KEY,
    ): Boolean =
        try {
            val key = Base64.getDecoder().decode(publicKey)
            val sig = Base64.getDecoder().decode(signature)
            if (key.size != KEY_BYTES || sig.size != SIGNATURE_BYTES) {
                false
            } else {
                val verifier = Signature.getInstance("Ed25519")
                verifier.initVerify(KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(spkiPrefix + key)))
                Files.newInputStream(file).use { input ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        verifier.update(buffer, 0, read)
                    }
                }
                verifier.verify(sig)
            }
        } catch (e: GeneralSecurityException) {
            false
        } catch (e: IllegalArgumentException) {
            false
        } catch (e: IOException) {
            false
        }
}

/** Where a Sparkle download can be prepared: the current build of this app and the feed. */
internal interface InstallerSource {
    /** Fetches and verifies the update. [onProgress] gets 0 to 1 while the file arrives, or null when its size is unknown. */
    suspend fun prepare(onProgress: (Float?) -> Unit = {}): InstallerOutcome
}

/**
 * The update of the Compose Mac app: reads the Sparkle appcast, downloads the newest build when it is newer than [currentBuild],
 * checks the EdDSA signature of the file against the app's own key before anything is opened, and stages the new app beside the
 * running one so the swap needs only a rename. A file whose signature does not match is deleted and never offered.
 */
internal class MacUpdateInstaller(
    private val directory: Path,
    private val userAgent: String,
    private val currentBuild: String,
    private val bundle: Path? = MacAppSwap.currentBundle(),
    private val feed: String = Appcast.FEED,
    private val publicKey: String = Appcast.PUBLIC_KEY,
    private val osVersion: String = System.getProperty("os.version").orEmpty(),
    private val arch: String = System.getProperty("os.arch").orEmpty(),
    private val client: HttpClient = DesktopHttp.client(),
    private val stage: (Path, Path) -> Path? = MacAppSwap::stage,
) : InstallerSource {
    override suspend fun prepare(onProgress: (Float?) -> Unit): InstallerOutcome =
        withContext(Dispatchers.IO) {
            try {
                val item =
                    Appcast.newest(Appcast.items(getText(feed)), currentBuild, osVersion, arch)
                        ?: return@withContext InstallerOutcome.NoInstaller
                val signature = item.signature ?: return@withContext InstallerOutcome.NoChecksum
                check(ReleaseInstallers.isTrustedAddress(item.url, feed)) { "an address outside the release host: ${item.url}" }
                Files.createDirectories(directory)
                val name =
                    item.url
                        .substringAfterLast('/')
                        .substringBefore('?')
                        .ifEmpty { "Inkstone-${item.version}.dmg" }
                val target = directory.resolve(name)
                val part = directory.resolve("$name.part")
                download(item.url, part, item.length, onProgress)
                if (!EdSignature.verify(part, signature, publicKey)) {
                    Files.deleteIfExists(part)
                    return@withContext InstallerOutcome.Mismatch
                }
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING)
                // The staged app when the folder of the running one lets a new one in; else the disk image, which opens for a drag.
                val staged = bundle?.let { stage(target, it) }
                InstallerOutcome.Ready(staged ?: target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                InstallerOutcome.Failed
            } catch (e: InterruptedException) {
                InstallerOutcome.Failed
            } catch (e: IllegalArgumentException) {
                InstallerOutcome.Failed
            } catch (e: IllegalStateException) {
                InstallerOutcome.Failed
            }
        }

    private fun getText(url: String): String {
        val response = client.send(request(url), HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != HTTP_OK) throw IOException("HTTP ${response.statusCode()}")
        return response.body()
    }

    private fun download(
        url: String,
        part: Path,
        length: Long,
        onProgress: (Float?) -> Unit,
    ) {
        val response = client.send(request(url), HttpResponse.BodyHandlers.ofInputStream())
        if (response.statusCode() != HTTP_OK) throw IOException("HTTP ${response.statusCode()}")
        val total = length.takeIf { it > 0 } ?: response.headers().firstValueAsLong("Content-Length").orElse(0L)
        var done = 0L
        response.body().use { input ->
            Files.newOutputStream(part).use { output ->
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    done += read
                    onProgress(if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null)
                }
            }
        }
    }

    private fun request(url: String): HttpRequest =
        HttpRequest
            .newBuilder(URI.create(url))
            .timeout(Duration.ofMinutes(REQUEST_MINUTES))
            .header("User-Agent", userAgent)
            .GET()
            .build()

    private companion object {
        const val HTTP_OK = 200
        const val BUFFER_BYTES = 64 * 1024
        const val REQUEST_MINUTES = 10L
    }
}

/** Putting a new app in place of the running one: staging it from the disk image, the swap script and the fall back to Finder. */
internal object MacAppSwap {
    /** The team of the Developer ID the app is signed with. A staged app of another team is refused. */
    const val TEAM_ID = "BU8GGMBSS4"
    const val BUNDLE_ID = "moe.boundless"
    private const val STEP_MINUTES = 5L

    /** The `.app` the running JVM was started from, or null when it is not an installed app (a development run). */
    fun currentBundle(properties: java.util.Properties = System.getProperties()): Path? {
        val launcher = properties.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() } ?: return null
        val bundle =
            runCatching {
                java.nio.file.Paths
                    .get(launcher)
                    .parent
                    ?.parent
                    ?.parent
            }.getOrNull() ?: return null
        return bundle.takeIf { it.fileName?.toString()?.endsWith(".app") == true && it.isDirectory() }
    }

    /**
     * Copies the app of the disk image [dmg] next to [bundle] (same volume, so the swap is a rename) and checks it: a valid signature,
     * the Boundless team and the Boundless bundle id. Null when the folder is not writable or anything fails, which leaves the disk
     * image for the reader to open.
     */
    fun stage(
        dmg: Path,
        bundle: Path,
    ): Path? {
        val parent = bundle.parent ?: return null
        if (!Files.isWritable(parent)) return null
        val mount = Files.createTempDirectory("boundless-dmg")
        var attached = false
        val staging = parent.resolve(".Inkstone-update")
        return try {
            deleteTree(staging)
            Files.createDirectories(staging)
            attached =
                run(
                    listOf(
                        "/usr/bin/hdiutil",
                        "attach",
                        "-nobrowse",
                        "-readonly",
                        "-noverify",
                        "-mountpoint",
                        mount.toString(),
                        dmg.toString(),
                    ),
                ).ok
            if (!attached) return null
            val app =
                Files.list(mount).use { list -> list.filter { it.fileName.toString().endsWith(".app") }.findFirst().orElse(null) }
                    ?: return null
            val staged = staging.resolve(bundle.fileName.toString())
            if (!run(listOf("/usr/bin/ditto", app.toString(), staged.toString())).ok) return null
            if (isBoundlessApp(staged)) staged else null.also { deleteTree(staging) }
        } catch (e: IOException) {
            null
        } finally {
            if (attached) run(listOf("/usr/bin/hdiutil", "detach", "-quiet", "-force", mount.toString()))
            runCatching { Files.deleteIfExists(mount) }
        }
    }

    /** Whether [app] has a whole signature of the Boundless team and the Boundless bundle id. */
    fun isBoundlessApp(app: Path): Boolean {
        if (!run(listOf("/usr/bin/codesign", "--verify", "--deep", "--strict", app.toString())).ok) return false
        val details = run(listOf("/usr/bin/codesign", "-dv", "--verbose=2", app.toString()))
        return "TeamIdentifier=$TEAM_ID" in details.output && "Identifier=$BUNDLE_ID\n" in details.output + "\n"
    }

    /**
     * The shell script that waits for the process [pid] to end, then puts [staged] in the place of [old] (the old app is kept until the
     * new one is in, and put back if the move fails) and opens it with [open]. The paths are arguments, so none needs quoting here.
     */
    val SCRIPT: String =
        """
        |#!/bin/sh
        |# usage: swap.sh PID OLD NEW OPEN
        |PID="${'$'}1"; OLD="${'$'}2"; NEW="${'$'}3"; OPEN="${'$'}{4:-/usr/bin/open}"
        |n=0
        |while kill -0 "${'$'}PID" 2>/dev/null; do
        |  n=${'$'}((n + 1)); [ "${'$'}n" -gt 120 ] && exit 1
        |  sleep 0.5
        |done
        |BACK="${'$'}OLD.previous"
        |rm -rf "${'$'}BACK"
        |mv "${'$'}OLD" "${'$'}BACK" || exit 1
        |if mv "${'$'}NEW" "${'$'}OLD"; then rm -rf "${'$'}BACK"; else mv "${'$'}BACK" "${'$'}OLD"; fi
        |rmdir "${'$'}(dirname "${'$'}NEW")" 2>/dev/null
        |"${'$'}OPEN" "${'$'}OLD"
        |
        """.trimMargin()

    /** Starts the swap for the app staged at [staged] and returns true; the caller then quits so the script can go on. */
    fun launch(
        staged: Path,
        bundle: Path? = currentBundle(),
        pid: Long = ProcessHandle.current().pid(),
        open: String = "/usr/bin/open",
    ): Boolean {
        bundle ?: return false
        return runCatching {
            val script = Files.createTempFile("boundless-swap", ".sh")
            Files.writeString(script, SCRIPT)
            ProcessBuilder("/bin/sh", script.toString(), pid.toString(), bundle.toString(), staged.toString(), open)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start()
        }.isSuccess
    }

    /** The fall back: shows the disk image in Finder, where the new app is dragged over the old one. */
    fun openDiskImage(dmg: Path): Boolean = runCatching { ProcessBuilder("/usr/bin/open", dmg.toString()).start() }.isSuccess

    private class Run(
        val ok: Boolean,
        val output: String,
    )

    private fun run(command: List<String>): Run =
        runCatching {
            val process = ProcessBuilder(command).redirectErrorStream(true).start()
            val output = process.inputStream.readAllBytes().toString(Charsets.UTF_8)
            val finished = process.waitFor(STEP_MINUTES, TimeUnit.MINUTES)
            Run(finished && process.exitValue() == 0, output)
        }.getOrDefault(Run(false, ""))

    private fun deleteTree(folder: Path) {
        if (!Files.exists(folder)) return
        Files.walk(folder).use { stream -> stream.sorted(Comparator.reverseOrder()).forEach { runCatching { Files.delete(it) } } }
    }
}
