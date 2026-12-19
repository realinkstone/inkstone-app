package moe.boundless.core.js

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** A context that holds a script until the test lets it go, and records how it was used. */
private class GatedContext : ScriptContext {
    val gates = mutableMapOf<String, CompletableDeferred<Unit>>()
    val entered = mutableMapOf<String, CompletableDeferred<Unit>>()
    val started = mutableListOf<String>()
    var releases = 0
    var overlapped = false
    private var inside = false
    private val released = CompletableDeferred<Unit>()

    fun hold(script: String): CompletableDeferred<Unit> {
        entered[script] = CompletableDeferred()
        return CompletableDeferred<Unit>().also { gates[script] = it }
    }

    override fun evaluate(
        script: String,
        sourceName: String,
    ): Outcome<String?> {
        if (inside) overlapped = true
        inside = true
        started += script
        entered[script]?.complete(Unit)
        gates[script]?.let { gate -> runBlocking { gate.await() } }
        inside = false
        check(script != "explode") { "the engine broke" }
        return Outcome.Success("done:$script")
    }

    override fun release() {
        releases++
        released.complete(Unit)
    }

    suspend fun awaitReleased() = withTimeout(10_000) { released.await() }
}

/**
 * The runtime's own logic: a lane, callers that walk away from a script nothing can stop, and a close that always
 * happens. The engine is replaced by a context the test controls.
 */
class JavaScriptCoreRuntimeLaneTest {
    private suspend fun JavaScriptCoreRuntime.text(script: String): String? = assertIs<Outcome.Success<String?>>(evaluate(script)).value

    @Test
    fun `a caller that gives up is released while its script is still running`() =
        runTest {
            val context = GatedContext()
            val gate = context.hold("slow")
            val runtime = JavaScriptCoreRuntime(context, Dispatchers.Default)

            withContext(Dispatchers.Default) {
                val caller = launch { runtime.evaluate("slow") }
                withTimeout(10_000) { context.entered.getValue("slow").await() }

                withTimeout(10_000) { caller.cancelAndJoin() }

                assertTrue(caller.isCancelled)
                assertFalse(gate.isCompleted)
                gate.complete(Unit)
                assertEquals("done:next", withTimeout(10_000) { runtime.text("next") })
            }
            assertEquals(listOf("slow", "next"), context.started)
            runtime.close()
        }

    @Test
    fun `a script waiting for the lane never starts when its caller gives up`() =
        runTest {
            val context = GatedContext()
            val gate = context.hold("first")
            val runtime = JavaScriptCoreRuntime(context, Dispatchers.Default)

            withContext(Dispatchers.Default) {
                val running = launch { runtime.evaluate("first") }
                withTimeout(10_000) { context.entered.getValue("first").await() }
                val queued = launch { runtime.evaluate("second") }
                delay(100)

                queued.cancelAndJoin()
                gate.complete(Unit)
                running.join()

                assertEquals("done:third", withTimeout(10_000) { runtime.text("third") })
            }
            assertEquals(listOf("first", "third"), context.started)
            runtime.close()
        }

    @Test
    fun `callers take turns and never overlap`() =
        runTest {
            val context = GatedContext()
            val runtime = JavaScriptCoreRuntime(context, Dispatchers.Default)

            val answers = withContext(Dispatchers.Default) { List(50) { index -> async { runtime.text("call$index") } }.awaitAll() }

            assertEquals(List(50) { "done:call$it" }, answers)
            assertFalse(context.overlapped)
            runtime.close()
        }

    @Test
    fun `an engine that throws becomes a failure and the lane carries on`() =
        runTest {
            val context = GatedContext()
            val runtime = JavaScriptCoreRuntime(context, Dispatchers.Default)

            val error = assertIs<AppError.Source>(assertIs<Outcome.Failure>(runtime.evaluate("explode")).error)

            assertTrue("the engine broke" in error.message)
            assertEquals("done:after", runtime.text("after"))
            runtime.close()
        }

    @Test
    fun `closing twice releases the context once and later evaluations never reach it`() =
        runTest {
            val context = GatedContext()
            val runtime = JavaScriptCoreRuntime(context, Dispatchers.Default)

            runtime.close()
            runtime.close()
            val error = assertIs<AppError.Source>(assertIs<Outcome.Failure>(runtime.evaluate("late")).error)

            assertEquals(1, context.releases)
            assertTrue("closed" in error.message)
            assertTrue(context.started.isEmpty())
        }

    @Test
    fun `close waits for a running script and still happens when its caller gave up`() =
        runTest {
            val context = GatedContext()
            val gate = context.hold("slow")
            val runtime = JavaScriptCoreRuntime(context, Dispatchers.Default)

            withContext(Dispatchers.Default) {
                val running = launch { runtime.evaluate("slow") }
                withTimeout(10_000) { context.entered.getValue("slow").await() }
                val closer = launch { runtime.close() }
                delay(100)

                closer.cancelAndJoin()
                assertEquals(0, context.releases)
                gate.complete(Unit)
                running.join()

                context.awaitReleased()
            }
            assertEquals(1, context.releases)
        }
}
