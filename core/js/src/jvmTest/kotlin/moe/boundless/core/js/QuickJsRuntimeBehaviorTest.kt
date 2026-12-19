package moe.boundless.core.js

import com.dokar.quickjs.QuickJsException
import com.dokar.quickjs.QuickJsInterruptedException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The runtime's own logic, against engines that misbehave on purpose. */
class QuickJsRuntimeBehaviorTest {
    private fun runtimeOf(engine: QuickJsEngine) = QuickJsRuntime(engine, newScriptDispatcher())

    private suspend fun QuickJsRuntime.text(script: String = "x"): String? = assertIs<Outcome.Success<String?>>(evaluate(script)).value

    private suspend fun QuickJsRuntime.failure(script: String = "x"): AppError = assertIs<Outcome.Failure>(evaluate(script)).error

    @Test
    fun `a script runs on its own daemon thread and not on the caller`() =
        runBlocking<Unit> {
            val engine = ScriptedEngine()
            val runtime = runtimeOf(engine)

            runtime.evaluate("1")

            val thread = engine.threads.single()
            assertEquals("boundless-js", thread.name)
            assertTrue(thread.isDaemon)
            assertNotEquals(Thread.currentThread(), thread)
            runtime.close()
        }

    @Test
    fun `completion values read like JavaScript text`() =
        runBlocking<Unit> {
            val cases =
                listOf<Pair<Any?, String?>>(
                    null to null,
                    "text" to "text",
                    true to "true",
                    false to "false",
                    7 to "7",
                    7L to "7",
                    3.0 to "3",
                    0.5 to "0.5",
                    1.0E21 to "1e+21",
                    -0.0 to "0",
                    Double.NaN to "NaN",
                    listOf(1, listOf(2, 3), null) to "1,2,3,",
                    emptyList<Int>() to "",
                    mapOf("a" to 1) to "[object Object]",
                    Any() to "[object Object]",
                    QuickJsException("Error: x\n    at <eval> (a.js:1:1)\n") to "Error: x",
                )
            for ((value, expected) in cases) {
                val runtime = runtimeOf(ScriptedEngine(onEvaluate = { _, _ -> value }))

                assertEquals(expected, runtime.text(), "for $value")
                runtime.close()
            }
        }

    @Test
    fun `an array nested far past any real use still reads without overflowing`() =
        runBlocking<Unit> {
            var nested: Any? = 1
            repeat(5000) { nested = listOf(nested) }
            val runtime = runtimeOf(ScriptedEngine(onEvaluate = { _, _ -> nested }))

            assertIs<Outcome.Success<String?>>(runtime.evaluate("x"))
            runtime.close()
        }

    @Test
    fun `engine errors become script failures with clean text`() =
        runBlocking<Unit> {
            val cases =
                listOf<Pair<Throwable, String>>(
                    QuickJsException("Error: boom\n    at <eval> (script.js:1:16)\n") to "boom",
                    QuickJsException("com.dokar.quickjs.binding.JsObject@3775dae2") to "[object Object]",
                    QuickJsException("") to "The script failed.",
                    QuickJsInterruptedException("interrupted") to "too long",
                    IllegalStateException("engine is closed") to "engine is closed",
                    OutOfMemoryError() to "more text than the app can hold",
                )
            for ((thrown, expected) in cases) {
                val runtime = runtimeOf(ScriptedEngine(onEvaluate = { _, _ -> throw thrown }))

                val error = assertIs<AppError.Source>(runtime.failure())

                assertTrue(expected in error.message, "${error.message} should mention $expected")
                assertTrue("com.dokar" !in error.message)
                runtime.close()
            }
        }

    @Test
    fun `cancellation from the engine is not turned into a failure`() =
        runBlocking<Unit> {
            val runtime = runtimeOf(ScriptedEngine(onEvaluate = { _, _ -> throw CancellationException("stop") }))

            assertFailsWith<CancellationException> { runtime.evaluate("x") }
            runtime.close()
        }

    @Test
    fun `callers never overlap inside the engine`() =
        runBlocking<Unit> {
            val active = AtomicInteger()
            val widest = AtomicInteger()
            val engine =
                ScriptedEngine(
                    onEvaluate = { _, _ ->
                        widest.accumulateAndGet(active.incrementAndGet()) { a, b -> maxOf(a, b) }
                        delay(2)
                        active.decrementAndGet()
                        "ok"
                    },
                )
            val runtime = runtimeOf(engine)

            withContext(Dispatchers.Default) { List(30) { async { runtime.evaluate("x") } }.awaitAll() }

            assertEquals(1, widest.get())
            assertEquals(30, engine.scripts.size)
            runtime.close()
        }

    @Test
    fun `closing twice closes the engine once and later evaluations never reach it`() =
        runBlocking<Unit> {
            val engine = ScriptedEngine()
            val runtime = runtimeOf(engine)

            runtime.close()
            runtime.close()
            val error = assertIs<AppError.Source>(runtime.failure())

            assertEquals(1, engine.closes)
            assertTrue("closed" in error.message)
            assertTrue(engine.scripts.isEmpty())
        }

    @Test
    fun `an engine that refuses to close does not make close fail`() =
        runBlocking<Unit> {
            val engine = ScriptedEngine(onClose = { throw IllegalStateException("reference leak") })
            val runtime = runtimeOf(engine)

            runtime.close()

            assertEquals(1, engine.closes)
            assertIs<AppError.Source>(runtime.failure())
        }

    @Test
    fun `the engine is still closed when the caller of close gave up waiting`() =
        runBlocking<Unit> {
            val entered = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val engine =
                ScriptedEngine(
                    onEvaluate = { _, _ ->
                        entered.complete(Unit)
                        gate.await()
                        "late"
                    },
                )
            val runtime = runtimeOf(engine)
            val running = async(Dispatchers.Default) { runtime.evaluate("slow") }
            withTimeout(10_000) { entered.await() }

            val closer = launch(Dispatchers.Default) { runtime.close() }
            delay(50)
            closer.cancelAndJoin()
            assertEquals(0, engine.closes)
            gate.complete(Unit)

            assertEquals("late", assertIs<Outcome.Success<String?>>(running.await()).value)
            assertTrue(engine.awaitClosed())
            assertEquals(1, engine.closes)
        }
}
