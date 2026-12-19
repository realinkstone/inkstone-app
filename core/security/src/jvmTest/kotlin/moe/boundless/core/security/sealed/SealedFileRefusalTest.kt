package moe.boundless.core.security.sealed

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.InMemoryErrorLog
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A keystore or a disk that refuses is a Storage failure the caller sees, and it changes nothing. */
class SealedFileRefusalTest {
    private val temp = TempSecrets()
    private val sealer = RefusableSealer(AesGcmSealer(SoftwareKeys()))

    @AfterTest
    fun removeTempFiles() = temp.cleanUp()

    @Test
    fun `a keystore that refuses to seal fails the put and writes nothing`() =
        runTest {
            val file = temp.newFile()
            val store = SealedFileSecretStore(temp.fileSystem, file, sealer)
            sealer.refuseSeal = true

            val refused = store.put("a", "1")

            assertIs<AppError.Storage>(assertIs<Outcome.Failure>(refused).error)
            assertFalse(temp.fileSystem.exists(file))
            sealer.refuseSeal = false
            assertNull(store.read("a"))
        }

    @Test
    fun `a refused put leaves the values already stored`() =
        runTest {
            val file = temp.newFile()
            val store = SealedFileSecretStore(temp.fileSystem, file, sealer)
            store.write("a", "1")
            val before = temp.bytes(file).toList()

            sealer.refuseSeal = true
            assertIs<Outcome.Failure>(store.put("a", "2"))
            assertIs<Outcome.Failure>(store.put("b", "3"))
            sealer.refuseSeal = false

            assertEquals("1", store.read("a"))
            assertNull(store.read("b"))
            assertEquals(before, temp.bytes(file).toList())
        }

    @Test
    fun `a keystore that refuses to open fails the read instead of reading absent`() =
        runTest {
            val store = SealedFileSecretStore(temp.fileSystem, temp.newFile(), sealer)
            store.write("a", "1")

            sealer.refuseOpen = true

            assertIs<AppError.Storage>(assertIs<Outcome.Failure>(store.get("a")).error)
            sealer.refuseOpen = false
            assertEquals("1", store.read("a"))
        }

    @Test
    fun `a key that was never stored reads absent even while the keystore refuses to open`() =
        runTest {
            val store = SealedFileSecretStore(temp.fileSystem, temp.newFile(), sealer)
            sealer.refuseOpen = true

            assertEquals(Outcome.Success(null), store.get("never"))
        }

    @Test
    fun `a file that cannot be written fails the put`() =
        runTest {
            val file = temp.newFile()
            // A directory where the file should be, which can neither be read nor replaced by a rename.
            temp.fileSystem.createDirectories(file)
            val store = SealedFileSecretStore(temp.fileSystem, file, sealer)

            assertIs<AppError.Storage>(assertIs<Outcome.Failure>(store.put("a", "1")).error)
        }

    @Test
    fun `a refusal is recorded in the error log without the value`() =
        runTest {
            val log = InMemoryErrorLog()
            val failing = FailingMoveFileSystem(temp.fileSystem).apply { failMoves = true }
            val store = SealedFileSecretStore(failing, temp.newFile(), sealer, errorLog = log)

            store.put("a", "the secret value")

            val entry = log.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertTrue("save" in entry.message)
            assertFalse("the secret value" in entry.message)
        }

    @Test
    fun `the message of a refusal is safe to show`() =
        runTest {
            val store = SealedFileSecretStore(temp.fileSystem, temp.newFile(), sealer)
            sealer.refuseSeal = true

            val error = assertIs<Outcome.Failure>(store.put("a", "1")).error

            assertEquals(STORAGE_UNAVAILABLE, error.message)
        }
}
