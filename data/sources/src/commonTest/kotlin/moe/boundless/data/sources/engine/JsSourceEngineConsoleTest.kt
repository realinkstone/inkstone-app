package moe.boundless.data.sources.engine

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.LogLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

/** The console relay: the platform sink, the error log and the 50 a minute cap. */
@OptIn(ExperimentalCoroutinesApi::class)
class JsSourceEngineConsoleTest {
    private fun log(
        h: EngineHarness,
        level: String,
        text: String,
    ) = h.js.send(HostChannels.CONSOLE, obj("level" to JsonPrimitive(level), "text" to JsonPrimitive(text)))

    @Test
    fun `every console level reaches the platform sink and only warn and error reach the error log`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = {
                for (level in listOf("log", "info", "debug", "warn", "error")) log(h, level, "line $level")
                h.js.returned(it.callId, null)
            }

            callOnce(h.loadOk())

            assertEquals(
                listOf(ConsoleLevel.Log, ConsoleLevel.Info, ConsoleLevel.Debug, ConsoleLevel.Warn, ConsoleLevel.Error),
                h.console.lines.map { it.level },
            )
            assertEquals(
                listOf("Ext Source: line warn" to LogLevel.Warning, "Ext Source: line error" to LogLevel.Warning),
                h.log.entries.map { it.message to it.level },
            )
        }

    @Test
    fun `an unknown console level is a plain log line`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = {
                log(h, "trace", "x")
                h.js.returned(it.callId, null)
            }

            callOnce(h.loadOk())

            assertEquals(listOf(ConsoleLevel.Log), h.console.lines.map { it.level })
            assertEquals(emptyList(), h.log.entries)
        }

    @Test
    fun `at most 50 console problems a minute reach the error log and the window then moves on`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = { call ->
                when (call.callId) {
                    1L -> repeat(60) { log(h, "error", "line $it") }
                    2L -> repeat(3) { log(h, "warn", "late $it") }
                    else -> repeat(3) { log(h, "warn", "after $it") }
                }
                h.js.returned(call.callId, null)
            }
            val engine = h.loadOk()
            callOnce(engine)
            assertEquals(50, h.log.entries.size)
            assertEquals(
                "Ext Source: line 49",
                h.log.entries
                    .last()
                    .message,
            )

            h.clock.advance(59.seconds)
            callOnce(engine)
            assertEquals(50, h.log.entries.size)

            h.clock.advance(1.seconds)
            callOnce(engine)
            assertEquals(53, h.log.entries.size)
            assertEquals(
                "Ext Source: after 2",
                h.log.entries
                    .last()
                    .message,
            )
            assertEquals(60, h.console.lines.count { it.text.startsWith("line") })
        }

    @Test
    fun `a very long console line is trimmed in the error log but not in the platform log`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = {
                log(h, "error", "x".repeat(10_000))
                h.js.returned(it.callId, null)
            }

            callOnce(h.loadOk())

            assertEquals(
                "Ext Source: ".length + 2_000,
                h.log.entries
                    .single()
                    .message.length,
            )
            assertEquals(
                10_000,
                h.console.lines
                    .single()
                    .text.length,
            )
        }
}
