package moe.boundless.core.common

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DetachedTest {
    @Test
    fun `a block that succeeds runs and reports nothing`() =
        runTest {
            val failures = mutableListOf<Exception>()
            var ran = false

            runDetached(onFailure = { failures += it }) { ran = true }

            assertTrue(ran)
            assertTrue(failures.isEmpty())
        }

    @Test
    fun `a block that fails reports the failure and returns normally`() =
        runTest {
            val failures = mutableListOf<Exception>()

            runDetached(onFailure = { failures += it }) { error("keystore locked") }

            assertEquals(listOf("keystore locked"), failures.map { it.message })
        }

    @Test
    fun `a cancelled block stays cancelled and reports nothing`() =
        runTest {
            val failures = mutableListOf<Exception>()

            assertFailsWith<CancellationException> {
                runDetached(onFailure = { failures += it }) { throw CancellationException("screen closed") }
            }

            assertTrue(failures.isEmpty())
        }

    @Test
    fun `an error is reported with its type and does not end the caller`() =
        runTest {
            val failures = mutableListOf<Exception>()

            runDetached(onFailure = { failures += it }) { throw AssertionError("heap gone") }

            assertEquals(listOf("AssertionError: heap gone"), failures.map { it.message })
        }
}
