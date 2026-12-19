package moe.boundless.data.sources.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.js.JsRuntime
import moe.boundless.data.sources.SourceLimits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** A script the runtime cannot stop, and timers that never stop: neither may hold an engine or the app for good. */
@OptIn(ExperimentalCoroutinesApi::class)
class JsSourceEngineWedgedTest {
    @Test
    fun `a call that times out on a runtime that cannot interrupt retires the engine`() =
        runTest {
            val h = EngineHarness(this)
            val engine = h.loadOk()
            h.runtime.canInterrupt = false

            val first = engine.call("getSearchResults", emptyList())

            assertIs<AppError.Network>(assertIs<Outcome.Failure>(first).error)
            assertTrue(engine.isDead)
            assertTrue(h.runtime.isClosed)
            assertIs<AppError.NotFound>(assertIs<Outcome.Failure>(engine.call("getSearchResults", emptyList())).error)
        }

    @Test
    fun `a call that times out on a runtime that can interrupt leaves the engine alive`() =
        runTest {
            val h = EngineHarness(this)
            val engine = h.loadOk()

            engine.call("getSearchResults", emptyList())

            assertFalse(engine.isDead)
            assertFalse(h.runtime.isClosed)
        }

    @Test
    fun `a caller that gives up on a runtime that cannot interrupt does not retire it`() =
        runTest {
            val h = EngineHarness(this)
            val engine = h.loadOk()
            h.runtime.canInterrupt = false

            val call = launch { engine.call("getSearchResults", emptyList()) }
            runCurrent()
            call.cancel()
            runCurrent()

            assertFalse(engine.isDead)
        }

    @Test
    fun `two callers in a row that give up on a runtime that cannot interrupt retire the engine`() =
        runTest {
            val h = EngineHarness(this)
            val engine = h.loadOk()
            h.runtime.canInterrupt = false

            repeat(2) {
                val call = launch { engine.call("getSearchResults", emptyList()) }
                runCurrent()
                call.cancel()
                runCurrent()
            }

            assertTrue(engine.isDead)
            assertTrue(h.runtime.isClosed)
        }

    @Test
    fun `a caller that gives up after thirty seconds on a runtime that cannot interrupt retires the engine`() =
        runTest {
            val h = EngineHarness(this)
            val engine = h.loadOk()
            h.runtime.canInterrupt = false

            val call = launch { engine.call("getSearchResults", emptyList()) }
            runCurrent()
            h.clock.advance(31.seconds)
            call.cancel()
            runCurrent()

            assertTrue(engine.isDead)
        }

    @Test
    fun `a call that answers between two cut short ones starts the count again`() =
        runTest {
            val h = EngineHarness(this)
            val engine = h.loadOk()
            h.runtime.canInterrupt = false

            val cut = launch { engine.call("getSearchResults", emptyList()) }
            runCurrent()
            cut.cancel()
            runCurrent()
            h.js.onInvoke = { call -> h.js.returned(call.callId, null) }
            engine.call("getSearchResults", emptyList())
            h.js.onInvoke = {}
            val second = launch { engine.call("getSearchResults", emptyList()) }
            runCurrent()
            second.cancel()
            runCurrent()

            assertFalse(engine.isDead)
        }

    @Test
    fun `a call waiting behind the one that retired the engine is released with it`() =
        runTest {
            val h = EngineHarness(this)
            val engine = h.loadOk()
            h.runtime.canInterrupt = false

            val first = async { engine.call("a", emptyList()) }
            runCurrent()
            advanceTimeBy(10_000)
            val second = async { engine.call("b", emptyList()) }
            runCurrent()
            val ended = SourceLimits.engineCall.inWholeMilliseconds

            assertIs<Outcome.Failure>(first.await())
            assertIs<Outcome.Failure>(second.await())
            assertEquals(ended, testScheduler.currentTime)
        }

    @Test
    fun `a pump gives its lock back when a script it cannot stop is given up on`() =
        runTest {
            val stuck = CompletableDeferred<Unit>()
            var first = true
            val runtime =
                object : JsRuntime {
                    override val canInterrupt: Boolean get() = false

                    override suspend fun evaluate(
                        script: String,
                        sourceName: String,
                    ): Outcome<String?> {
                        if (first) {
                            first = false
                            stuck.await()
                        }
                        return Outcome.Success("ok")
                    }

                    override suspend fun close() {}
                }
            val pump = OutboxPump(runtime) {}
            val running = launch { pump.run("while (true) {}") }
            runCurrent()

            running.cancel()
            runCurrent()

            assertEquals(Outcome.Success("ok"), pump.run("next()"))
        }

