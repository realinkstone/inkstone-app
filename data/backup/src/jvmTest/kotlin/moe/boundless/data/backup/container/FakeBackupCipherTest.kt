package moe.boundless.data.backup.container

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.testing.FakeBackupCipher
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

class FakeBackupCipherTest {
    private val plain = byteArrayOf(1, 2, 3, 4, 5)

    @Test
    fun `a seal starts with the marker and holds the reversed bytes`() =
        TempFiles.use { files ->
            val cipher = FakeBackupCipher()
            val target = files.file("sealed")

            cipher.seal(files.write("plain", plain), target, "pw")
            val sealed = files.read(target)

            assertEquals(0xE1, sealed[0].toInt() and 0xFF)
            assertEquals(1 + 28 + plain.size + 16, sealed.size)
            assertContentEquals(plain.reversedArray(), sealed.copyOfRange(29, 34))
            assertEquals(ContainerKind.Encrypted, ContainerSniffer.sniff(sealed))
        }

    @Test
    fun `a seal is the same every time`() =
        TempFiles.use { files ->
            val cipher = FakeBackupCipher()
            val source = files.write("plain", plain)

            cipher.seal(source, files.file("one"), "pw")
            cipher.seal(source, files.file("two"), "pw")

            assertContentEquals(files.read(files.file("one")), files.read(files.file("two")))
        }

    @Test
    fun `the password that sealed opens it again`() =
        TempFiles.use { files ->
            val cipher = FakeBackupCipher()
            cipher.seal(files.write("plain", plain), files.file("sealed"), "pw")

            assertIs<Outcome.Success<Unit>>(cipher.open(files.file("sealed"), files.file("opened"), "pw"))

            assertContentEquals(plain, files.read(files.file("opened")))
        }

    @Test
    fun `another password fails and leaves no target`() =
        TempFiles.use { files ->
            val cipher = FakeBackupCipher()
            cipher.seal(files.write("plain", plain), files.file("sealed"), "pw")

            val failure = assertIs<Outcome.Failure>(cipher.open(files.file("sealed"), files.file("opened"), "other"))

            assertIs<AppError.InvalidInput>(failure.error)
            assertFalse(files.exists(files.file("opened")))
        }

    @Test
    fun `calls are recorded and a set failure applies to both`() =
        TempFiles.use { files ->
            val cipher = FakeBackupCipher()
            cipher.failure = AppError.Storage("disk")

            assertIs<Outcome.Failure>(cipher.seal(files.write("plain", plain), files.file("sealed"), "a"))
            assertIs<Outcome.Failure>(cipher.open(files.file("sealed"), files.file("opened"), "b"))

            assertEquals(listOf("a"), cipher.sealedPasswords)
            assertEquals(listOf("b"), cipher.openedPasswords)
        }
}
