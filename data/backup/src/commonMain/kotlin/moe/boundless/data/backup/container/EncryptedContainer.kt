package moe.boundless.data.backup.container

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.buffer
import okio.use
import kotlin.coroutines.cancellation.CancellationException

/**
 * The encrypted container around a [BackupCipher]: the marker and size checks that need no key, the one failure message,
 * and the retry with an NFC normalized password (backup design question 4). The cipher blocks, so the caller runs this on
 * its IO dispatcher.
 */
internal class EncryptedContainer(
    private val cipher: BackupCipher,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val maxBytes: Long = ContainerLimits.MAX_CONTAINER_BYTES,
) {
    /** Encrypts the gzip file [plain] into [target]. Refuses an empty password and a payload too big to open again. */
    fun seal(
        plain: Path,
        target: Path,
        password: String,
    ): Outcome<Unit> {
        if (password.isEmpty()) return Outcome.Failure(AppError.InvalidInput(ContainerErrors.NO_PASSWORD))
        val size = sizeOf(plain) ?: return Outcome.Failure(AppError.NotFound(ContainerErrors.UNREADABLE))
        if (size > maxBytes - EncryptedLayout.OVERHEAD_BYTES) {
            return Outcome.Failure(AppError.InvalidInput(ContainerErrors.TOO_LARGE_TO_ENCRYPT))
        }
        val sealed =
            try {
                cipher.seal(plain, target, password)
            } catch (e: CancellationException) {
                discard(target)
                throw e
            } catch (e: Exception) {
                Outcome.Failure(AppError.Storage(ContainerErrors.UNWRITABLE))
            }
        if (sealed is Outcome.Failure) discard(target)
        return sealed
    }

    /**
     * Decrypts [file] into [target]. Every failure, a wrong password, a damaged or short file, a missing marker or a file
     * past the cap, is the one [ContainerErrors.WRONG_PASSWORD] message, and none leaves a [target]. A password that is not
     * already in NFC is tried as typed first and then once more normalized.
     */
    fun open(
        file: Path,
        target: Path,
        password: String,
    ): Outcome<Unit> {
        if (!plausible(file)) return refused()
        if (attempt(file, target, password)) return Outcome.Success(Unit)
        val composed = composed(password)
        if (composed != password && attempt(file, target, composed)) return Outcome.Success(Unit)
        return refused()
    }

    private fun attempt(
        file: Path,
        target: Path,
        password: String,
    ): Boolean {
        val opened =
            try {
                cipher.open(file, target, password)
            } catch (e: CancellationException) {
                discard(target)
                throw e
            } catch (e: Exception) {
                Outcome.Failure(AppError.InvalidInput(ContainerErrors.WRONG_PASSWORD))
            }
        if (opened is Outcome.Failure) discard(target)
        return opened is Outcome.Success
    }

    // The cipher is the platform's, so a failure of its normalizer must not fail the open.
    private fun composed(password: String): String =
        try {
            cipher.nfc(password)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            password
        }

    // The marker, the minimum length and the cap all come from the file alone, so a wrong kind of file costs no derivation.
    private fun plausible(file: Path): Boolean =
        try {
            val size = sizeOf(file)
            size != null &&
                size in EncryptedLayout.MIN_BYTES..maxBytes &&
                fileSystem.source(file).buffer().use { ContainerSniffer.sniff(it) == ContainerKind.Encrypted }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            false
        }

    private fun sizeOf(file: Path): Long? =
        try {
            fileSystem.metadataOrNull(file)?.takeIf { it.isRegularFile }?.size
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            null
        }

    private fun refused(): Outcome<Unit> = Outcome.Failure(AppError.InvalidInput(ContainerErrors.WRONG_PASSWORD))

    private fun discard(target: Path) {
        try {
            fileSystem.delete(target, mustExist = false)
        } catch (ignored: IOException) {
            // A leftover temp file is swept by the caller; there is nothing more to do here.
        }
    }
}
