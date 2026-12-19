package moe.boundless.data.library

import moe.boundless.core.model.security.TitleSafety
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IncognitoSessionTest {
    private val session = MemoryIncognitoSession()

    @Test
    fun `it starts off and the switch turns it on and off`() {
        assertFalse(session.active.value)
        session.set(true)
        assertTrue(session.active.value)
        session.set(false)
        assertFalse(session.active.value)
    }

    @Test
    fun `a lease turns it on with its reason and ending it turns it off`() {
        val lease = session.acquireLease("it is rated Mature")
        assertTrue(session.active.value)
        assertEquals("it is rated Mature", session.leaseReason.value)
        session.releaseLease(lease)
        assertFalse(session.active.value)
        assertNull(session.leaseReason.value)
    }

    @Test
    fun `switching off while a lease is held opts the reading out and on opts it back in`() {
        session.acquireLease("because")
        session.set(false)
        assertFalse(session.active.value)
        assertNull(session.leaseReason.value)
        session.set(true)
        assertTrue(session.active.value)
        assertEquals("because", session.leaseReason.value)
    }

    @Test
    fun `the switch on beside a lease shows no lease reason because the reader chose it`() {
        session.set(true)
        session.acquireLease("because")
        assertTrue(session.active.value)
        assertNull(session.leaseReason.value)
    }

    @Test
    fun `an opt out ends with the lease so the next lease starts opted in`() {
        val first = session.acquireLease("one")
        session.set(false)
        session.releaseLease(first)
        session.acquireLease("two")
        assertTrue(session.active.value)
        assertEquals("two", session.leaseReason.value)
    }

    @Test
    fun `releasing a lease twice does nothing the second time`() {
        val lease = session.acquireLease("one")
        session.acquireLease("two")
        session.releaseLease(lease)
        session.releaseLease(lease)
        assertTrue(session.active.value)
        assertEquals("two", session.leaseReason.value)
    }

    @Test
    fun `the ask answer of a title is remembered for the launch`() {
        assertNull(session.askAnswerFor("src|m1"))
        session.rememberAskAnswer("src|m1", true)
        session.rememberAskAnswer("src|m2", false)
        assertEquals(true, session.askAnswerFor("src|m1"))
        assertEquals(false, session.askAnswerFor("src|m2"))
    }

    @Test
    fun `open readers hold the strictest safety`() {
        val safety = MemoryOpenReaderSafety()
        assertNull(safety.strictest.value)
        val safe = safety.hold(TitleSafety.Safe)
        val mature = safety.hold(TitleSafety.Mature)
        assertEquals(TitleSafety.Mature, safety.strictest.value)
        safety.release(mature)
        assertEquals(TitleSafety.Safe, safety.strictest.value)
        safety.release(safe)
        assertNull(safety.strictest.value)
    }
}
