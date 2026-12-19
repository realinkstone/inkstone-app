package moe.boundless.core.security

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MacKeychainKeyProtectorTest {
    private class FakeKeychain : CommandRunner {
        var stored: String? = null
        var down = false

        override fun run(command: List<String>): String? {
            if (down) return null
            return when (command[1]) {
                "add-generic-password" -> {
                    stored = command[command.indexOf("-w") + 1]
                    ""
                }

                "find-generic-password" -> {
                    stored?.plus("\n")
                }

                else -> {
                    null
                }
            }
        }
    }

    @Test
    fun `a key sealed with the keychain comes back and is not the plain key`() {
        val keychain = FakeKeychain()
        val protector = MacKeychainKeyProtector(keychain)
        val plain = ByteArray(32) { it.toByte() }

        val wrapped = protector.protect(plain)

        assertFalse(wrapped.copyOfRange(wrapped.size - 32, wrapped.size).contentEquals(plain))
        assertContentEquals(plain, protector.unprotect(wrapped))
    }

    @Test
    fun `without the keychain a sealed key reads as lost, never as plain bytes`() {
        val keychain = FakeKeychain()
        val protector = MacKeychainKeyProtector(keychain)
        val wrapped = protector.protect(ByteArray(32) { 7 })
        keychain.down = true

        assertNull(protector.unprotect(wrapped))
    }

    @Test
    fun `a key an older build wrote in the clear is read and marked for rewrapping`() {
        val protector = MacKeychainKeyProtector(FakeKeychain())
        val old = ByteArray(32) { 9 }

        assertContentEquals(old, protector.unprotect(old))
        assertTrue(protector.needsRewrap(old))
        assertEquals(false, protector.needsRewrap(protector.protect(old)))
    }
}
