package moe.boundless.data.backup.container

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.testing.FakeBackupCipher
import okio.BufferedSink
import okio.Path
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class EncryptedContainerTest {
    private val message = "Wrong password, or this backup file is corrupted."
    private val payload = """{"version":1,"library":[]}""".encodeToByteArray()

    /** The gzip bytes of [payload], which is what the container wraps. */
    private fun gzipFile(files: TempFiles): Path {
        val path = files.file("payload.gz")
        val sink = assertIs<Outcome.Success<BufferedSink>>(PlainContainer().create(path)).value
        sink.write(payload)
        sink.close()
        return path
    }

    private fun refusal(outcome: Outcome<Unit>): AppError {
        val failure = assertIs<Outcome.Failure>(outcome)
        assertIs<AppError.InvalidInput>(failure.error)
        assertEquals(message, failure.error.message)
        return failure.error
    }

    @Test
    fun `a file sealed with the real cipher opens again`() =
        TempFiles.use { files ->
            val container = EncryptedContainer(JcaBackupCipher())
            val plain = gzipFile(files)
            val sealed = files.file("sealed.boundlessbk")
            val opened = files.file("opened.gz")

            assertIs<Outcome.Success<Unit>>(container.seal(plain, sealed, GoldenBackup.PASSWORD))
            assertEquals(ContainerKind.Encrypted, ContainerSniffer.sniff(files.read(sealed)))
            assertIs<Outcome.Success<Unit>>(container.open(sealed, opened, GoldenBackup.PASSWORD))

            assertContentEquals(files.read(plain), files.read(opened))
            assertEquals(ContainerKind.Gzip, ContainerSniffer.sniff(files.read(opened)))
        }

    @Test
    fun `a wrong password is the one message and leaves nothing`() =
        TempFiles.use { files ->
            val container = EncryptedContainer(JcaBackupCipher())
            val sealed = files.file("sealed")
            val opened = files.file("opened")
            container.seal(gzipFile(files), sealed, "correct horse")

            refusal(container.open(sealed, opened, "wrong horse"))

            assertFalse(files.exists(opened))
        }

    @Test
    fun `a truncated file is the one message`() =
        TempFiles.use { files ->
            val container = EncryptedContainer(JcaBackupCipher())
            val sealed = files.file("sealed")
            container.seal(gzipFile(files), sealed, "correct horse")
            val whole = files.read(sealed)

            refusal(container.open(files.write("cut", whole.copyOf(whole.size - 5)), files.file("opened"), "correct horse"))
        }

    @Test
    fun `a corrupted byte is the one message`() =
        TempFiles.use { files ->
            val container = EncryptedContainer(JcaBackupCipher())
            val sealed = files.file("sealed")
            container.seal(gzipFile(files), sealed, "correct horse")
            val damaged = files.read(sealed)
            damaged[damaged.size / 2] = (damaged[damaged.size / 2].toInt() xor 0x40).toByte()

            refusal(container.open(files.write("damaged", damaged), files.file("opened"), "correct horse"))
        }

    @Test
    fun `an unencrypted gzip file is never read as encrypted`() =
        TempFiles.use { files ->
            val cipher = FakeBackupCipher()

            refusal(EncryptedContainer(cipher).open(gzipFile(files), files.file("opened"), "any"))

            assertTrue(cipher.openedPasswords.isEmpty(), "the cipher is not asked")
        }

    @Test
    fun `a legacy json file is never read as encrypted`() =
        TempFiles.use { files ->
            val cipher = FakeBackupCipher()

            refusal(EncryptedContainer(cipher).open(files.write("legacy.json", payload), files.file("opened"), "any"))

            assertTrue(cipher.openedPasswords.isEmpty())
        }

    @Test
    fun `a missing file is the one message`() =
        TempFiles.use { files ->
            refusal(EncryptedContainer(FakeBackupCipher()).open(files.file("nothing"), files.file("opened"), "any"))
        }

    @Test
    fun `a file shorter than any container is refused without the cipher`() =
        TempFiles.use { files ->
            val cipher = FakeBackupCipher()
            val tooShort = files.write("short", ByteArray(44) { 0xE1.toByte() })

            refusal(EncryptedContainer(cipher).open(tooShort, files.file("opened"), "any"))

            assertTrue(cipher.openedPasswords.isEmpty())
        }

    @Test
    fun `a file past the cap is refused without the cipher`() =
        TempFiles.use { files ->
            val cipher = FakeBackupCipher()
            val container = EncryptedContainer(cipher, maxBytes = 100)
            val sealed = files.file("sealed")
            container.seal(files.write("plain", ByteArray(55)), sealed, "any")

            assertEquals(100, files.read(sealed).size)
            assertIs<Outcome.Success<Unit>>(container.open(sealed, files.file("opened"), "any"))
            assertEquals(1, cipher.openedPasswords.size)

            refusal(container.open(files.write("big", ByteArray(101) { 0xE1.toByte() }), files.file("opened-big"), "any"))
            assertEquals(1, cipher.openedPasswords.size)
        }

    @Test
    fun `a payload too big to open again is refused on seal`() =
        TempFiles.use { files ->
            val cipher = FakeBackupCipher()
            val container = EncryptedContainer(cipher, maxBytes = 100)
            val target = files.file("sealed")

            val failure = assertIs<Outcome.Failure>(container.seal(files.write("plain", ByteArray(56)), target, "any"))

            assertIs<AppError.InvalidInput>(failure.error)
            assertTrue(cipher.sealedPasswords.isEmpty())
            assertFalse(files.exists(target))
            assertIs<Outcome.Success<Unit>>(container.seal(files.write("fits", ByteArray(55)), target, "any"))
        }

    @Test
    fun `an empty password is refused on seal`() =
        TempFiles.use { files ->
            val cipher = FakeBackupCipher()

            val failure = assertIs<Outcome.Failure>(EncryptedContainer(cipher).seal(gzipFile(files), files.file("sealed"), ""))

            assertIs<AppError.InvalidInput>(failure.error)
            assertTrue(cipher.sealedPasswords.isEmpty())
        }

    @Test
    fun `sealing a missing file fails`() =
        TempFiles.use { files ->
            val failure =
                assertIs<Outcome.Failure>(EncryptedContainer(FakeBackupCipher()).seal(files.file("nothing"), files.file("sealed"), "any"))

            assertIs<AppError.NotFound>(failure.error)
        }

    @Test
    fun `a failing seal leaves no target`() =
        TempFiles.use { files ->
            val cipher = FakeBackupCipher().apply { failure = AppError.Storage("disk") }
            val target = files.write("sealed", ByteArray(3))

            assertIs<Outcome.Failure>(EncryptedContainer(cipher).seal(gzipFile(files), target, "any"))

            assertFalse(files.exists(target))
        }

    @Test
    fun `a password typed decomposed opens a file sealed with the composed one`() =
        TempFiles.use { files ->
            val container = EncryptedContainer(JcaBackupCipher())
            val sealed = files.file("sealed")
            container.seal(gzipFile(files), sealed, "café")

            assertIs<Outcome.Success<Unit>>(container.open(sealed, files.file("opened"), "café"))
        }

    @Test
    fun `the retry is tried as typed first and then normalized`() =
        TempFiles.use { files ->
            val cipher = FakeBackupCipher(normalize = { it.lowercase() })
            val container = EncryptedContainer(cipher)
            val sealed = files.file("sealed")
            container.seal(gzipFile(files), sealed, "secret")

            assertIs<Outcome.Success<Unit>>(container.open(sealed, files.file("opened"), "SECRET"))

            assertEquals(listOf("SECRET", "secret"), cipher.openedPasswords)
        }

    @Test
    fun `a password that opens as typed is not retried`() =
        TempFiles.use { files ->
            val cipher = FakeBackupCipher(normalize = { it.lowercase() })
            val container = EncryptedContainer(cipher)
            val sealed = files.file("sealed")
            container.seal(gzipFile(files), sealed, "Secret")

            assertIs<Outcome.Success<Unit>>(container.open(sealed, files.file("opened"), "Secret"))

            assertEquals(listOf("Secret"), cipher.openedPasswords)
        }

    @Test
    fun `the retry runs only when normalizing changes the password`() =
        TempFiles.use { files ->
            val cipher = FakeBackupCipher(normalize = { it.lowercase() })
            val container = EncryptedContainer(cipher)
            val sealed = files.file("sealed")
            container.seal(gzipFile(files), sealed, "secret")

            refusal(container.open(sealed, files.file("opened"), "wrong"))
            assertEquals(listOf("wrong"), cipher.openedPasswords)

            refusal(container.open(sealed, files.file("opened"), "WRONG"))
            assertEquals(listOf("wrong", "WRONG", "wrong"), cipher.openedPasswords)
        }

    @Test
    fun `a cipher that throws is the one message`() =
        TempFiles.use { files ->
            val sealed = files.write("sealed", ByteArray(60) { 0xE1.toByte() })
            val container = EncryptedContainer(ThrowingCipher(IllegalStateException("boom")))

            refusal(container.open(sealed, files.file("opened"), "any"))
        }

    @Test
    fun `cancellation is rethrown from open and seal`() =
        TempFiles.use { files ->
            val sealed = files.write("sealed", ByteArray(60) { 0xE1.toByte() })
            val container = EncryptedContainer(ThrowingCipher(CancellationException("stop")))

            assertFailsWith<CancellationException> { container.open(sealed, files.file("opened"), "any") }
            assertFailsWith<CancellationException> { container.seal(sealed, files.file("again"), "any") }
        }

    @Test
    fun `a throwing normalizer does not fail the open`() =
        TempFiles.use { files ->
            val inner = FakeBackupCipher()
            val container = EncryptedContainer(inner)
            val sealed = files.file("sealed")
            container.seal(gzipFile(files), sealed, "secret")
            val normalizing = EncryptedContainer(NormalizerThrows(inner))

            assertIs<Outcome.Success<Unit>>(normalizing.open(sealed, files.file("opened"), "secret"))
            refusal(normalizing.open(sealed, files.file("opened"), "other"))
        }

    private class ThrowingCipher(
        private val error: Throwable,
    ) : BackupCipher {
        override fun seal(
            plain: Path,
            target: Path,
            password: String,
        ): Outcome<Unit> = throw error

        override fun open(
            file: Path,
            target: Path,
            password: String,
        ): Outcome<Unit> = throw error
    }

    private class NormalizerThrows(
        private val inner: BackupCipher,
    ) : BackupCipher by inner {
        override fun nfc(text: String): String = throw IllegalStateException("no normalizer")
    }
}
