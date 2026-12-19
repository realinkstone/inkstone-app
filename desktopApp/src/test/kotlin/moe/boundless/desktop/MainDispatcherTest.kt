package moe.boundless.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals

/** The state holders launch on `Dispatchers.Main`. In the installed app nothing sets it, so the Swing dispatcher must be there. */
class MainDispatcherTest {
    @Test
    fun `the main dispatcher exists without a test setting it`() =
        runBlocking {
            assertEquals(42, withContext(Dispatchers.Main) { 42 })
        }
}
