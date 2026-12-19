package moe.boundless.kmp.reader.platform

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.reader.PerformanceTier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidReaderDeviceTest {
    private var facts =
        DeviceFacts(8L * 1024 * 1024 * 1024, lowRamDevice = false, batterySaver = false, screenWidthDp = 411, screenHeightDp = 891)

    private fun TestScope.device(probe: () -> Int? = { 8192 }) =
        AndroidReaderDevice({
            facts
        }, GlTextureLimit(StandardTestDispatcher(testScheduler), probe), lazy { error("not used") }, CoroutineScope(Job()))

    @Test
    fun `android offers the volume keys`() =
        runTest {
            assertTrue(device().supportsVolumeKeys)
        }

    @Test
    fun `e-ink can exist here a rotation lock means something and there is no pointer selection`() =
        runTest {
            val device = device()
            assertTrue(device.supportsEink)
            assertFalse(device.rotationLockIgnored)
            assertFalse(device.selectsWithPointer)
        }

    @Test
    fun `the tier follows battery saver as it changes`() =
        runTest {
            val device = device()
            assertEquals(PerformanceTier.Standard, device.tier)

            facts = facts.copy(batterySaver = true)

            assertEquals(PerformanceTier.Light, device.tier)
        }

    @Test
    fun `the large window follows the window size`() =
        runTest {
            val device = device()
            assertFalse(device.isLargeWindow)

            facts = facts.copy(screenWidthDp = 1280, screenHeightDp = 800)

            assertTrue(device.isLargeWindow)
        }

    @Test
    fun `the texture side is the floor until the probe answers and then the real number`() =
        runTest {
            val device = device { 16384 }
            assertEquals(4096, device.maxTextureSide)

            advanceUntilIdle()

            assertEquals(16384, device.maxTextureSide)
        }
}
