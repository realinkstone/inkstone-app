package moe.boundless.data.testing

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.backup.container.BackupCipher
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.IOException
import okio.Path

/**
 * A [BackupCipher] with no cryptography, for tests of the code around it. A seal is the marker `E1`, 28 zero bytes in place
 * of the salt and the nonce, the plain bytes reversed, and a 16 byte tag taken from the password. So the output starts like
 * a real container, differs from the input, is the same every time, and opens only with the password that sealed it.
 *
 * A call is recorded as it arrives: [sealedPasswords] and [openedPasswords] list the passwords in order. While [failure] is
 * set every call fails with it. [normalize] stands in for the NFC function of the platform.
 */
public class FakeBackupCipher(
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val normalize: (String) -> String = { it },
) : BackupCipher {
    private val sealedLog = mutableListOf<String>()
    private val openedLog = mutableListOf<String>()

    /** The password of each seal call, in order. */
    public val sealedPasswords: List<String> get() = sealedLog

    /** The password of each open call, in order. */
    public val openedPasswords: List<String> get() = openedLog

    /** Fails every seal and open with this error while set. */
    public var failure: AppError? = null

    override fun seal(
        plain: Path,
        target: Path,
        password: String,
    ): Outcome<Unit> {
        sealedLog += password
        failure?.let { return Outcome.Failure(it) }
        return try {
            val bytes = fileSystem.read(plain) { readByteArray() }
            fileSystem.write(target) {
                writeByte(MARKER)
                write(ByteArray(HEADER_FILL))
                write(bytes.reversedArray())
                write(tagOf(password))
            }
            Outcome.Success(Unit)
        } catch (e: IOException) {
            Outcome.Failure(AppError.Storage("The fake could not write."))
        }
    }

    override fun open(
        file: Path,
        target: Path,
        password: String,
    ): Outcome<Unit> {
        openedLog += password
        failure?.let { return Outcome.Failure(it) }
        return try {
            val bytes = fileSystem.read(file) { readByteArray() }
            val body = bytes.size - 1 - HEADER_FILL - TAG
            if (body < 0 || (bytes[0].toInt() and 0xFF) != MARKER) return wrong()
            val tag = bytes.copyOfRange(bytes.size - TAG, bytes.size)
            if (!tag.contentEquals(tagOf(password))) return wrong()
            val reversed = bytes.copyOfRange(1 + HEADER_FILL, 1 + HEADER_FILL + body).reversedArray()
            fileSystem.write(target) { write(reversed) }
            Outcome.Success(Unit)
        } catch (e: IOException) {
            Outcome.Failure(AppError.Storage("The fake could not read."))
        }
    }

    override fun nfc(text: String): String = normalize(text)

    private fun tagOf(password: String): ByteArray =
        password
            .encodeUtf8()
            .sha256()
            .substring(0, TAG)
            .toByteArray()

    private fun wrong(): Outcome<Unit> = Outcome.Failure(AppError.InvalidInput("Wrong password, or this backup file is corrupted."))

    private companion object {
        const val MARKER = 0xE1
        const val HEADER_FILL = 28
        const val TAG = 16
    }
}
