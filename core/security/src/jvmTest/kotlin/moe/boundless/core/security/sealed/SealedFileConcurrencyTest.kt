package moe.boundless.core.security.sealed

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import moe.boundless.core.common.Outcome
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** A put rewrites the whole file, so two at once must queue instead of losing each other. */
class SealedFileConcurrencyTest {
    private val temp = TempSecrets()
    private val keys = SoftwareKeys()

    @AfterTest
    fun removeTempFiles() = temp.cleanUp()

    @Test
    fun `many puts at once all land`() =
        runTest {
            val file = temp.newFile()
            val store = SealedFileSecretStore(temp.fileSystem, file, AesGcmSealer(keys))

            val results =
                coroutineScope {
                    (0 until PUTS).map { n -> async(Dispatchers.Default) { store.put("key-$n", "value-$n") } }.awaitAll()
                }

            assertTrue(results.all { it is Outcome.Success })
            val reopened = SealedFileSecretStore(temp.fileSystem, file, AesGcmSealer(keys))
            for (n in 0 until PUTS) {
                assertEquals("value-$n", reopened.read("key-$n"))
                assertEquals("value-$n", store.read("key-$n"))
            }
        }

    @Test
    fun `writes never overlap`() =
        runTest {
            val probing = ProbingFileSystem(temp.fileSystem)
            val store = SealedFileSecretStore(probing, temp.newFile(), AesGcmSealer(keys))

            coroutineScope {
                (0 until PUTS).map { n -> async(Dispatchers.Default) { store.put("key-$n", "value-$n") } }.awaitAll()
            }

            assertEquals(PUTS, probing.moves)
            assertEquals(1, probing.mostAtOnce)
        }

    @Test
    fun `puts of one key at once leave one of the values`() =
        runTest {
            val file = temp.newFile()
            val store = SealedFileSecretStore(temp.fileSystem, file, AesGcmSealer(keys))

            coroutineScope {
                (0 until PUTS).map { n -> async(Dispatchers.Default) { store.put("k", "value-$n") } }.awaitAll()
            }

            val reopened = SealedFileSecretStore(temp.fileSystem, file, AesGcmSealer(keys))
            assertTrue(reopened.read("k") in (0 until PUTS).map { "value-$it" })
            assertEquals(setOf("k"), temp.entries(file).keys)
        }

    @Test
    fun `puts and removals at once leave a file that reads whole`() =
        runTest {
            val file = temp.newFile()
            val store = SealedFileSecretStore(temp.fileSystem, file, AesGcmSealer(keys))
            store.write("keep", "kept")

            coroutineScope {
                val puts = (0 until PUTS).map { n -> async(Dispatchers.Default) { store.put("temp-$n", "v") } }
                val removals = (0 until PUTS).map { n -> async(Dispatchers.Default) { store.remove("temp-$n") } }
                (puts + removals).awaitAll()
            }

            assertEquals("kept", SealedFileSecretStore(temp.fileSystem, file, AesGcmSealer(keys)).read("keep"))
            assertEquals("kept", store.read("keep"))
        }

    @Test
    fun `a put that arrives during a write waits for it`() =
        runTest {
            val file = temp.newFile()
            val gated = GatedFileSystem(temp.fileSystem)
            val store = SealedFileSecretStore(gated, file, AesGcmSealer(keys))

            val first = async(Dispatchers.Default) { store.put("a", "1") }
            assertTrue(withContext(Dispatchers.IO) { gated.awaitHeld() })
            val second = async(Dispatchers.Default) { store.put("b", "2") }
            withContext(Dispatchers.IO) { Thread.sleep(WAIT_MILLIS) }

            assertFalse(second.isCompleted)
            assertFalse(temp.fileSystem.exists(file))

            gated.release()
            assertIs<Outcome.Success<Unit>>(first.await())
            assertIs<Outcome.Success<Unit>>(second.await())
            val reopened = SealedFileSecretStore(temp.fileSystem, file, AesGcmSealer(keys))
            assertEquals("1", reopened.read("a"))
            assertEquals("2", reopened.read("b"))
        }

    private companion object {
        const val PUTS = 40
        const val WAIT_MILLIS = 200L
    }
}
