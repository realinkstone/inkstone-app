package moe.boundless.core.common

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppForegroundTest {
    @Test
    fun `there is spare time only in front with nothing open`() =
        runTest {
            val app = AppForeground()
            assertTrue(app.isSpare.first())
            app.absorbed()
            assertFalse(app.isSpare.first())
            app.released()
            assertTrue(app.isSpare.first())
            app.set(false)
            assertFalse(app.isSpare.first())
        }

    @Test
    fun `one chapter opening as another closes stays held`() =
        runTest {
            val app = AppForeground()
            app.absorbed()
            app.absorbed()
            app.released()
            assertFalse(app.isSpare.first())
            app.released()
            assertTrue(app.isSpare.first())
        }

    @Test
    fun `a release too many does not hide the next reader`() =
        runTest {
            val app = AppForeground()
            app.released()
            app.absorbed()
            assertFalse(app.isSpare.first())
        }
}
