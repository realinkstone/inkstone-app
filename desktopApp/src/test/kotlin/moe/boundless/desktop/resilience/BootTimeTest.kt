package moe.boundless.desktop.resilience

import java.lang.management.ManagementFactory
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BootTimeTest {
    private val onWindows = System.getProperty("os.name").orEmpty().startsWith("Windows")

    @Test
    fun `the last start of Windows is before this process and not in the future`() {
        if (!onWindows) {
            assertNull(BootTime.lastBoot())
            return
        }
        val boot = assertNotNull(BootTime.lastBoot())
        val jvm = Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean().startTime)

        assertTrue(boot.isBefore(jvm), "Windows started at $boot, this JVM at $jvm")
        assertTrue(Duration.between(boot, Instant.now()) < Duration.ofDays(MAX_UPTIME_DAYS), "$boot is more than a year ago")
    }

    @Test
    fun `the answer follows the clock it is given`() {
        if (!onWindows) return
        val now = Instant.now()

        val later = assertNotNull(BootTime.lastBoot(now.plusSeconds(3600)))
        val earlier = assertNotNull(BootTime.lastBoot(now))

        assertTrue(Duration.between(earlier, later).seconds in 3599..3601)
    }

    private companion object {
        const val MAX_UPTIME_DAYS = 400L
    }
}
