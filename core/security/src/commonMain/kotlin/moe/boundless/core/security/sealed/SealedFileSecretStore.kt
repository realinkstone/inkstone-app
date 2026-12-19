package moe.boundless.core.security.sealed

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DefaultDispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.flatMap
import moe.boundless.core.common.map
import moe.boundless.core.security.SecretStore
import okio.FileSystem
import okio.IOException
import okio.Path
import kotlin.coroutines.cancellation.CancellationException

/**
 * A [SecretStore] that keeps every secret in one file, each value sealed by [sealer] with its key as associated data, so
 * a value copied under another key does not open. A change rewrites the whole file under a lock: the bytes go to a
 * temporary file beside it and a rename puts them in place, so a crash leaves the old file whole. A put that arrives
 * while a write runs waits its turn, and nothing is lost or interleaved.
 *
 * Every put rewrites every secret of every source. That is cheap because a value is small (a token, a cookie header or a
 * password) and the contract expects under 64 KB.
 *
 * A value that [sealer] cannot open (a restored backup, a reset keystore, a changed blob) reads as absent. A file that is
 * not a file of this format reads as empty and the next change replaces it.
 */
internal class SealedFileSecretStore(
    private val fileSystem: FileSystem,
    private val file: Path,
    private val sealer: Sealer,
    private val dispatcher: CoroutineDispatcher = DefaultDispatcherProvider.io,
    private val errorLog: ErrorLog = NoErrorLog,
) : SecretStore {
    private val directory: Path = requireNotNull(file.parent) { "The secrets file needs a directory." }
    private val temporary: Path = directory / "${file.name}.tmp"
    private val lock = Mutex()

    // The sealed blobs by key as of the last successful read or write. Only touched under [lock].
    private var cache: Map<String, ByteArray>? = null

    override suspend fun put(
        key: String,
        value: String,
    ): Outcome<Unit> =
        locked("save") {
            current().flatMap { entries ->
                sealer.seal(value.encodeToByteArray(), key.encodeToByteArray()).flatMap { blob ->
                    replace(entries + (key to blob))
                }
            }
        }

    override suspend fun get(key: String): Outcome<String?> {
        val blob =
            when (val found = locked("read") { current().map { it[key] } }) {
                is Outcome.Failure -> return found
                is Outcome.Success -> found.value ?: return Outcome.Success(null)
            }
        // Opening can take a Keystore round trip, so it runs outside the lock, which is held only to look the blob up.
        return guarded("read") { sealer.open(blob, key.encodeToByteArray()).map { it?.decodeToString() } }
    }

    override suspend fun remove(key: String): Outcome<Unit> =
        locked("remove") {
            current().flatMap { entries -> if (key in entries) replace(entries - key) else Outcome.Success(Unit) }
        }

    override suspend fun removeAllWithPrefix(prefix: String): Outcome<Unit> =
        locked("remove") {
            current().flatMap { entries ->
                val kept = entries.filterKeys { !it.startsWith(prefix) }
                if (kept.size == entries.size) Outcome.Success(Unit) else replace(kept)
            }
        }

    private suspend fun <T> locked(
        operation: String,
        block: () -> Outcome<T>,
    ): Outcome<T> = lock.withLock { guarded(operation, block) }

    // One non suspending block, so a cancellation cannot land between a write and the update of [cache].
    private suspend fun <T> guarded(
        operation: String,
        block: () -> Outcome<T>,
    ): Outcome<T> =
        withContext(dispatcher) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorLog.record("Secure storage could not $operation: ${e::class.simpleName}: ${e.message}", LogLevel.Warning)
                storageFailure()
            }
        }

    private fun current(): Outcome<Map<String, ByteArray>> {
        cache?.let { return Outcome.Success(it) }
        val bytes = if (fileSystem.exists(file)) fileSystem.read(file) { readByteArray() } else null
        val loaded =
            when {
                bytes == null -> {
                    emptyMap()
                }

                else -> {
                    SealedFileFormat.decode(bytes) ?: run {
                        errorLog.record("The secrets file could not be read, so it is treated as empty.", LogLevel.Warning)
                        emptyMap()
                    }
                }
            }
        cache = loaded
        return Outcome.Success(loaded)
    }

    private fun replace(next: Map<String, ByteArray>): Outcome<Unit> {
        writeAtomically(SealedFileFormat.encode(next))
        cache = next
        return Outcome.Success(Unit)
    }

    private fun writeAtomically(bytes: ByteArray) {
        try {
            fileSystem.createDirectories(directory)
            val handle = fileSystem.openReadWrite(temporary)
            try {
                handle.resize(0L)
                handle.write(0L, bytes, 0, bytes.size)
                // Forced to disk before the rename, so a power cut cannot leave a renamed file without its bytes.
                handle.flush()
            } finally {
                handle.close()
            }
            fileSystem.atomicMove(temporary, file)
        } catch (e: Exception) {
            // A leftover temporary file is harmless (the next write truncates it), but there is no reason to keep one.
            try {
                fileSystem.delete(temporary)
            } catch (ignored: IOException) {
                // Nothing more to do: the failure that matters is the one rethrown below.
            }
            throw e
        }
    }
}
