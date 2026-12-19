package moe.boundless.core.security

import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

/** Windows DPAPI itself. It runs only on Windows, where the installer's build and CI run it; elsewhere it is skipped. */
class DpapiKeyProtectorTest {
    private fun onWindows() = assumeTrue(System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true))

    @Test
    fun `a wrapped key unwraps to the same bytes and is not the plain bytes`() {
        onWindows()
        val plain = ByteArray(32) { it.toByte() }

        val wrapped = DpapiKeyProtector().protect(plain)

        assertNotEquals(plain.toList(), wrapped.toList())
        assertContentEquals(plain, DpapiKeyProtector().unprotect(wrapped))
    }

    @Test
    fun `bytes that DPAPI did not wrap read as absent and do not throw`() {
        onWindows()

        assertNull(DpapiKeyProtector().unprotect(byteArrayOf(1, 2, 3, 4)))
    }
}
