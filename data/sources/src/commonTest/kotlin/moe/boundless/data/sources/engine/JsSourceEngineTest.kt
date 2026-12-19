package moe.boundless.data.sources.engine

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.fakes.FakeHostPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The error mapping table of the design document, "Error mapping", on a fake runtime. */
@OptIn(ExperimentalCoroutinesApi::class)
class JsSourceEngineTest {
    private val onlyAllowedExample =
        FakeHostPolicy { _, host -> if (host == "allowed.example") HostAccess.Allowed else HostAccess.HostNotAllowed }

    private suspend fun mapped(
        h: EngineHarness,
        kind: String?,
        origin: String? = null,
        message: String = "the message",
        stack: String? = null,
    ): AppError {
        h.js.onInvoke = { h.js.threw(it.callId, message, stack, kind, origin) }
        val engine = h.loadOk()
        return assertIs<Outcome.Failure>(engine.call("getSearchResults", emptyList())).error
    }

    @Test
    fun `a blocked rejection becomes Blocked with its own message`() =
        runTest {
            assertEquals(AppError.Blocked("the message"), mapped(EngineHarness(this), "blocked"))
        }

    @Test
    fun `a notFound rejection becomes NotFound with its own message`() =
        runTest {
            assertEquals(AppError.NotFound("the message"), mapped(EngineHarness(this), "notFound"))
        }

    @Test
    fun `a source kind a missing kind and an unknown kind become Source`() =
        runTest {
            val expected = AppError.Source("Ext Source failed: the message")

            assertEquals(expected, mapped(EngineHarness(this), "source"))
            assertEquals(expected, mapped(EngineHarness(this), null))
            assertEquals(expected, mapped(EngineHarness(this), "other"))
            assertEquals(expected, mapped(EngineHarness(this), "Blocked"))
        }

    @Test
    fun `a real challenge on the allowlist stays a challenge with the parsed origin`() =
        runTest {
            val error = mapped(EngineHarness(this, policy = onlyAllowedExample), "challenge", "https://allowed.example", "Could not load.")

            assertEquals(AppError.Challenge("https://allowed.example", "Could not load."), error)
        }

    @Test
    fun `the origin of a challenge is the parsed one with case port and path normalised`() =
        runTest {
            val upper = mapped(EngineHarness(this, policy = onlyAllowedExample), "challenge", "HTTPS://Allowed.Example:443/solve?x=1")
            val ported = mapped(EngineHarness(this, policy = onlyAllowedExample), "challenge", "https://allowed.example:8443/a")

            assertEquals("https://allowed.example", assertIs<AppError.Challenge>(upper).origin)
            assertEquals("https://allowed.example:8443", assertIs<AppError.Challenge>(ported).origin)
        }

    @Test
    fun `a forged challenge origin off the allowlist becomes Source`() =
        runTest {
            val error = mapped(EngineHarness(this, policy = onlyAllowedExample), "challenge", "https://phish.example")

            assertEquals(AppError.Source("Ext Source failed: the message"), error)
        }

    @Test
    fun `credentials in front of an allowed host cannot smuggle a challenge through`() =
        runTest {
            val error = mapped(EngineHarness(this, policy = onlyAllowedExample), "challenge", "https://allowed.example@phish.example")

            assertEquals(AppError.Source("Ext Source failed: the message"), error)
        }

    @Test
    fun `a challenge with no origin becomes Source`() =
        runTest {
            val error = mapped(EngineHarness(this, policy = onlyAllowedExample), "challenge", null)

            assertEquals(AppError.Source("Ext Source failed: the message"), error)
        }

    @Test
    fun `a challenge origin that is not http or https becomes Source`() =
        runTest {
            for (origin in listOf("file:///etc/passwd", "javascript:alert(1)", "ftp://allowed.example", "")) {
                val error = mapped(EngineHarness(this, policy = onlyAllowedExample), "challenge", origin)
                assertEquals(AppError.Source("Ext Source failed: the message"), error, "origin $origin")
            }
        }

    @Test
    fun `a challenge for a source removed meanwhile becomes Source`() =
        runTest {
            val removed = FakeHostPolicy { _, _ -> HostAccess.SourceNotInstalled }

            val error = mapped(EngineHarness(this, policy = removed), "challenge", "https://allowed.example")

            assertEquals(AppError.Source("Ext Source failed: the message"), error)
        }

    @Test
    fun `the allowlist is asked about the parsed host of the source that failed`() =
        runTest {
            val h = EngineHarness(this, policy = onlyAllowedExample)

            mapped(h, "challenge", "https://User:pw@Allowed.Example:8443/x")

            assertEquals(listOf("ext" to "allowed.example"), h.policy.asked)
        }

    @Test
    fun `blocked and notFound never consult the allowlist`() =
        runTest {
            val h = EngineHarness(this, policy = onlyAllowedExample)

            mapped(h, "blocked", "https://phish.example")

            assertEquals(emptyList(), h.policy.asked)
        }

    @Test
    fun `a kind or origin that is not text is ignored`() =
        runTest {
            val h = EngineHarness(this, policy = onlyAllowedExample)
            h.js.onInvoke = {
                h.js.send(
                    HostChannels.SETTLE,
                    obj(
                        "callId" to JsonPrimitive(it.callId),
                        "ok" to JsonPrimitive(false),
                        "message" to JsonPrimitive("odd"),
                        "kind" to JsonPrimitive(5),
                        "origin" to JsonObject(emptyMap()),
                    ),
                )
            }
            val engine = h.loadOk()

            val error = assertIs<Outcome.Failure>(engine.call("getSearchResults", emptyList())).error

            assertEquals(AppError.Source("Ext Source failed: odd"), error)
        }

    @Test
    fun `a failure is recorded with the source id the method and the stack`() =
        runTest {
            val h = EngineHarness(this)

            mapped(h, "source", message = "boom", stack = "at getSearchResults (index.js:3)")

            val entry = h.log.entries.single()
            assertEquals(LogLevel.Error, entry.level)
            assertEquals("Extension \"ext\".getSearchResults failed: boom\nat getSearchResults (index.js:3)", entry.message)
        }

    @Test
    fun `a settle message with no ok flag is a failure with a default message`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = { h.js.send(HostChannels.SETTLE, obj("callId" to JsonPrimitive(it.callId))) }
            val engine = h.loadOk()

            val error = assertIs<Outcome.Failure>(engine.call("a", emptyList())).error

            assertEquals(AppError.Source("Ext Source failed: The source failed."), error)
        }

    @Test
    fun `a settle message for an unknown call or with no call id is dropped`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = {
                h.js.send(HostChannels.SETTLE, obj("callId" to JsonPrimitive(99), "ok" to JsonPrimitive(true)))
                h.js.send(HostChannels.SETTLE, obj("ok" to JsonPrimitive(true), "json" to JsonPrimitive("1")))
                h.js.send(
                    HostChannels.SETTLE,
                    obj("callId" to JsonPrimitive("1"), "ok" to JsonPrimitive(true), "json" to JsonPrimitive("1")),
                )
                h.js.returned(it.callId, "7")
            }
            val engine = h.loadOk()

            assertEquals(Outcome.Success(JsonPrimitive(7)), engine.call("a", emptyList()))
        }
}