    @Test
    fun `a close does not wait for ever on a runtime that is still busy`() =
        runTest {
            val runtime =
                object : JsRuntime {
                    override suspend fun evaluate(
                        script: String,
                        sourceName: String,
                    ): Outcome<String?> = Outcome.Success(null)

                    override suspend fun close() {
                        CompletableDeferred<Unit>().await()
                    }
                }

            OutboxPump(runtime) {}.close()

            assertEquals(5_000, testScheduler.currentTime)
        }

    @Test
    fun `a script that keeps setting timers that fire at once is stopped and its call fails`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = { for (id in 1..EngineTimers.MAX_BARE_ZERO_DELAY_TIMERS + 1) h.js.send(HostChannels.TIMER, timer(id, 0)) }
            val engine = h.loadOk()

            val result = engine.call("getSearchResults", emptyList())

            assertEquals(
                EngineTimers.STORM_LIVE,
                assertIs<AppError.Source>(assertIs<Outcome.Failure>(result).error).message.substringAfter(": "),
            )
            assertEquals(0, testScheduler.currentTime)
            assertEquals(emptyList(), h.js.fired)
        }

    @Test
    fun `timers a cut short call left behind are cancelled when the engine goes idle`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = { h.js.send(HostChannels.TIMER, timer(1, 600_000)) }
            val engine = h.loadOk()

            engine.call("getSearchResults", emptyList())
            advanceTimeBy(700_000)
            runCurrent()

            assertEquals(emptyList(), h.js.fired)
        }

    @Test
    fun `timers of a call that finished are left alone`() =
        runTest {
            val h = EngineHarness(this)
            h.scriptSends(HostChannels.TIMER to timer(1, 1_000))
            callOnce(h.loadOk())

            advanceTimeBy(1_000)
            runCurrent()

            assertEquals(listOf(1L), h.js.fired)
        }

    private fun kotlinx.coroutines.test.TestScope.engineTimers(
        maxLive: Int = 100,
        maxBare: Int = 2,
        storms: MutableList<String>,
        fired: MutableList<Long> = mutableListOf(),
    ) = EngineTimers(this, kotlin.coroutines.EmptyCoroutineContext, maxLive, maxBare, { storms += it }) { fired += it }

    @Test
    fun `more live timers than the cap is a storm and stops them all`() =
        runTest {
            val storms = mutableListOf<String>()
            val fired = mutableListOf<Long>()
            val timers = engineTimers(maxLive = 3, storms = storms, fired = fired)
            for (id in 1..3) timers.handle(timer(id, 1_000))

            timers.handle(timer(4, 1_000))
            advanceTimeBy(5_000)
            runCurrent()

            assertEquals(listOf(EngineTimers.STORM_LIVE), storms)
            assertEquals(emptyList(), fired)
        }

    @Test
    fun `replacing a live timer does not count against the cap`() =
        runTest {
            val storms = mutableListOf<String>()
            val timers = engineTimers(maxLive = 3, storms = storms)
            for (id in 1..3) timers.handle(timer(id, 1_000))

            timers.handle(timer(3, 2_000))

            assertEquals(emptyList(), storms)
        }

    @Test
    fun `immediate timers one after another with no host work are a storm`() =
        runTest {
            val storms = mutableListOf<String>()
            val timers = engineTimers(storms = storms)

            for (id in 1..3) timers.handle(timer(id, 0))

            assertEquals(listOf(EngineTimers.STORM_IMMEDIATE), storms)
        }

    @Test
    fun `host work between immediate timers keeps a long chain from being a storm`() =
        runTest {
            val storms = mutableListOf<String>()
            val timers = engineTimers(storms = storms)

            repeat(10) {
                timers.handle(timer(it + 1, 0))
                timers.noteHostWork()
            }

            assertEquals(emptyList(), storms)
        }

    @Test
    fun `a timer with a delay ends a run of immediate ones`() =
        runTest {
            val storms = mutableListOf<String>()
            val timers = engineTimers(storms = storms)

            timers.handle(timer(1, 0))
            timers.handle(timer(2, 0))
            timers.handle(timer(3, 5))
            timers.handle(timer(4, 0))

            assertEquals(emptyList(), storms)
        }
}
