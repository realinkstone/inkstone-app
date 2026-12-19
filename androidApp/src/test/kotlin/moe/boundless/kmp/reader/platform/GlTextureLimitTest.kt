package moe.boundless.kmp.reader.platform

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class GlTextureLimitTest {
    private var probes = 0

    private fun TestScope.limit(probe: () -> Int?) =
        GlTextureLimit(StandardTestDispatcher(testScheduler)) {
            probes++
            probe()
        }

    @Test
    fun `before the probe answers it is the floor`() =
        runTest {
            assertEquals(4096, limit { 8192 }.maxSide)
        }

    @Test
    fun `the probed number is cached and the probe runs once`() =
        runTest {
            val limit = limit { 8192 }
            limit.maxSide
            advanceUntilIdle()

            assertEquals(8192, limit.maxSide)
            assertEquals(8192, limit.maxSide)
            assertEquals(1, probes)
        }

    @Test
    fun `a device that will not say gets the floor`() =
        runTest {
            val limit = limit { null }
            limit.maxSide
            advanceUntilIdle()

            assertEquals(4096, limit.maxSide)
        }

    @Test
    fun `a probe that fails gets the floor`() =
        runTest {
            val limit = limit { error("no EGL") }
            limit.maxSide
            advanceUntilIdle()

            assertEquals(4096, limit.maxSide)
        }

    @Test
    fun `a nonsense answer gets the floor`() =
        runTest {
            val limit = limit { 0 }
            limit.maxSide
            advanceUntilIdle()

            assertEquals(4096, limit.maxSide)
        }

    @Test
    fun `the floor is the one the reader contract names`() {
        assertEquals(moe.boundless.feature.reader.platform.ReaderDevice.DEFAULT_MAX_TEXTURE_SIDE, GlTextureLimit.FALLBACK)
    }
}
