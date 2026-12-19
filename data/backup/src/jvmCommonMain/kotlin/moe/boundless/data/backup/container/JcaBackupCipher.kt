package moe.boundless.data.backup.container

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import okio.FileSystem
import okio.IOException
import okio.Path
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.text.Normalizer
import kotlin.coroutines.cancellation.CancellationException

/**
 * The [BackupCipher] of Android and the JVM, over plain JCA: `PBKDF2WithHmacSHA256` (API 26, the minimum) and
 * `AES/GCM/NoPadding`. The whole file is read into one array, which the container size cap bounds. Blocking: call it on the
 * IO dispatcher.
 */
public class JcaBackupCipher internal constructor(
    private val fileSystem: FileSystem,
    private val random: SecureRandom,
    private val maxBytes: Long,
) : BackupCipher {
    /** A cipher over the device file system with the default secure random source. */
    public constructor() : this(FileSystem.SYSTEM, SecureRandom(), ContainerLimits.MAX_CONTAINER_BYTES)

    override fun seal(
        plain: Path,
        target: Path,
        password: String,
    ): Outcome<Unit> {
        if (password.isEmpty()) return Outcome.Failure(AppError.InvalidInput(ContainerErrors.NO_PASSWORD))
        var key: ByteArray? = null
        return try {
            // The array below is the one whole file in memory, so the cap is checked before it exists.
            val size = fileSystem.metadataOrNull(plain)?.size
            if (size != null && size > maxBytes - EncryptedLayout.OVERHEAD_BYTES) {
                return Outcome.Failure(AppError.InvalidInput(ContainerErrors.TOO_LARGE_TO_ENCRYPT))
            }
            val bytes = fileSystem.read(plain) { readByteArray() }
            val salt = ByteArray(EncryptedLayout.SALT_BYTES).also(random::nextBytes)
            val nonce = ByteArray(EncryptedLayout.NONCE_BYTES).also(random::nextBytes)
            key = JcaPrimitives.containerKey(password, salt)
            val sealed = JcaPrimitives.gcmSeal(key, nonce, bytes)
            fileSystem.write(target) {
                writeByte(EncryptedLayout.MARKER)
                write(salt)
                write(nonce)
                write(sealed)
            }
            Outcome.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            discard(target)
            Outcome.Failure(AppError.Storage(ContainerErrors.UNWRITABLE))
        } catch (e: GeneralSecurityException) {
            discard(target)
            Outcome.Failure(AppError.InvalidInput(ContainerErrors.UNWRITABLE))
        } catch (e: OutOfMemoryError) {
            discard(target)
            Outcome.Failure(AppError.InvalidInput(ContainerErrors.TOO_LARGE_TO_ENCRYPT))
        } catch (e: RuntimeException) {
            discard(target)
            Outcome.Failure(AppError.InvalidInput(ContainerErrors.UNWRITABLE))
        } finally {
            key?.fill(0)
        }
    }

    override fun open(
        file: Path,
        target: Path,
        password: String,
    ): Outcome<Unit> {
        var key: ByteArray? = null
        return try {
            val size = fileSystem.metadataOrNull(file)?.size
            if (size != null && size > maxBytes) return Outcome.Failure(AppError.InvalidInput(ContainerErrors.TOO_LARGE))
            val bytes = fileSystem.read(file) { readByteArray() }
            if (bytes.size < EncryptedLayout.MIN_BYTES || (bytes[0].toInt() and 0xFF) != EncryptedLayout.MARKER) {
                return wrongPassword()
            }
            val salt = bytes.copyOfRange(1, 1 + EncryptedLayout.SALT_BYTES)
            val nonce = bytes.copyOfRange(1 + EncryptedLayout.SALT_BYTES, EncryptedLayout.HEADER_BYTES)
            key = JcaPrimitives.containerKey(password, salt)
            val plain =
                JcaPrimitives.gcmOpen(key, nonce, bytes, EncryptedLayout.HEADER_BYTES, bytes.size - EncryptedLayout.HEADER_BYTES)
            fileSystem.write(target) { write(plain) }
            Outcome.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            discard(target)
            Outcome.Failure(AppError.Storage(ContainerErrors.UNREADABLE))
        } catch (e: GeneralSecurityException) {
            // A bad tag, which is a wrong password or a damaged file.
            discard(target)
            wrongPassword()
        } catch (e: OutOfMemoryError) {
            discard(target)
            Outcome.Failure(AppError.InvalidInput(ContainerErrors.TOO_LARGE))
        } catch (e: RuntimeException) {
            discard(target)
            Outcome.Failure(AppError.InvalidInput(ContainerErrors.UNREADABLE))
        } finally {
            key?.fill(0)
        }
    }

    override fun nfc(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)

    private fun wrongPassword(): Outcome<Unit> = Outcome.Failure(AppError.InvalidInput(ContainerErrors.WRONG_PASSWORD))

    private fun discard(target: Path) {
        try {
            fileSystem.delete(target, mustExist = false)
        } catch (ignored: IOException) {
            // A leftover temp file is swept by the caller; there is nothing more to do here.
        }
    }
}
