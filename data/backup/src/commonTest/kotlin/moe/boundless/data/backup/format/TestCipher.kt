package moe.boundless.data.backup.format

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.backup.container.BackupCipher
import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use

/**
 * A cipher for the writer tests: a marker byte, the password length, then the bytes xored with the password. Not secure and
 * not the Flutter container; it only has to be reversible and to fail for another password.
 */
internal class TestCipher(
    private val failSealing: Boolean = false,
) : BackupCipher {
    override fun seal(
        plain: Path,
        target: Path,
        password: String,
    ): Outcome<Unit> {
        if (failSealing) return Outcome.Failure(AppError.Storage("The cipher failed."))
        val bytes = FileSystem.SYSTEM.read(plain) { readByteArray() }
        FileSystem.SYSTEM.sink(target).buffer().use { out ->
            out.writeByte(MARKER)
            out.writeByte(password.length)
            out.write(xor(bytes, password))
        }
        return Outcome.Success(Unit)
    }

    override fun open(
        file: Path,
        target: Path,
        password: String,
    ): Outcome<Unit> {
        val bytes = FileSystem.SYSTEM.read(file) { readByteArray() }
        if (bytes.size < 2 || bytes[0] != MARKER.toByte() || bytes[1].toInt() != password.length) {
            return Outcome.Failure(AppError.InvalidInput("Wrong password."))
        }
        FileSystem.SYSTEM.write(target) { write(xor(bytes.copyOfRange(2, bytes.size), password)) }
        return Outcome.Success(Unit)
    }

    private fun xor(
        bytes: ByteArray,
        password: String,
    ): ByteArray = ByteArray(bytes.size) { i -> (bytes[i].toInt() xor password[i % password.length].code).toByte() }

    private companion object {
        const val MARKER = 0xE1
    }
}
