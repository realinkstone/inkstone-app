package moe.boundless.kmp.library.updatespage

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class NotificationAskTest {
    /** Records the order of the calls, and keeps the flag the way the preferences do. */
    private class FakeAsk(
        private val log: MutableList<String>,
        var asked: Boolean = false,
    ) : NotificationAsk {
        override fun askedBefore(): Boolean {
            log += "read"
            return asked
        }

        override fun markAsked() {
            log += "mark"
            asked = true
        }
    }

    private class Rig(
        val log: MutableList<String> = mutableListOf(),
        asked: Boolean = false,
    ) {
        val ask = FakeAsk(log, asked)
    }

    private suspend fun TestScope.askOnce(
        rig: Rig,
        sdkInt: Int = 34,
        canPost: Boolean = false,
    ) = askForNotificationsOnce(
        sdkInt = sdkInt,
        canPost = {
            rig.log += "can post"
            canPost
        },
        ask = rig.ask,
        io = StandardTestDispatcher(testScheduler),
        request = { rig.log += "request" },
    )

    @Test
    fun `the first ask reads the flag then marks it and then shows the request`() =
        runTest {
            val rig = Rig()
            askOnce(rig)
            assertEquals(listOf("read", "can post", "mark", "request"), rig.log)
        }

    @Test
    fun `a second ask after the first shows nothing`() =
        runTest {
            val rig = Rig()
            askOnce(rig)
            rig.log.clear()
            askOnce(rig)
            assertEquals(listOf("read", "can post"), rig.log)
        }

    @Test
    fun `a request that was shown in an earlier run is not shown again`() =
        runTest {
            val rig = Rig(asked = true)
            askOnce(rig)
            assertEquals(listOf("read", "can post"), rig.log)
        }

    @Test
    fun `nothing is asked while notifications are already on`() =
        runTest {
            val rig = Rig()
            askOnce(rig, canPost = true)
            assertEquals(listOf("read", "can post"), rig.log)
            assertFalse(rig.ask.asked)
        }

    @Test
    fun `nothing is asked before Android 13 and the flag stays free for a later upgrade`() =
        runTest {
            val rig = Rig()
            askOnce(rig, sdkInt = 32)
            assertEquals(listOf("read", "can post"), rig.log)
            assertFalse(rig.ask.asked)
        }

    @Test
    fun `the request is shown on Android 13`() =
        runTest {
            val rig = Rig()
            askOnce(rig, sdkInt = 33)
            assertEquals(listOf("read", "can post", "mark", "request"), rig.log)
        }
}
