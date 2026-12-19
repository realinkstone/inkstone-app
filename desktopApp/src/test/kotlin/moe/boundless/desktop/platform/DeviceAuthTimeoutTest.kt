package moe.boundless.desktop.platform

import org.junit.Assume.assumeTrue
import kotlin.system.measureTimeMillis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeviceAuthTimeoutTest {
    private val unix = !System.getProperty("os.name").lowercase().contains("win")

    @Test
    fun `a stalled script is killed at the timeout and answers null`() {
        assumeTrue(unix)
        val process = ProcessBuilder("sh", "-c", "echo start; sleep 30").start()
        var result: String? = "unset"
        val took = measureTimeMillis { result = captureWithin(process, 1) }

        assertNull(result)
        assertTrue(took < 10_000, "waited $took ms")
        assertTrue(!process.isAlive || process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS))
    }

    @Test
    fun `a script that ends in time gives what it printed`() {
        assumeTrue(unix)
        val process = ProcessBuilder("sh", "-c", "echo RESULT=Verified").start()

        assertEquals("RESULT=Verified", captureWithin(process, 10)?.trim())
    }
}
