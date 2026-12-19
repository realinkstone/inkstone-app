package moe.boundless.feature.backup.icloud

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class SyncPacerTest {
    private var now = 1_000L
    private val pacer = SyncPacer(gap = 60.seconds, now = { now })

    @Test
    fun `the first run goes at once`() {
        assertTrue(pacer.isOpen())
        assertEquals(0L, pacer.waitMillis())
    }

    @Test
    fun `a run too soon waits out the rest of the minute`() {
        pacer.ran()
        now += 20_000

        assertFalse(pacer.isOpen())
        assertEquals(40_000L, pacer.waitMillis())
    }

    @Test
    fun `after the minute it is open again`() {
        pacer.ran()
        now += 60_000

        assertTrue(pacer.isOpen())
        assertEquals(0L, pacer.waitMillis())
    }

    @Test
    fun `a run restarts the minute`() {
        pacer.ran()
        now += 70_000
        pacer.ran()
        now += 10_000

        assertEquals(50_000L, pacer.waitMillis())
    }
}
