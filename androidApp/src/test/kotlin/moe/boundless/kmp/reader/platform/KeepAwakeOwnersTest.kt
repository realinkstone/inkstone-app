package moe.boundless.kmp.reader.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class KeepAwakeOwnersTest {
    private val owners = KeepAwakeOwners()

    @Test
    fun `nobody holds it at first`() {
        assertFalse(owners.held)
    }

    @Test
    fun `the lock is held while any owner holds it`() {
        assertTrue(owners.acquire("reader:1"))
        assertTrue(owners.acquire("reader:2"))

        assertTrue(owners.release("reader:1"))
        assertFalse(owners.release("reader:2"))
    }

    @Test
    fun `an owner asking twice is still one owner`() {
        owners.acquire("reader:1")
        owners.acquire("reader:1")

        assertFalse(owners.release("reader:1"))
    }

    @Test
    fun `releasing a token that was never held changes nothing`() {
        owners.acquire("reader:1")

        assertTrue(owners.release("reader:9"))
        assertTrue(owners.held)
    }

    @Test
    fun `two surfaces get two tokens`() {
        assertNotEquals(ownerToken(RecordingWindowSurface()), ownerToken(RecordingWindowSurface()))
        assertEquals("reader:", ownerToken(Any()).take(7))
    }
}
