package moe.boundless.data.backup.container

import kotlinx.cinterop.BetaInteropApi
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import okio.FileSystem
import okio.IOException
import okio.Path
import platform.Foundation.NSString
import platform.Foundation.create
import platform.Foundation.precomposedStringWithCanonicalMapping
import kotlin.coroutines.cancellation.CancellationException

/**
 * The [BackupCipher] of iPhone, iPad and Mac: AES 256 GCM through [GcmCore] over CommonCrypto's AES, PBKDF2 from CommonCrypto and
 * the system random source. It writes and reads the same container as the Android cipher and the Flutter app. The whole file is read
 * into one array, which the container size cap bounds. Blocking: call it on the IO dispatcher.
 */
@OptIn(BetaInteropApi::class)
public class AppleBackupCipher internal constructor(
    private val fileSystem: FileSystem,
    private val maxBytes: Long,
) : BackupCipher {
    /** A cipher over the device file system. */
    public constructor() : this(FileSystem.SYSTEM, ContainerLimits.MAX_CONTAINER_BYTES)

    override fun seal(
        plain: Path,
        target: Path,
        password: String,
    ): Outcome<Unit> {
        if (password.isEmpty()) return Outcome.Failure(AppError.InvalidInput(ContainerErrors.NO_PASSWORD))
        return try {
            val size = fileSystem.metadataOrNull(plain)?.size
            if (size != null && size > maxBytes - EncryptedLayout.OVERHEAD_BYTES) {
                return Outcome.Failure(AppError.InvalidInput(ContainerErrors.TOO_LARGE_TO_ENCRYPT))
            }
            val bytes = fileSystem.read(plain) { readByteArray() }
            val salt = ApplePrimitives.randomBytes(EncryptedLayout.SALT_BYTES)
            val nonce = ApplePrimitives.randomBytes(EncryptedLayout.NONCE_BYTES)
            val key = ApplePrimitives.pbkdf2(password, salt, KEY_BYTES)
            val sealed = GcmCore(ApplePrimitives.aes(key)).seal(nonce, bytes)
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
        } catch (e: IllegalStateException) {
            discard(target)
            Outcome.Failure(AppError.InvalidInput(ContainerErrors.UNWRITABLE))
        }
    }

    override fun open(
        file: Path,
        target: Path,
        password: String,
    ): Outcome<Unit> {
        val refused = Outcome.Failure(AppError.InvalidInput(ContainerErrors.WRONG_PASSWORD))
        return try {
            val size = fileSystem.metadataOrNull(file)?.size ?: return refused
            if (size < EncryptedLayout.MIN_BYTES || size > maxBytes) return refused
            val bytes = fileSystem.read(file) { readByteArray() }
            if (bytes[0].toInt() and BYTE_MASK != EncryptedLayout.MARKER) return refused
            val salt = bytes.copyOfRange(1, 1 + EncryptedLayout.SALT_BYTES)
            val nonce = bytes.copyOfRange(1 + EncryptedLayout.SALT_BYTES, 1 + EncryptedLayout.SALT_BYTES + EncryptedLayout.NONCE_BYTES)
            val sealed = bytes.copyOfRange(1 + EncryptedLayout.SALT_BYTES + EncryptedLayout.NONCE_BYTES, bytes.size)
            val key = ApplePrimitives.pbkdf2(password, salt, KEY_BYTES)
            val plain = GcmCore(ApplePrimitives.aes(key)).open(nonce, sealed) ?: return refused
            fileSystem.write(target) { write(plain) }
            Outcome.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            discard(target)
            refused
        } catch (e: IllegalStateException) {
            discard(target)
            refused
        }
    }

    // Unicode normalization form C, for the one retry of a password typed on another keyboard.
    override fun nfc(text: String): String = NSString.create(string = text).precomposedStringWithCanonicalMapping

    private fun discard(target: Path) {
        try {
            fileSystem.delete(target, mustExist = false)
        } catch (ignored: IOException) {
            // A leftover temp file is swept by the caller.
        }
    }

    private companion object {
        const val KEY_BYTES = 32
        const val BYTE_MASK = 0xFF
    }
}
