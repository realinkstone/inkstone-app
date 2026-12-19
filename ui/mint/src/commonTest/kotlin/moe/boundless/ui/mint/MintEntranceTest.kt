package moe.boundless.ui.mint

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MintEntranceTest {
    @Test
    fun `the first item does not wait`() {
        assertEquals(0, EntranceRules.delayMs(0))
    }

    @Test
    fun `each item after the first waits one more step`() {
        assertEquals(EntranceRules.STAGGER_MS, EntranceRules.delayMs(1))
        assertEquals(3 * EntranceRules.STAGGER_MS, EntranceRules.delayMs(3))
    }

    @Test
    fun `the wait stops growing at the cap`() {
        val capped = EntranceRules.MAX_STEPS * EntranceRules.STAGGER_MS
        assertEquals(capped, EntranceRules.delayMs(EntranceRules.MAX_STEPS))
        assertEquals(capped, EntranceRules.delayMs(500))
    }

    @Test
    fun `a place before the first does not wait either`() {
        assertEquals(0, EntranceRules.delayMs(-4))
    }

    @Test
    fun `a key plays its entrance once`() {
        val entrances = Entrances()
        assertTrue(entrances.claim("row:a"))
        assertFalse(entrances.claim("row:a"))
    }

    @Test
    fun `two keys play their own entrances`() {
        val entrances = Entrances()
        assertTrue(entrances.claim("row:a"))
        assertTrue(entrances.claim("row:b"))
    }

    @Test
    fun `a settled page plays nothing new`() {
        val entrances = Entrances()
        assertTrue(entrances.claim("card:a"))
        entrances.settle()
        assertFalse(entrances.claim("card:b"))
        assertFalse(entrances.claim("card:a"))
    }
}
