package moe.boundless.core.security.sealed

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.security.SecretStore
import okio.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

/** What happens to the file store when the file is not what it wrote: changed, moved around, cut off or from another key. */
class SealedFileDamageTest {
    private val temp = TempSecrets()
    private val keys = SoftwareKeys()

    @AfterTest
    fun removeTempFiles() = temp.cleanUp()

    private fun storeAt(
        file: Path,
        sealerKeys: SoftwareKeys = keys,
    ): SecretStore = SealedFileSecretStore(temp.fileSystem, file, AesGcmSealer(sealerKeys))

    @Test
    fun `a changed blob reads as absent and the other values still open`() =
        runTest {
            val file = temp.newFile()
            storeAt(file).apply {
                write("a", "1")
                write("b", "2")
            }
            temp.edit(file) { entries ->
                val blob = entries.getValue("a")
                blob[blob.lastIndex] = (blob[blob.lastIndex].toInt() xor 1).toByte()
            }

            val reopened = storeAt(file)

            assertNull(reopened.read("a"))
            assertEquals("2", reopened.read("b"))
        }

    @Test
    fun `a changed iv reads as absent`() =
        runTest {
            val file = temp.newFile()
            storeAt(file).write("a", "1")
            temp.edit(file) { entries ->
                val blob = entries.getValue("a")
                blob[0] = (blob[0].toInt() xor 1).toByte()
            }

            assertNull(storeAt(file).read("a"))
        }

    @Test
    fun `a blob moved to another key reads as absent`() =
        runTest {
            val file = temp.newFile()
            storeAt(file).apply {
                write("source-setting/a/password", "secret of a")
                write("source-setting/b/password", "secret of b")
            }
            temp.edit(file) { entries ->
                entries["source-setting/b/password"] = entries.getValue("source-setting/a/password")
            }

            val reopened = storeAt(file)

            assertNull(reopened.read("source-setting/b/password"))
            assertEquals("secret of a", reopened.read("source-setting/a/password"))
        }

    @Test
    fun `a blob too short to be sealed reads as absent`() =
        runTest {
            val file = temp.newFile()
            storeAt(file).write("a", "1")
            temp.edit(file) { entries -> entries["a"] = ByteArray(5) }

            assertNull(storeAt(file).read("a"))
        }

    @Test
    fun `values sealed with a key that is gone read as absent and the store keeps working`() =
        runTest {
            val file = temp.newFile()
            storeAt(file).write("old", "before the reset")
            val resetKeys = SoftwareKeys(key = null)

            val afterReset = storeAt(file, resetKeys)
            assertNull(afterReset.read("old"))
            afterReset.write("new", "after the reset")

            val reopened = storeAt(file, resetKeys)
            assertNull(reopened.read("old"))
            assertEquals("after the reset", reopened.read("new"))
        }

    @Test
    fun `losing the key while running makes everything read as absent`() =
        runTest {
            val file = temp.newFile()
            val store = storeAt(file)
            store.write("a", "1")

            keys.lose()

            assertNull(store.read("a"))
        }

    @Test
    fun `a file that is not a secrets file reads as empty and the next write replaces it`() =
        runTest {
            val file = temp.newFile()
            temp.overwrite(file, "this is not a secrets file".encodeToByteArray())

            val store = storeAt(file)
            assertNull(store.read("a"))
            store.write("a", "1")

            assertEquals("1", storeAt(file).read("a"))
            assertEquals(setOf("a"), temp.entries(file).keys)
        }

    @Test
    fun `an empty file reads as empty`() =
        runTest {
            val file = temp.newFile()
            temp.overwrite(file, ByteArray(0))

            assertNull(storeAt(file).read("a"))
        }

    @Test
    fun `a file cut short reads as empty`() =
        runTest {
            val file = temp.newFile()
            storeAt(file).apply {
                write("a", "1")
                write("b", "2")
            }
            val whole = temp.bytes(file)
            temp.overwrite(file, whole.copyOf(whole.size - 3))

            val reopened = storeAt(file)

            assertNull(reopened.read("a"))
            assertNull(reopened.read("b"))
        }

    @Test
    fun `a half written temporary file leaves the old value`() =
        runTest {
            val file = temp.newFile()
            storeAt(file).write("a", "old")
            val leftover = checkNotNull(file.parent) / "v1.bin.tmp"
            val whole = temp.bytes(file)
            temp.overwrite(leftover, whole.copyOf(whole.size / 2))

            val reopened = storeAt(file)

            assertEquals("old", reopened.read("a"))
            reopened.write("b", "new")
            assertEquals("old", storeAt(file).read("a"))
            assertEquals("new", storeAt(file).read("b"))
            assertFalse(temp.fileSystem.exists(leftover))
        }

    @Test
    fun `a write that dies before the rename keeps the old value`() =
        runTest {
            val file = temp.newFile()
            val failing = FailingMoveFileSystem(temp.fileSystem)
            val store = SealedFileSecretStore(failing, file, AesGcmSealer(keys))
            store.write("a", "old")
            val before = temp.bytes(file)

            failing.failMoves = true

            assertIs<Outcome.Failure>(store.put("a", "new"))
            assertIs<Outcome.Failure>(store.put("b", "other"))
            assertEquals("old", store.read("a"))
            assertNull(store.read("b"))
            assertEquals(before.toList(), temp.bytes(file).toList())
            assertEquals("old", storeAt(file).read("a"))
            assertFalse(temp.fileSystem.exists(checkNotNull(file.parent) / "v1.bin.tmp"))
        }

    @Test
    fun `the store recovers once the disk does`() =
        runTest {
            val file = temp.newFile()
            val failing = FailingMoveFileSystem(temp.fileSystem)
            val store = SealedFileSecretStore(failing, file, AesGcmSealer(keys))
            failing.failMoves = true
            assertIs<Outcome.Failure>(store.put("a", "1"))

            failing.failMoves = false
            store.write("a", "2")

            assertEquals("2", storeAt(file).read("a"))
        }
}
