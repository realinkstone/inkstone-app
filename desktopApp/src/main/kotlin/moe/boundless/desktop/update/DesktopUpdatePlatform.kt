package moe.boundless.desktop.update

import app.inkstone.ui.app.update.InstallStart
import app.inkstone.ui.app.update.UpdateAction
import app.inkstone.ui.app.update.UpdateFiles
import app.inkstone.ui.app.update.UpdatePlatform
import app.inkstone.ui.app.update.UpdateProblem
import app.inkstone.ui.app.update.UpdateTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.boundless.core.model.updates.UpdateAsset
import moe.boundless.core.model.updates.UpdateInfo
import moe.boundless.desktop.platform.DesktopHttp
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Duration
import java.util.HexFormat

/** The SHA-256 of a file, read in pieces so a large installer never sits in memory. */
internal object Sha256 {
    private const val BUFFER_BYTES = 64 * 1024

    fun of(file: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(file).use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return HexFormat.of().formatHex(digest.digest())
    }

    /** Whether [file] has the checksum [expected]. A missing or unreadable file does not. */
    fun matches(
        file: Path,
        expected: String,
    ): Boolean = Files.isRegularFile(file) && runCatching { UpdateFiles.matches(of(file), expected) }.getOrDefault(false)
}

/**
 * Downloads the release file for this computer into [directory], checks it against the release's SHA256SUMS.txt on the way, and
 * hands it to [handOff] when the person presses the button.
 */
internal class DesktopUpdatePlatform(
    private val directory: Path,
    private val target: UpdateTarget,
    private val handOff: UpdateHandOff,
    private val userAgent: String,
    private val client: HttpClient = DesktopHttp.client(),
    // GitHub only; a test serves a release from this machine.
    private val trusted: (String) -> Boolean = UpdateFiles::isTrustedUrl,
) : UpdatePlatform {
    override val action: UpdateAction get() = handOff.action

    override fun pick(update: UpdateInfo): UpdateAsset? = UpdateFiles.pick(update.assets, target)

    override suspend fun readText(url: String): String =
        withContext(Dispatchers.IO) {
            if (!trusted(url)) throw IOException("not a GitHub address")
            val response = client.send(request(url), HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() != HTTP_OK) throw IOException("HTTP ${response.statusCode()}")
            response.body()
        }

    override suspend fun download(
        asset: UpdateAsset,
        sha256: String,
        onProgress: (Float?) -> Unit,
    ): String =
        withContext(Dispatchers.IO) {
            if (!trusted(asset.url)) throw IOException("not a GitHub address")
            Files.createDirectories(directory)
            val target = directory.resolve(fileName(asset.name))
            // A file verified on an earlier run (the person chose Later and restarted) is kept.
            if (Sha256.matches(target, sha256)) return@withContext target.toString()
            val part = directory.resolve(target.fileName.toString() + ".part")
            val actual =
                try {
                    fetch(asset, part, onProgress)
                } catch (e: IOException) {
                    Files.deleteIfExists(part)
                    throw e
                }
            if (!UpdateFiles.matches(actual, sha256)) {
                Files.deleteIfExists(part)
                throw UpdateProblem("The download did not match its checksum and was deleted. Inkstone tries again later.")
            }
            try {
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING)
            }
            target.toString()
        }

    override suspend fun install(file: String): InstallStart =
        withContext(Dispatchers.IO) {
            val path = Path.of(file)
            if (!Files.isRegularFile(path)) InstallStart.Missing else handOff.start(path)
        }

    override fun clean(keep: String?) {
        if (!Files.isDirectory(directory)) return
        val kept = keep?.let { Path.of(it).toAbsolutePath().normalize() }
        runCatching {
            Files.list(directory).use { files ->
                files
                    .filter { it.toAbsolutePath().normalize() != kept && Files.isRegularFile(it) }
                    .forEach { runCatching { Files.delete(it) } }
            }
        }
    }

    // Streams to disk and hashes on the way. Returns the SHA-256 of what arrived.
    private fun fetch(
        asset: UpdateAsset,
        part: Path,
        onProgress: (Float?) -> Unit,
    ): String {
        val response = client.send(request(asset.url), HttpResponse.BodyHandlers.ofInputStream())
        if (response.statusCode() != HTTP_OK) {
            response.body().close()
            throw IOException("HTTP ${response.statusCode()}")
        }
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

    private fun request(url: String): HttpRequest =
        HttpRequest
            .newBuilder(URI.create(url))
            .timeout(Duration.ofMinutes(REQUEST_MINUTES))
            .header("User-Agent", userAgent)
            .GET()
            .build()

    companion object {
        private const val HTTP_OK = 200
        private const val BUFFER_BYTES = 64 * 1024
        private const val REQUEST_MINUTES = 15L

        /** The file name of an asset without any folder in front of it, so a name can never point outside the update folder. */
        fun fileName(name: String): String {
            val bare = name.substringAfterLast('/').substringAfterLast('\\').trim()
            require(bare.isNotEmpty() && !bare.startsWith(".")) { "not a file name: $name" }
            return bare
        }
    }
}
