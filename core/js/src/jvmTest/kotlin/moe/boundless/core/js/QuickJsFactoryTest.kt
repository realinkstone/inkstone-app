package moe.boundless.core.js

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class QuickJsFactoryTest {
    @Test
    fun `a native library that cannot load is a failure and not a crash`() =
        runBlocking<Unit> {
            val factory = QuickJsRuntimeFactory(Dispatchers.Default) { _, _ -> throw UnsatisfiedLinkError("no quickjs for this ABI") }

            val error = assertIs<AppError.Source>(assertIs<Outcome.Failure>(factory.create(JsRuntimeOptions())).error)

            assertTrue("could not start" in error.message)
            assertTrue("no quickjs for this ABI" in error.message)
        }

    @Test
    fun `an engine that refuses to open is a failure`() =
        runBlocking<Unit> {
            val factory = QuickJsRuntimeFactory(Dispatchers.Default) { _, _ -> throw IllegalStateException("no memory") }

            val error = assertIs<AppError.Source>(assertIs<Outcome.Failure>(factory.create(JsRuntimeOptions())).error)

            assertTrue("no memory" in error.message)
        }

    @Test
    fun `the options reach the engine and the engine reaches the runtime`() =
        runBlocking<Unit> {
            val seen = mutableListOf<JsRuntimeOptions>()
            val engine = ScriptedEngine(onEvaluate = { _, _ -> "alive" })
            val factory =
                QuickJsRuntimeFactory(Dispatchers.Default) { _, options ->
                    seen += options
                    engine
                }
            val options = JsRuntimeOptions(memoryLimitBytes = 1024, evaluationTimeoutMillis = 5)

            val runtime = assertIs<Outcome.Success<JsRuntime>>(factory.create(options)).value

            assertEquals(listOf(options), seen)
            assertEquals("alive", assertIs<Outcome.Success<String?>>(runtime.evaluate("x")).value)
            runtime.close()
        }

    @Test
    fun `a caller cancelled while the engine opens does not leak the engine`() =
        runBlocking<Unit> {
            val opening = CountDownLatch(1)
            val release = CountDownLatch(1)
            val engine = ScriptedEngine()
            val factory =
                QuickJsRuntimeFactory(Dispatchers.Default) { _, _ ->
                    opening.countDown()
                    release.await(10, TimeUnit.SECONDS)
                    engine
                }
            val caller = launch(Dispatchers.Default) { factory.create(JsRuntimeOptions()) }
            assertTrue(opening.await(10, TimeUnit.SECONDS))

            caller.cancel()
            release.countDown()
            caller.join()

            assertTrue(caller.isCancelled)
            assertEquals(1, engine.closes)
        }
}
