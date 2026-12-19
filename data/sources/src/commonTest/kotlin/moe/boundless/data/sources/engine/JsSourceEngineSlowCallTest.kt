package moe.boundless.data.sources.engine

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.LogLevel
import moe.boundless.data.sources.SourceLimits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** A call that takes long is said so in the Error Log, whatever way it ends. */
@OptIn(ExperimentalCoroutinesApi::class)
class JsSourceEngineSlowCallTest {
    @Test
    fun `a call that took twenty seconds is a warning of its source`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = {
                h.clock.advance(20.seconds)
                h.js.returned(it.callId, "[]")
            }
            val engine = h.loadOk()

            engine.call("getChapters", emptyList())

            val entry = h.log.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertEquals("ext", entry.source)
            assertTrue(entry.message.startsWith("A slow source call: getChapters took 20.0 s."), entry.message)
        }

    @Test
    fun `a quick call says nothing`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = {
                h.clock.advance(2.seconds)
                h.js.returned(it.callId, "[]")
            }
            val engine = h.loadOk()

            engine.call("getChapters", emptyList())

            assertTrue(h.log.entries.isEmpty())
        }

    @Test
    fun `a call that never answers is reported with the failure it ends in`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = { }
            val engine = h.loadOk()

            val call = async { engine.call("getChapters", emptyList()) }
            runCurrent()
            h.clock.advance(SourceLimits.engineCall)
            advanceTimeBy(SourceLimits.engineCall.inWholeMilliseconds + 1)
            call.await()

            val slow =
                h.log.entries
                    .filter { it.message.startsWith("A slow source call") }
                    .single()
            assertTrue(slow.message.startsWith("A slow source call: getChapters gave no answer after 270.0 s."), slow.message)
            assertTrue(h.log.entries.any { it.message.contains("no answer within 270 seconds") })
        }
}
