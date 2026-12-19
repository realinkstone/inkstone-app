package moe.boundless.core.security

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteRecursively
import kotlin.io.path.readBytes
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The shared contract against the desktop store, then what only a store with its key in a file can show. */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class DesktopSecretStoreTest : SecretStoreContract() {
    private val folders = mutableListOf<Path>()

    private fun folder(): Path = Files.createTempDirectory("boundless-secrets").also(folders::add)

    override fun newStore(): SecretStore = secretStoreWith(folder(), PlainKeyProtector)

    @AfterTest
    fun cleanUp() = folders.forEach { it.deleteRecursively() }

    private suspend fun SecretStore.read(key: String): String? = assertIs<Outcome.Success<String?>>(get(key)).value

    @Test
    fun `a new store over the same folder reads what an earlier one wrote`() =
        runTest {
            val directory = folder()
            assertIs<Outcome.Success<Unit>>(secretStoreWith(directory, PlainKeyProtector).put("login/a", "cookie=1"))

            assertEquals("cookie=1", secretStoreWith(directory, PlainKeyProtector).read("login/a"))
        }

    @Test
    fun `the file holds no plain value and the key file holds no plain key`() =
        runTest {
            val directory = folder()
            secretStoreWith(directory, PlainKeyProtector).put("login/a", "hunter2-visible-text")

            val sealed = directory.resolve("secrets/v1.bin").readBytes().decodeToString(throwOnInvalidSequence = false)
            assertTrue("hunter2-visible-text" !in sealed)
            assertEquals(32, directory.resolve("secrets/key.bin").readBytes().size)
        }

    /** Wraps with a tag byte and unwraps only its own: another user or machine, whose wrapping this one cannot open. */
    private class TaggedProtector(
        private val tag: Byte,
    ) : KeyProtector {
        override fun protect(plain: ByteArray): ByteArray = byteArrayOf(tag) + plain

        override fun unprotect(wrapped: ByteArray): ByteArray? =
            if (wrapped.firstOrNull() ==
                tag
            ) {
                wrapped.copyOfRange(1, wrapped.size)
            } else {
                null
            }
    }

    @Test
    fun `a key that the protector cannot unwrap reads every value as absent and the next write starts over`() =
        runTest {
            val directory = folder()
            secretStoreWith(directory, TaggedProtector(1)).put("login/a", "cookie=1")

            val other = secretStoreWith(directory, TaggedProtector(2))
            assertNull(other.read("login/a"))
            assertIs<Outcome.Success<Unit>>(other.put("login/b", "token"))

            assertEquals("token", other.read("login/b"))
            assertNull(other.read("login/a"))
            assertEquals("token", secretStoreWith(directory, TaggedProtector(2)).read("login/b"))
        }

    @Test
    fun `a damaged key file is replaced and nothing is lost but the old values`() =
        runTest {
            val directory = folder()
            secretStoreWith(directory, PlainKeyProtector).put("login/a", "cookie=1")
            Files.write(directory.resolve("secrets/key.bin"), byteArrayOf(1, 2, 3))

            val reopened = secretStoreWith(directory, PlainKeyProtector)
            assertNull(reopened.read("login/a"))
            assertIs<Outcome.Success<Unit>>(reopened.put("login/a", "cookie=2"))
            assertEquals("cookie=2", secretStoreWith(directory, PlainKeyProtector).read("login/a"))
        }

    @Test
    fun `the key stays the same across stores and differs between folders`() {
        val first = folder()
        val second = folder()
        val a = FileKeySource(first.resolve("key.bin"), PlainKeyProtector).obtain().encoded
        val again = FileKeySource(first.resolve("key.bin"), PlainKeyProtector).obtain().encoded
        val b = FileKeySource(second.resolve("key.bin"), PlainKeyProtector).obtain().encoded

        assertContentEquals(a, again)
        assertNotEquals(a.toList(), b.toList())
    }

    @Test
    fun `a missing key file is not made by looking for it`() {
        val directory = folder()

        assertNull(FileKeySource(directory.resolve("key.bin"), PlainKeyProtector).existing())
        assertTrue(!Files.exists(directory.resolve("key.bin")))
    }
}
