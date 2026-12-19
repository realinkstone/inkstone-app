package moe.boundless.data.sources.install

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse

class LockedRestrictedContentGateTest {
    @Test
    fun `restricted content is locked`() =
        runTest {
            assertFalse(LockedRestrictedContentGate.isUnlocked())
        }

    @Test
    fun `it stays locked however often it is asked`() =
        runTest {
            repeat(3) { assertFalse(LockedRestrictedContentGate.isUnlocked()) }
        }
}
