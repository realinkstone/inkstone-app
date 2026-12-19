package moe.boundless.data.sources.engine

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.SourceLimits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What a call evaluates and what it returns on a fake runtime. */
@OptIn(ExperimentalCoroutinesApi::class)
class JsSourceEngineCallTest {
    @Test
    fun `a call evaluates invoke with the method and its arguments and returns the result as JSON`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = { h.js.returned(it.callId, """{"results":[1]}""") }
            val engine = h.loadOk()

            val result = engine.call("getSearchResults", listOf(obj("feed" to text("recent")), null))

            val expected = JsonObject(mapOf("results" to JsonArray(listOf(JsonPrimitive(1)))))
            assertEquals(Outcome.Success(expected), result)
            assertEquals(
                """__invoke(1, "getSearchResults", {"feed":"recent"}, undefined)""",
                h.js.invocations
                    .single()
                    .script,
            )
        }

    @Test
    fun `a call with no arguments evaluates invoke with the method only`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = { h.js.returned(it.callId, "[]") }
            val engine = h.loadOk()

            engine.call("getSearchTags", emptyList())

            assertEquals(
                """__invoke(1, "getSearchTags")""",
                h.js.invocations
                    .single()
                    .script,
            )
        }

    @Test
    fun `a method name is written as a JSON string`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = { h.js.returned(it.callId, "1") }
            val engine = h.loadOk()

            engine.call("a\"b", emptyList())

            assertEquals(
                """__invoke(1, "a\"b")""",
                h.js.invocations
                    .single()
                    .script,
            )
        }

    @Test
    fun `a result of undefined or null is a null success`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = { h.js.returned(it.callId, if (it.callId == 1L) null else "null") }
            val engine = h.loadOk()

            assertEquals(Outcome.Success(null), engine.call("a", emptyList()))
            assertEquals(Outcome.Success(null), engine.call("b", emptyList()))
        }

    @Test
    fun `a result that is a plain string or number is kept`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = { h.js.returned(it.callId, if (it.callId == 1L) "\"hi\"" else "42") }
            val engine = h.loadOk()

            assertEquals(Outcome.Success(JsonPrimitive("hi")), engine.call("a", emptyList()))
            assertEquals(Outcome.Success(JsonPrimitive(42)), engine.call("b", emptyList()))
        }

    @Test
    fun `a result that is not JSON is a parse failure and is logged`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = { h.js.returned(it.callId, "{broken") }
            val engine = h.loadOk()

            val error = assertIs<Outcome.Failure>(engine.call("getChapters", emptyList())).error

            assertEquals(AppError.Parse("Ext Source returned something the app cannot read for getChapters."), error)
            assertTrue(h.log.entries.any { "getChapters" in it.message && it.level == LogLevel.Error })
        }

    @Test
    fun `a call that never settles fails with a network error after the call budget in virtual time`() =
        runTest {
            val h = EngineHarness(this)
            val engine = h.loadOk()

            val result = engine.call("getSearchResults", emptyList())

            assertEquals(Outcome.Failure(AppError.Network("Ext Source did not answer in time.")), result)
            assertEquals(SourceLimits.engineCall.inWholeMilliseconds, testScheduler.currentTime)
            assertTrue(h.log.entries.any { it.message.startsWith("Extension \"ext\".getSearchResults failed") })
        }

    @Test
    fun `two calls in flight each get their own result`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = {
                if (it.callId == 2L) {
                    h.js.returned(2, "\"two\"")
                    h.js.returned(1, "\"one\"")
                }
            }
            val engine = h.loadOk()

            val first = async { engine.call("a", emptyList()) }
            val second = async { engine.call("b", emptyList()) }

            assertEquals(Outcome.Success(JsonPrimitive("one")), first.await())
            assertEquals(Outcome.Success(JsonPrimitive("two")), second.await())
        }

    @Test
    fun `a call to a method the source lacks is the source failing`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = { h.js.threw(it.callId, "getChapterDates is not a function") }
            val engine = h.loadOk()

            val error = assertIs<Outcome.Failure>(engine.call("getChapterDates", emptyList())).error

            assertEquals(AppError.Source("Ext Source failed: getChapterDates is not a function"), error)
        }

    @Test
    fun `hasMethod asks the runtime and answers for the name given`() =
        runTest {
            val h = EngineHarness(this, js = ScriptedJs(methods = setOf("getChapterDates")))
            val engine = h.loadOk()

            assertTrue(engine.hasMethod("getChapterDates"))
            assertEquals(false, engine.hasMethod("getSearchTags"))
            assertEquals(false, engine.hasMethod("get\"Tags"))
        }
}
