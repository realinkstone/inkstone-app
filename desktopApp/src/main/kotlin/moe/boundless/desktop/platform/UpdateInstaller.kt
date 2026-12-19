package moe.boundless.desktop.platform

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Duration
import java.util.HexFormat

/** One file attached to a release. */
internal data class ReleaseAsset(
    val name: String,
    val url: String,
    val size: Long,
)

/** The installer of a release and the file with the checksums that vouch for it. */
internal data class ReleaseInstaller(
    val installer: ReleaseAsset,
    val sums: ReleaseAsset?,
)

/** How preparing an update ended. */
internal sealed interface InstallerOutcome {
    /** The installer is on disk and its SHA-256 matches the one the release published. */
    data class Ready(
        val file: Path,
    ) : InstallerOutcome

    /** The release has no installer for Windows. */
    data object NoInstaller : InstallerOutcome

    /** The release does not publish a checksum for its installer, so nothing is run. */
    data object NoChecksum : InstallerOutcome

    /** The download is not the file the release published. It was deleted. */
    data object Mismatch : InstallerOutcome

    /** The network or the disk failed. */
    data object Failed : InstallerOutcome
}

/**
 * Downloads the installer of the newest release into [directory] and checks it against `SHA256SUMS.txt` of that release before it
 * may be run. A file that does not match, or a release without a checksum, is never offered: the update only ever runs a file the
 * project published. The release API address is a parameter so a test can serve a release from this machine.
 */
internal class UpdateInstaller(
    private val directory: Path,
    private val userAgent: String,
    private val releaseApi: String = LATEST_RELEASE_API,
    private val client: HttpClient = DesktopHttp.client(),
) : InstallerSource {
    /** Fetches and verifies the installer. [onProgress] gets 0 to 1 while the file arrives, or null when its size is unknown. */
    override suspend fun prepare(onProgress: (Float?) -> Unit): InstallerOutcome =
        withContext(Dispatchers.IO) {
            try {
                val release = ReleaseInstallers.pick(getText(releaseApi)) ?: return@withContext InstallerOutcome.NoInstaller
                val sumsAsset = release.sums ?: return@withContext InstallerOutcome.NoChecksum
                val expected =
                    ReleaseInstallers.parseSums(getText(sumsAsset.url))[release.installer.name]
                        ?: return@withContext InstallerOutcome.NoChecksum
                Files.createDirectories(directory)
                val target = directory.resolve(release.installer.name)
                val part = directory.resolve(release.installer.name + ".part")
                val actual = download(release.installer, part, onProgress)
                if (!actual.equals(expected, ignoreCase = true)) {
                    Files.deleteIfExists(part)
                    return@withContext InstallerOutcome.Mismatch
                }
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING)
                InstallerOutcome.Ready(target)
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
        check(ReleaseInstallers.isTrustedAddress(url, releaseApi)) { "an address outside the release host: $url" }
        val response = client.send(request(url, ACCEPT_JSON), HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != HTTP_OK) throw IOException("HTTP ${response.statusCode()}")
        return response.body()
    }

    // Streams to disk and hashes on the way, so a large installer never sits in memory.
    private fun download(
        asset: ReleaseAsset,
        part: Path,
        onProgress: (Float?) -> Unit,
    ): String {
        check(ReleaseInstallers.isTrustedAddress(asset.url, releaseApi)) { "an address outside the release host: ${asset.url}" }
        val response = client.send(request(asset.url, ACCEPT_BINARY), HttpResponse.BodyHandlers.ofInputStream())
        if (response.statusCode() != HTTP_OK) throw IOException("HTTP ${response.statusCode()}")
        val digest = MessageDigest.getInstance("SHA-256")
        val total = asset.size.takeIf { it > 0 } ?: response.headers().firstValueAsLong("Content-Length").orElse(0L)
        var done = 0L
        response.body().use { input ->
            Files.newOutputStream(part).use { output ->
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                    output.write(buffer, 0, read)
                    done += read
                    onProgress(if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null)
                }
            }
        }
        return HexFormat.of().formatHex(digest.digest())
    }

    private fun request(
        url: String,
        accept: String,
    ): HttpRequest =
        HttpRequest
            .newBuilder(URI.create(url))
            .timeout(Duration.ofMinutes(REQUEST_MINUTES))
            .header("Accept", accept)
            .header("User-Agent", userAgent)
            .GET()
            .build()

    companion object {
        const val LATEST_RELEASE_API = "https://api.github.com/repos/realinkstone/inkstone-app/releases/latest"
        private const val ACCEPT_JSON = "application/vnd.github+json"
        private const val ACCEPT_BINARY = "application/octet-stream"
        private const val HTTP_OK = 200
        private const val BUFFER_BYTES = 64 * 1024
        private const val REQUEST_MINUTES = 10L
    }
}

