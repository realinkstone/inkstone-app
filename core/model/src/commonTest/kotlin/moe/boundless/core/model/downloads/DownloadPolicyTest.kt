package moe.boundless.core.model.downloads

import moe.boundless.core.model.reader.NetworkClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class DownloadPolicyTest {
    private fun gate(
        policy: MeteredPolicy = MeteredPolicy.Allow,
        trigger: DownloadTrigger = DownloadTrigger.Manual,
        network: NetworkClass = NetworkClass.Wifi,
        wifiOnly: Boolean = false,
        session: Boolean = false,
    ) = DownloadPolicy.gate(policy, trigger, network, wifiOnly, session)

    @Test
    fun `wifi and unknown links always pass`() {
        for (network in listOf(NetworkClass.Wifi, NetworkClass.Ethernet, NetworkClass.Other, NetworkClass.None)) {
            for (policy in MeteredPolicy.entries) assertEquals(DownloadGate.Allow, gate(policy = policy, network = network))
        }
    }

    @Test
    fun `cellular follows the policy`() {
        assertEquals(DownloadGate.Allow, gate(MeteredPolicy.Allow, network = NetworkClass.Cellular))
        assertEquals(DownloadGate.AskCellular, gate(MeteredPolicy.Ask, network = NetworkClass.Cellular))
        assertEquals(DownloadGate.BlockedCellular, gate(MeteredPolicy.Never, network = NetworkClass.Cellular))
    }

    @Test
    fun `the session override answers an ask and nothing else`() {
        assertEquals(DownloadGate.Allow, gate(MeteredPolicy.Ask, network = NetworkClass.Cellular, session = true))
        assertEquals(DownloadGate.BlockedCellular, gate(MeteredPolicy.Never, network = NetworkClass.Cellular, session = true))
    }

    @Test
    fun `wifi only holds an automatic download on cellular and offline but not a manual one`() {
        assertEquals(
            DownloadGate.BlockedWifiOnly,
            gate(trigger = DownloadTrigger.Automatic, network = NetworkClass.Cellular, wifiOnly = true),
        )
        assertEquals(DownloadGate.BlockedWifiOnly, gate(trigger = DownloadTrigger.Automatic, network = NetworkClass.None, wifiOnly = true))
        assertEquals(DownloadGate.Allow, gate(trigger = DownloadTrigger.Automatic, network = NetworkClass.Other, wifiOnly = true))
        assertEquals(DownloadGate.Allow, gate(trigger = DownloadTrigger.Manual, network = NetworkClass.Wifi, wifiOnly = true))
    }

    @Test
    fun `wifi only wins over the cellular policy`() {
        val held = gate(MeteredPolicy.Allow, DownloadTrigger.Automatic, NetworkClass.Cellular, wifiOnly = true)

        assertEquals(DownloadGate.BlockedWifiOnly, held)
    }

    @Test
    fun `the strongest hold is the one the reader can answer first`() {
        assertEquals(
            DownloadGate.AskCellular,
            DownloadPolicy.strongestHold(listOf(DownloadGate.BlockedWifiOnly, DownloadGate.AskCellular, DownloadGate.BlockedCellular)),
        )
        assertEquals(
            DownloadGate.BlockedCellular,
            DownloadPolicy.strongestHold(listOf(DownloadGate.BlockedWifiOnly, DownloadGate.BlockedCellular)),
        )
        assertEquals(DownloadGate.Allow, DownloadPolicy.strongestHold(emptyList()))
    }

    @Test
    fun `the retry wait doubles from the base and stops at a minute`() {
        val base = 2.seconds

        assertEquals(2.seconds, DownloadPolicy.retryDelay(1, base))
        assertEquals(4.seconds, DownloadPolicy.retryDelay(2, base))
        assertEquals(8.seconds, DownloadPolicy.retryDelay(3, base))
        assertEquals(60.seconds, DownloadPolicy.retryDelay(10, base))
        assertEquals(60.seconds, DownloadPolicy.retryDelay(40, base))
    }

    @Test
    fun `a server retry after wins and is capped at two minutes`() {
        assertEquals(30.seconds, DownloadPolicy.retryDelay(1, 2.seconds, 30.seconds))
        assertEquals(120.seconds, DownloadPolicy.retryDelay(1, 2.seconds, 900.seconds))
    }

    @Test
    fun `a failure with no response a 408 a 429 and a 5xx are retried and other statuses are not`() {
        assertTrue(DownloadPolicy.isRetryable(null))
        assertTrue(DownloadPolicy.isRetryable(408))
        assertTrue(DownloadPolicy.isRetryable(429))
        assertTrue(DownloadPolicy.isRetryable(500))
        assertTrue(DownloadPolicy.isRetryable(503))
        assertFalse(DownloadPolicy.isRetryable(404))
        assertFalse(DownloadPolicy.isRetryable(403))
        assertFalse(DownloadPolicy.isRetryable(401))
        assertFalse(DownloadPolicy.isRetryable(410))
        assertFalse(DownloadPolicy.isRetryable(200))
    }

    @Test
    fun `the automatic retries wait a minute then five then fifteen then an hour then three then six`() {
        assertEquals(1.minutes, DownloadPolicy.autoRetryDelay(1))
        assertEquals(5.minutes, DownloadPolicy.autoRetryDelay(2))
        assertEquals(15.minutes, DownloadPolicy.autoRetryDelay(3))
        assertEquals(1.hours, DownloadPolicy.autoRetryDelay(4))
        assertEquals(3.hours, DownloadPolicy.autoRetryDelay(5))
        assertEquals(6.hours, DownloadPolicy.autoRetryDelay(6))
    }

    @Test
    fun `every automatic retry after the sixth waits the longest wait`() {
        assertEquals(6.hours, DownloadPolicy.autoRetryDelay(7))
        assertEquals(6.hours, DownloadPolicy.autoRetryDelay(10))
        assertEquals(6.hours, DownloadPolicy.autoRetryDelay(500))
        assertEquals(DownloadPolicy.MAX_AUTO_RETRY_DELAY, DownloadPolicy.autoRetryDelay(10))
    }

    @Test
    fun `an automatic retry number below one waits like the first`() {
        assertEquals(1.minutes, DownloadPolicy.autoRetryDelay(0))
        assertEquals(1.minutes, DownloadPolicy.autoRetryDelay(-3))
    }

    @Test
    fun `the waits grow with every automatic retry`() {
        val waits = (1..10).map { DownloadPolicy.autoRetryDelay(it) }

        assertEquals(waits.sorted(), waits)
    }

    @Test
    fun `a chapter that failed for the first time waits a minute for its first retry`() {
        val plan = DownloadPolicy.autoRetryPlan(attemptsSoFar = 0, attemptLimit = 3, nowEpochMillis = 1_000L)

        assertEquals(AutoRetryPlan.Wait(1, 61_000L), plan)
    }

    @Test
    fun `each failed retry schedules the next one later until the attempts are spent`() {
        val now = 10_000L

        assertEquals(AutoRetryPlan.Wait(2, now + 5 * 60_000L), DownloadPolicy.autoRetryPlan(1, 3, now))
        assertEquals(AutoRetryPlan.Wait(3, now + 15 * 60_000L), DownloadPolicy.autoRetryPlan(2, 3, now))
        assertEquals(AutoRetryPlan.GiveUp(3), DownloadPolicy.autoRetryPlan(3, 3, now))
    }

    @Test
    fun `one attempt allowed means one retry and then giving up`() {
        assertEquals(AutoRetryPlan.Wait(1, 60_000L), DownloadPolicy.autoRetryPlan(0, 1, 0L))
        assertEquals(AutoRetryPlan.GiveUp(1), DownloadPolicy.autoRetryPlan(1, 1, 0L))
    }

    @Test
    fun `ten attempts allowed reach the longest wait and then give up`() {
        val waits = (0 until 10).map { (DownloadPolicy.autoRetryPlan(it, 10, 0L) as AutoRetryPlan.Wait).atEpochMillis }

        assertEquals(10, waits.size)
        assertEquals(6.hours.inWholeMilliseconds, waits.last())
        assertEquals(AutoRetryPlan.GiveUp(10), DownloadPolicy.autoRetryPlan(10, 10, 0L))
    }

    @Test
    fun `lowering the limit below the retries already made gives up at once`() {
        assertEquals(AutoRetryPlan.GiveUp(4), DownloadPolicy.autoRetryPlan(4, 2, 0L))
    }

    @Test
    fun `a failure with no link spends no attempt and waits for the link`() {
        assertEquals(AutoRetryPlan.Wait(1, 5_000L), DownloadPolicy.autoRetryPlan(0, 3, 5_000L, offline = true))
        assertEquals(AutoRetryPlan.Wait(2, 5_000L), DownloadPolicy.autoRetryPlan(2, 3, 5_000L, offline = true))
        assertEquals(AutoRetryPlan.Wait(3, 5_000L), DownloadPolicy.autoRetryPlan(3, 3, 5_000L, offline = true))
    }

    @Test
    fun `retry after reads seconds`() {
        assertEquals(7.seconds, DownloadPolicy.parseRetryAfter("7", 0L))
        assertEquals(120.seconds, DownloadPolicy.parseRetryAfter("100000", 0L))
        assertEquals(Duration.ZERO, DownloadPolicy.parseRetryAfter("-5", 0L))
    }

    @Test
    fun `retry after reads an http date against now`() {
        // Sun, 06 Nov 1994 08:49:37 GMT is 784111777 seconds after the epoch.
        val date = "Sun, 06 Nov 1994 08:49:37 GMT"
        val now = 784_111_777_000L - 45_000L

        assertEquals(45.seconds, DownloadPolicy.parseRetryAfter(date, now))
        assertEquals(Duration.ZERO, DownloadPolicy.parseRetryAfter(date, 784_111_777_000L + 1L))
        assertEquals(120.seconds, DownloadPolicy.parseRetryAfter(date, 0L))
        assertEquals(500.milliseconds, DownloadPolicy.parseRetryAfter(date, 784_111_777_000L - 500L))
    }

    @Test
    fun `retry after that is missing or unreadable is null`() {
        assertNull(DownloadPolicy.parseRetryAfter(null, 0L))
        assertNull(DownloadPolicy.parseRetryAfter("  ", 0L))
        assertNull(DownloadPolicy.parseRetryAfter("soon", 0L))
        assertNull(DownloadPolicy.parseRetryAfter("Sun, 99 Foo 1994 08:49:37 GMT", 0L))
    }
}
