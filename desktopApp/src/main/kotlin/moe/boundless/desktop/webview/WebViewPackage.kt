package moe.boundless.desktop.webview

import moe.boundless.desktop.app.DesktopBuild
import moe.boundless.desktop.platform.DesktopHttp
import moe.boundless.desktop.platform.ReleaseAsset
import moe.boundless.desktop.platform.ReleaseInstallers
import moe.boundless.desktop.platform.UpdateInstaller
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
import java.util.zip.ZipInputStream

/**
 * The optional browser component. Boundless drives the Microsoft Edge or Google Chrome that the PC already has, so nothing is carried
 * for it. A PC with neither (a Windows N image, a stripped one) gets a Chromium of the app's own, downloaded the first time a page is
 * wanted from the release it belongs to as `boundless-webview-<version>-windows-x64.zip`, checked against the release's
 * `SHA256SUMS.txt` and unpacked under the data folder. The installer never carries it.
 */
internal object WebViewPackage {
    /** The Chromium the component carries, written into `build-info.properties` from the one the build packs. */
    val CHROMIUM: String = DesktopBuild.WEBVIEW

    /** Its major version, such as 152. */
    val CHROMIUM_MAJOR: Int = CHROMIUM.substringBefore('.').toIntOrNull() ?: 0

    /** The size of the download in megabytes, for the line that tells the reader what is coming. */
    const val APPROXIMATE_MEGABYTES = 158

    const val SUMS_NAME = "SHA256SUMS.txt"

    fun assetName(chromium: String = CHROMIUM): String = "boundless-webview-$chromium-windows-x64.zip"
}

/** How fetching the component ended. */
internal sealed interface WebViewOutcome {
    /** The component is unpacked and complete. */
    class Ready(
        val bundle: BrowserBundle,
    ) : WebViewOutcome

    /** No release carries the package, or it carries no checksum for it. Nothing was run. */
    data object NotPublished : WebViewOutcome

    /** The download is not the file the release published. It was deleted. */
    data object Mismatch : WebViewOutcome

    /** The network or the disk failed. */
    class Failed(
        val reason: String,
    ) : WebViewOutcome
}

/**
 * Fetches the component into [folder]. The release API address is a parameter so a test can serve a release from this machine. The
 * addresses it follows must lie on the release host or on GitHub's download hosts, and a file whose SHA-256 is not the published
 * one is deleted before anything is unpacked.
 */
internal class WebViewDownload(
    private val folder: Path,
    private val userAgent: String,
    private val releaseApi: String = UpdateInstaller.LATEST_RELEASE_API,
    private val client: HttpClient = DesktopHttp.client(),
    private val assetName: String = WebViewPackage.assetName(),
) {
    /** Where the unpacked component lives: the folder [BrowserBundle.open] reads. */
    val bundleFolder: Path = folder.resolve(BrowserBundle.COMPONENT_FOLDER)

    /** Downloads, checks and unpacks the component. Blocks: call it from a thread of its own. [onProgress] gets 0 to 1, or null. */
    fun fetch(onProgress: (Float?) -> Unit): WebViewOutcome {
        try {
            val release = findRelease() ?: return WebViewOutcome.NotPublished
            val (asset, sums) = release
            val expected = ReleaseInstallers.parseSums(getText(sums.url))[asset.name] ?: return WebViewOutcome.NotPublished
            Files.createDirectories(folder)
            val part = folder.resolve(asset.name + ".part")
            val actual = download(asset, part, onProgress)
            if (!actual.equals(expected, ignoreCase = true)) {
                Files.deleteIfExists(part)
                return WebViewOutcome.Mismatch
            }
            val bundle = unpack(part)
            Files.deleteIfExists(part)
            return WebViewOutcome.Ready(bundle)
        } catch (e: IOException) {
            return WebViewOutcome.Failed(e.message ?: "the download failed")
        } catch (e: InterruptedException) {
            return WebViewOutcome.Failed("the download was interrupted")
        } catch (e: IllegalStateException) {
            return WebViewOutcome.Failed(e.message ?: "the download was refused")
        }
    }

    // The newest release is tried first; one that predates the package is skipped for an older one that carries it.
    private fun findRelease(): Pair<ReleaseAsset, ReleaseAsset>? {
        val sources = listOf(releaseApi, releaseApi.removeSuffix("/latest") + "?per_page=$RELEASES_TO_TRY")
        for (source in sources) {
            for (assets in ReleaseInstallers.releasesOf(getText(source))) {
                val asset = assets.firstOrNull { it.name == assetName } ?: continue
                val sums = assets.firstOrNull { it.name.equals(WebViewPackage.SUMS_NAME, ignoreCase = true) } ?: continue
                return asset to sums
            }
        }
        return null
    }

    private fun getText(url: String): String {
        check(ReleaseInstallers.isTrustedAddress(url, releaseApi)) { "an address outside the release host: $url" }
        val response = client.send(request(url, ACCEPT_JSON), HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != HTTP_OK) throw IOException("HTTP ${response.statusCode()}")
        return response.body()
    }

    // Streams to disk and hashes on the way, so the package never sits in memory.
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

    /** Unpacks [archive] beside the old component and swaps it in, so a failed unpack never leaves half a browser behind. */
    private fun unpack(archive: Path): BrowserBundle {
        val fresh = folder.resolve(BrowserBundle.COMPONENT_FOLDER + ".new")
        BrowserProcess.deleteTree(fresh)
        Files.createDirectories(fresh)
        try {
            Unzip.into(archive, fresh)
            val bundle = BrowserBundle.open(fresh) ?: throw IOException("the package is not a browser component")
            BrowserProcess.deleteTree(bundleFolder)
            Files.move(fresh, bundleFolder, StandardCopyOption.REPLACE_EXISTING)
            return BrowserBundle.open(bundleFolder) ?: bundle
        } catch (e: IOException) {
            BrowserProcess.deleteTree(fresh)
            throw e
        }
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

    private companion object {
        const val RELEASES_TO_TRY = 20
        const val ACCEPT_JSON = "application/vnd.github+json"
        const val ACCEPT_BINARY = "application/octet-stream"
        const val HTTP_OK = 200
        const val BUFFER_BYTES = 64 * 1024
        const val REQUEST_MINUTES = 15L
    }
}

/** Unpacking a zip that came from the network: no entry may land outside the folder it is unpacked into. */
internal object Unzip {
    fun into(
        archive: Path,
        target: Path,
    ) {
        val root = target.toAbsolutePath().normalize()
        ZipInputStream(Files.newInputStream(archive)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val destination = root.resolve(entry.name.replace('\\', '/')).normalize()
                if (!destination.startsWith(root)) throw IOException("the package names a file outside its folder: ${entry.name}")
                if (entry.isDirectory) {
                    Files.createDirectories(destination)
                } else {
                    Files.createDirectories(destination.parent)
                    Files.copy(zip, destination, StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
    }
}
