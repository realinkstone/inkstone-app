package moe.boundless.data.sources.engine

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.js.JsRuntime
import moe.boundless.core.testing.FakeJsRuntime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class OutboxPumpTest {
    @Test
    fun `a drain of an empty outbox is no messages`() {
        assertEquals(emptyList(), decodeOutbox("[]"))
    }

    @Test
    fun `messages come back in the order they were sent`() {
        val messages = decodeOutbox("""[{"c":"console","p":{"text":"a"}},{"c":"request","p":{"id":1}},{"c":"timer","p":{"id":2,"ms":5}}]""")

        assertEquals(listOf("console", "request", "timer"), messages.map { it.channel })
        assertEquals(JsonPrimitive(1), messages[1].payload["id"])
    }

    @Test
    fun `an entry that is not a channel and an object payload is skipped and the rest are kept`() {
        val messages =
            decodeOutbox(
                """[5,"x",{"c":"a"},{"c":"b","p":5},{"c":7,"p":{}},{"p":{}},{"c":"kept","p":{}},{"c":"arr","p":[1]}]""",
            )

        assertEquals(listOf("kept"), messages.map { it.channel })
    }

    @Test
    fun `text that is not a JSON array is no messages`() {
        for (text in listOf("", "null", "{}", "\"x\"", "[", "undefined")) assertEquals(emptyList(), decodeOutbox(text), text)
    }

    private fun pumpOver(
        runtime: FakeJsRuntime,
        seen: MutableList<HostMessage>,
        fail: Boolean = false,
    ) = OutboxPump(runtime) {
        seen += it
        if (fail && it.channel == "bad") error("boom")
    }

    @Test
    fun `nothing is evaluated once the pump is closed`() =
        runTest {
            val inner = FakeJsRuntime()
            var attempts = 0
            val runtime =
                object : JsRuntime {
                    override suspend fun evaluate(
                        script: String,
                        sourceName: String,
                    ): Outcome<String?> {
                        attempts++
                        return inner.evaluate(script, sourceName)
                    }

                    override suspend fun close() = inner.close()
                }
            val pump = OutboxPump(runtime) {}
            pump.run("early()")
            val before = attempts

            pump.close()
            val late = pump.run("late()")

            assertTrue(inner.isClosed)
            assertIs<Outcome.Failure>(late)
            assertEquals(before, attempts)
        }

    @Test
    fun `run evaluates the script then reads the outbox and hands over each message`() =
        runTest {
            val runtime =
                FakeJsRuntime { script ->
                    if (script ==
                        EnginePrelude.DRAIN
                    ) {
                        Outcome.Success("""[{"c":"a","p":{}},{"c":"b","p":{}}]""")
                    } else {
                        Outcome.Success("result")
                    }
                }
            val seen = mutableListOf<HostMessage>()

            val outcome = pumpOver(runtime, seen).run("go()")

            assertEquals(Outcome.Success("result"), outcome)
            assertEquals(listOf("go()", EnginePrelude.DRAIN), runtime.evaluated)
            assertEquals(listOf("a", "b"), seen.map { it.channel })
        }

    @Test
    fun `a script that fails still has its outbox read`() =
        runTest {
            val runtime =
                FakeJsRuntime { script ->
                    if (script ==
                        EnginePrelude.DRAIN
                    ) {
                        Outcome.Success("""[{"c":"a","p":{}}]""")
                    } else {
                        Outcome.Failure(AppError.Source("threw"))
                    }
                }
            val seen = mutableListOf<HostMessage>()

            val outcome = pumpOver(runtime, seen).run("go()")

            assertEquals(Outcome.Failure(AppError.Source("threw")), outcome)
            assertEquals(listOf("a"), seen.map { it.channel })
        }

    @Test
    fun `a closed runtime hands over nothing and does not throw`() =
        runTest {
            val runtime = FakeJsRuntime()
            runtime.close()
            val seen = mutableListOf<HostMessage>()

            val outcome = pumpOver(runtime, seen).run("go()")

            assertTrue(outcome is Outcome.Failure)
            assertEquals(emptyList(), seen)
        }

    @Test
    fun `a message that breaks the dispatcher does not cost the ones behind it`() =
        runTest {
            val runtime =
                FakeJsRuntime { script ->
                    if (script ==
                        EnginePrelude.DRAIN
                    ) {
                        Outcome.Success("""[{"c":"bad","p":{}},{"c":"good","p":{}}]""")
                    } else {
                        Outcome.Success(null)
                    }
                }
            val seen = mutableListOf<HostMessage>()

            pumpOver(runtime, seen, fail = true).run("go()")

            assertEquals(listOf("bad", "good"), seen.map { it.channel })
        }

    @Test
    fun `cancellation inside the dispatcher is not swallowed`() =
        runTest {
            val runtime =
                FakeJsRuntime { script ->
                    if (script == EnginePrelude.DRAIN) Outcome.Success("""[{"c":"a","p":{}}]""") else Outcome.Success(null)
                }
            val pump = OutboxPump(runtime) { throw kotlinx.coroutines.CancellationException("stop") }

            assertFailsWith<kotlinx.coroutines.CancellationException> { pump.run("go()") }
        }
}
