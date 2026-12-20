package app.inkstone.ios

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.headers
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import moe.boundless.core.images.ImageRequest
import moe.boundless.core.images.RequestHeaders
import moe.boundless.data.downloads.PageFetch
import moe.boundless.data.downloads.PageFetcher
import moe.boundless.data.local.folders.FolderAccess
import moe.boundless.data.local.folders.FolderBackend
import moe.boundless.data.local.folders.PathFolderAccess
import moe.boundless.data.local.folders.WatchedFolder
import moe.boundless.feature.security.DeviceAuth
import moe.boundless.feature.settings.storage.StorageProbe
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use
import platform.LocalAuthentication.LABiometryTypeFaceID
import platform.LocalAuthentication.LABiometryTypeOpticID
import platform.LocalAuthentication.LABiometryTypeTouchID
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthenticationWithBiometrics
import kotlin.coroutines.resume
import kotlin.time.Duration

/** Saves one chapter page to a file for Downloads, streamed through the engine's HTTP client. */
internal class IosPageFetcher(
    private val client: HttpClient,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : PageFetcher {
    override suspend fun fetch(
        request: ImageRequest,
        target: Path,
        timeout: Duration,
    ): PageFetch =
        try {
            client
                .prepareGet(request.url) {
                    headers { RequestHeaders.forNetwork(request).forEach { (name, value) -> append(name, value) } }
                    timeout { requestTimeoutMillis = timeout.inWholeMilliseconds }
                }.execute { response ->
                    if (!response.status.isSuccess()) {
                        PageFetch.Status(response.status.value, response.headers["Retry-After"])
                    } else {
                        val kept =
                            if (request.descramble) {
                                RequestHeaders.ofResponse(response.headers.entries().associate { it.key to it.value })
                            } else {
                                emptyMap()
                            }
                        save(response.bodyAsChannel(), target, kept)
                    }
                }
        } catch (e: CancellationException) {
            fileSystem.delete(target, mustExist = false)
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            fileSystem.delete(target, mustExist = false)
            PageFetch.Failed(e.message ?: "The connection failed.")
        }

    private suspend fun save(
        body: io.ktor.utils.io.ByteReadChannel,
        target: Path,
        headers: Map<String, String>,
    ): PageFetch {
        target.parent?.let { fileSystem.createDirectories(it) }
        var total = 0L
        val chunk = ByteArray(CHUNK)
        try {
            fileSystem.sink(target).buffer().use { out ->
                while (true) {
                    val read = body.readAvailable(chunk, 0, chunk.size)
                    if (read < 0) break
                    if (read == 0 && body.isClosedForRead) break
                    try {
                        out.write(chunk, 0, read)
                    } catch (e: IOException) {
                        fileSystem.delete(target, mustExist = false)
                        return PageFetch.NotSaved(e.message ?: "The page could not be saved.")
                    }
                    total += read
                }
            }
        } catch (e: IOException) {
            fileSystem.delete(target, mustExist = false)
            return PageFetch.Failed(e.message ?: "The page could not be saved.")
        }
        return PageFetch.Saved(total, headers)
    }

    private companion object {
        const val CHUNK = 64 * 1024
    }
}

/** The sizes Settings shows under Storage: the reading cache is the pictures and pages kept in Caches. */
internal class IosStorageProbe(
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : StorageProbe {
    override suspend fun readingCacheBytes(): Long = withContext(Dispatchers.IO) { sizeOf(IosPaths.images) + sizeOf(IosPaths.readerPages) }

    override suspend fun otherBytes(): Long = withContext(Dispatchers.IO) { sizeOf(IosPaths.scratch) }

    override suspend fun clearReadingCache() {
        withContext(Dispatchers.IO) {
            listOf(IosPaths.images, IosPaths.readerPages).forEach { folder ->
                fileSystem.listOrNull(folder)?.forEach { fileSystem.deleteRecursively(it, mustExist = false) }
            }
        }
    }

    private fun sizeOf(folder: Path): Long =
        fileSystem
            .listRecursively(folder)
            .sumOf { fileSystem.metadataOrNull(it)?.takeIf { meta -> meta.isRegularFile }?.size ?: 0L }
}

/** Library folders are plain paths inside the app's own Documents, which the Files app can fill. */
internal class IosFolderBackend(
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : FolderBackend {
    override suspend fun open(folder: WatchedFolder): FolderAccess = PathFolderAccess(fileSystem, folder.uri.toPath())

    override suspend fun forget(folder: WatchedFolder) = Unit
}

/** Face ID, Touch ID or the passcode, for App Lock. */
@OptIn(ExperimentalForeignApi::class)
internal class IosDeviceAuth : DeviceAuth {
    override suspend fun biometricName(): String {
        val context = LAContext()
        context.canEvaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, null)
        return when (context.biometryType) {
            LABiometryTypeFaceID -> "Face ID"
            LABiometryTypeTouchID -> "Touch ID"
            LABiometryTypeOpticID -> "Optic ID"
            else -> "Biometrics"
        }
    }

    override suspend fun canUseBiometric(): Boolean = LAContext().canEvaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, null)

    override suspend fun authenticate(
        reason: String,
        allowDeviceCredential: Boolean,
    ): Boolean {
        val policy = if (allowDeviceCredential) LAPolicyDeviceOwnerAuthentication else LAPolicyDeviceOwnerAuthenticationWithBiometrics
        val context = LAContext()
        return suspendCancellableCoroutine { done ->
            context.evaluatePolicy(policy, localizedReason = reason) { passed, _ -> if (done.isActive) done.resume(passed) }
            done.invokeOnCancellation { context.invalidate() }
        }
    }
}
