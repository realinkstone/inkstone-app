package moe.boundless.core.security.sealed

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.security.SecretStore
import moe.boundless.core.security.SecretStoreContract
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val IV_BYTES = 12

/** The shared contract against the file store with a software AES-GCM key, then what only a file store can show. */
class SealedFileSecretStoreTest : SecretStoreContract() {
    private val temp = TempSecrets()
    private val keys = SoftwareKeys()

    override fun newStore(): SecretStore = SealedFileSecretStore(temp.fileSystem, temp.newFile(), AesGcmSealer(keys))

    @AfterTest
    fun removeTempFiles() = temp.cleanUp()

    private fun storeAt(file: okio.Path): SecretStore = SealedFileSecretStore(temp.fileSystem, file, AesGcmSealer(keys))

    @Test
    fun `a new store over the same file reads what an earlier one wrote`() =
        runTest {
            val file = temp.newFile()
            storeAt(file).apply {
                write("a", "1")
                write("b", "passé中文🔒")
            }

            val reopened = storeAt(file)

            assertEquals("1", reopened.read("a"))
            assertEquals("passé中文🔒", reopened.read("b"))
        }

    @Test
    fun `the first write creates the directories`() =
        runTest {
            val file = temp.newFile()
            assertFalse(temp.fileSystem.exists(file))

            storeAt(file).write("k", "v")

            assertTrue(temp.fileSystem.exists(file))
        }

    @Test
    fun `nothing is written until something is stored`() =
        runTest {
            val file = temp.newFile()

            val store = storeAt(file)
            assertNull(store.read("k"))
            assertIs<Outcome.Success<Unit>>(store.remove("k"))
            assertIs<Outcome.Success<Unit>>(store.removeAllWithPrefix("p"))

            assertFalse(temp.fileSystem.exists(file))
        }

    @Test
    fun `the file holds the key but never the plain value`() =
        runTest {
            val file = temp.newFile()

            storeAt(file).write("source-setting/a/password", "hunter2-and-more")

            val text = temp.bytes(file).decodeToString(throwOnInvalidSequence = false)
            assertTrue("source-setting/a/password" in text)
            assertFalse("hunter2" in text)
        }

    @Test
    fun `a removal is still there after a reopen`() =
        runTest {
            val file = temp.newFile()
            storeAt(file).apply {
                write("a", "1")
                write("b", "2")
                remove("a")
            }

            val reopened = storeAt(file)

            assertNull(reopened.read("a"))
            assertEquals("2", reopened.read("b"))
        }

    @Test
    fun `removing by prefix is still there after a reopen`() =
        runTest {
            val file = temp.newFile()
            storeAt(file).apply {
                write("source-state/a", "1")
                write("source-state/ab", "2")
                write("session-cookies/x", "3")
                removeAllWithPrefix("source-state/a")
            }

            val reopened = storeAt(file)

            assertNull(reopened.read("source-state/a"))
            assertNull(reopened.read("source-state/ab"))
            assertEquals("3", reopened.read("session-cookies/x"))
            assertEquals(setOf("session-cookies/x"), temp.entries(file).keys)
        }

    @Test
    fun `removing what is not there does not rewrite the file`() =
        runTest {
            val file = temp.newFile()
            val counting = ProbingFileSystem(temp.fileSystem)
            val store = SealedFileSecretStore(counting, file, AesGcmSealer(keys))
            store.write("a", "1")
            val before = counting.moves

            store.remove("missing")
            store.removeAllWithPrefix("nothing/")

            assertEquals(before, counting.moves)
        }

    @Test
    fun `every put seals the value with a fresh iv`() =
        runTest {
            val file = temp.newFile()
            val store = storeAt(file)

            store.write("k", "same value")
            val first = temp.entries(file).getValue("k")
            store.write("k", "same value")
            val second = temp.entries(file).getValue("k")

            assertEquals(first.size, second.size)
            assertFalse(first.copyOfRange(0, IV_BYTES).contentEquals(second.copyOfRange(0, IV_BYTES)))
        }
}