/** Reading a release: which file is the installer and which checksum belongs to it. No network, so it is tested alone. */
internal object ReleaseInstallers {
    private const val SUMS_NAME = "SHA256SUMS.txt"
    private const val SHA256_HEX_LENGTH = 64
    private val trustedHosts = setOf("github.com", "githubusercontent.com")
    private val sumsLine = Regex("^([0-9a-fA-F]{$SHA256_HEX_LENGTH})\\s+\\*?(.+)$")

    /** The installer asset of the release JSON [json]: the MSI when there is one, else a setup program. Null without either. */
    fun pick(json: String): ReleaseInstaller? {
        val release = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull() ?: return null
        val assets = (release["assets"] as? JsonArray)?.mapNotNull { assetOf(it as? JsonObject) }.orEmpty()
        val installer =
            assets.firstOrNull { it.name.endsWith(".msi", ignoreCase = true) }
                ?: assets.firstOrNull { it.name.endsWith(".exe", ignoreCase = true) }
                ?: return null
        return ReleaseInstaller(installer, assets.firstOrNull { it.name.equals(SUMS_NAME, ignoreCase = true) })
    }

    /** The files attached to each release in [json], which is one release or a list of them (newest first). */
    fun releasesOf(json: String): List<List<ReleaseAsset>> {
        val root = runCatching { Json.parseToJsonElement(json) }.getOrNull() ?: return emptyList()
        val releases =
            when (root) {
                is JsonArray -> root.mapNotNull { it as? JsonObject }
                is JsonObject -> listOf(root)
                else -> emptyList()
            }
        return releases.map { release -> (release["assets"] as? JsonArray)?.mapNotNull { assetOf(it as? JsonObject) }.orEmpty() }
    }

    /** The checksums of a `sha256sum` file, by file name. The `*` of binary mode and a folder in front of the name are dropped. */
    fun parseSums(text: String): Map<String, String> =
        buildMap {
            for (line in text.lineSequence()) {
                val match = sumsLine.matchEntire(line.trim()) ?: continue
                put(
                    match.groupValues[2]
                        .trim()
                        .substringAfterLast('/')
                        .substringAfterLast('\\'),
                    match.groupValues[1].lowercase(),
                )
            }
        }

    /** Whether [url] is a secure address on the host of the release API or on GitHub's download hosts. */
    fun isTrustedAddress(
        url: String,
        releaseApi: String,
    ): Boolean {
        val target = runCatching { URI(url) }.getOrNull() ?: return false
        val host = target.host?.lowercase() ?: return false
        val api = runCatching { URI(releaseApi) }.getOrNull()
        val sameAsApi = api != null && api.host.equals(host, ignoreCase = true) && api.scheme == target.scheme
        val onGithub = target.scheme == "https" && trustedHosts.any { host == it || host.endsWith(".$it") }
        return sameAsApi || onGithub
    }

    private fun assetOf(asset: JsonObject?): ReleaseAsset? {
        asset ?: return null
        val name = (asset["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        val url = (asset["browser_download_url"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        val size = (asset["size"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L
        return ReleaseAsset(name, url, size)
    }
}

/** Starts a downloaded installer. */
internal object InstallerLauncher {
    /**
     * The command that runs [file]: an MSI through `msiexec`, a setup program through `cmd start`, which goes by the shell so a
     * setup that needs elevation raises the UAC prompt (a direct start fails with error 740). The empty argument is the window title.
     */
    fun commandFor(file: Path): List<String> =
        if (file.fileName.toString().endsWith(".msi", ignoreCase = true)) {
            listOf("msiexec.exe", "/i", file.toString())
        } else {
            listOf("cmd.exe", "/c", "start", "", file.toString())
        }

    /**
     * Runs [file] the way the host runs it. False when it could not start. On a Mac the file is the staged app, which a script puts in
     * place of the running one once this process has ended, or the disk image, which opens in Finder.
     */
    fun run(file: Path): Boolean =
        when {
            HostOs.current != HostOs.MacOs -> runCatching { ProcessBuilder(commandFor(file)).start() }.isSuccess
            file.fileName.toString().endsWith(".app") -> MacAppSwap.launch(file)
            else -> MacAppSwap.openDiskImage(file)
        }
}
