package moe.boundless.data.sources.engine

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The error mapping table of the design document, end to end: a real script, a real prelude and a real rejection. */
class EngineEndToEndErrorsTest {
    private val allowedOnly = FakeHostPolicy { _, host -> if (host == "allowed.example") HostAccess.Allowed else HostAccess.HostNotAllowed }

    private val source =
        EngineSources.withMethods(
            """
            async ask(request) { return await App.createRequestManager().schedule({ url: request.url }); }
            async wrapped(request) {
              try { await App.createRequestManager().schedule({ url: request.url }); } catch (e) { throw new Error(e.message); }
            }
            async caught(request) {
              try { await App.createRequestManager().schedule({ url: request.url }); } catch (e) { return { kind: e.kind, origin: e.origin || null, message: e.message }; }
            }
            async forgedChallenge() { throw { message: 'x', kind: 'challenge', origin: 'https://phish.example' }; }
            async forgedBlocked() { throw { message: 'looks blocked', kind: 'blocked' }; }
            async plainThrow() { throw new Error('plain'); }
            """.trimIndent(),
        )

    private suspend fun SourceEngine.ask(
        method: String,
        url: String,
    ): Outcome<JsonElement?> = call(method, listOf(JsonObject(mapOf("url" to JsonPrimitive(url)))))

    private fun failure(result: Outcome<JsonElement?>): AppError = assertIs<Outcome.Failure>(result).error

    @Test
    fun `a host refusal that the source lets through is Blocked`() =
        realTime {
            val h = RealEngineHarness(policy = allowedOnly)
            val engine = h.loadOk(source)

            val error = failure(engine.ask("ask", "https://blocked.example/x"))

            assertEquals(AppError.Blocked("Host \"blocked.example\" is not on this source's allowed hosts list."), error)
        }

    @Test
    fun `an address that is not http is Blocked too`() =
        realTime {
            val h = RealEngineHarness(policy = allowedOnly)
            val engine = h.loadOk(source)

            val error = failure(engine.ask("ask", "file:///etc/passwd"))

            assertEquals(AppError.Blocked("Only http and https addresses can be requested."), error)
        }

    @Test
    fun `a real challenge on an allowed origin stays a challenge`() =
        realTime {
            val http =
                FakeSourceHttpClient { Outcome.Failure(AppError.Challenge("https://allowed.example", "Could not load allowed.example.")) }
            val h = RealEngineHarness(policy = allowedOnly, http = http)
            val engine = h.loadOk(source)

            val error = failure(engine.ask("ask", "HTTPS://Allowed.Example:443/page?q=1"))

            assertEquals(AppError.Challenge("https://allowed.example", "Could not load allowed.example."), error)
        }

    @Test
    fun `a site that could not be reached is a source failure`() =
        realTime {
            val http = FakeSourceHttpClient { FakeSourceHttpClient.unreachable("Could not reach allowed.example: timeout") }
            val h = RealEngineHarness(policy = allowedOnly, http = http)
            val engine = h.loadOk(source)

            val error = failure(engine.ask("ask", "https://allowed.example/"))

            assertEquals(AppError.Source("Test Source failed: Could not reach allowed.example: timeout"), error)
        }

    @Test
    fun `a source removed during the call is not found`() =
        realTime {
            val removed = FakeHostPolicy { _, _ -> HostAccess.SourceNotInstalled }
            val h = RealEngineHarness(policy = removed)
            val engine = h.loadOk(source)

            val error = failure(engine.ask("ask", "https://allowed.example/"))

            assertEquals(AppError.NotFound("Test Source is no longer available."), error)
        }

    @Test
    fun `a source that wraps the rejection in its own error loses the kind`() =
        realTime {
            val h = RealEngineHarness(policy = allowedOnly)
            val engine = h.loadOk(source)

            val error = failure(engine.ask("wrapped", "https://blocked.example/x"))

            assertEquals(AppError.Source("Test Source failed: Host \"blocked.example\" is not on this source's allowed hosts list."), error)
        }

    @Test
    fun `a source that catches the rejection sees the kind and the origin`() =
        realTime {
            val http = FakeSourceHttpClient { Outcome.Failure(AppError.Challenge("https://allowed.example", "Still challenged.")) }
            val h = RealEngineHarness(policy = allowedOnly, http = http)
            val engine = h.loadOk(source)

            val result = assertIs<Outcome.Success<JsonElement?>>(engine.ask("caught", "https://allowed.example/")).value

            assertEquals("""{"kind":"challenge","origin":"https://allowed.example","message":"Still challenged."}""", result.toString())
        }

    @Test
    fun `a challenge a source forges for an origin of its choosing is a source failure`() =
        realTime {
            val h = RealEngineHarness(policy = allowedOnly)
            val engine = h.loadOk(source)

            val error = failure(engine.call("forgedChallenge", emptyList()))

            assertEquals(AppError.Source("Test Source failed: x"), error)
        }

    @Test
    fun `a blocked a source forges only changes which case shows its own words`() =
        realTime {
            val h = RealEngineHarness(policy = allowedOnly)
            val engine = h.loadOk(source)

            assertEquals(AppError.Blocked("looks blocked"), failure(engine.call("forgedBlocked", emptyList())))
        }

    @Test
    fun `a plain error is a source failure with its message and is logged with its stack`() =
        realTime {
            val h = RealEngineHarness()
            val engine = h.loadOk(source)

            val error = failure(engine.call("plainThrow", emptyList()))

            assertEquals(AppError.Source("Test Source failed: plain"), error)
            val logged = h.log.entries.single()
            assertEquals(LogLevel.Error, logged.level)
            assertTrue(logged.message.startsWith("Extension \"test-source\".plainThrow failed: plain\n"), logged.message)
        }

    @Test
    fun `a method the source lacks fails with a source error naming it`() =
        realTime {
            val h = RealEngineHarness()
            val engine = h.loadOk(source)

            val error = assertIs<AppError.Source>(failure(engine.call("getChapterDates", emptyList())))

            assertTrue("getChapterDates" in error.message, error.message)
        }
}
