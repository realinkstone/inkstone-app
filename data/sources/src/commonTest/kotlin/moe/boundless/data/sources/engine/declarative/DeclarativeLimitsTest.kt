package moe.boundless.data.sources.engine.declarative

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.engine.HostAccess
import moe.boundless.data.sources.engine.HostServices
import moe.boundless.data.sources.engine.SourceEngine
import moe.boundless.data.sources.engine.SourceEngineSpec
import moe.boundless.data.sources.fakes.FakeBrowserVerifier
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeImageDescrambler
import moe.boundless.data.sources.fakes.FakeRateLanes
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.fakes.FakeSourceStateStore
import moe.boundless.data.sources.fakes.FakeWebViewScripts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds

/** A spec comes from a repository: its `regex:` transform and its requests may not hold the app for ever. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class DeclarativeLimitsTest {
    @Test
    fun `a regex transform gives its first group or the whole match`() {
        assertEquals("12", Expressions.regexFirst("Chapter (\\d+)", "Chapter 12: x"))
        assertEquals("Chapter 12", Expressions.regexFirst("Chapter \\d+", "Chapter 12: x"))
        assertNull(Expressions.regexFirst("nothing", "Chapter 12"))
        assertNull(Expressions.regexFirst("(unclosed", "Chapter 12"))
    }

    @Test
    fun `a pattern that backtracks without end is cut off by its budget`() {
        val subject = "a".repeat(40) + "b"

        val found = Expressions.regexFirst("(a+)+\$", subject, budget = 50.milliseconds)

        assertNull(found)
    }

    @Test
    fun `a regex transform reads only the start of a long text`() {
        val text = "x".repeat(Expressions.REGEX_MAX_INPUT) + "TARGET"

        assertNull(Expressions.regexFirst("TARGET", text))
        assertEquals("TARGET", Expressions.regexFirst("TARGET", "TARGET$text"))
    }

    @Test
    fun `a call that never gets an answer from the site times out`() =
        runTest {
            val never = CompletableDeferred<Outcome<moe.boundless.data.sources.http.SourceResponse>>()
            val services =
                HostServices(
                    FakeSourceHttpClient { never.await() },
                    FakeRateLanes(),
                    FakeSourceStateStore(),
                    FakeImageDescrambler(),
                    FakeWebViewScripts(),
                    FakeBrowserVerifier(),
                    FakeHostPolicy { _, _ -> HostAccess.Allowed },
                    InMemoryErrorLog(),
                )
            val spec =
                """
                {"format": "boundless-declarative/1", "baseUrl": "https://site.example.com",
                 "search": {"request": "{baseUrl}/search?q={query:url}", "items": ".card", "fields": {"mangaId": "a@href", "title": ".t"}},
                 "details": {"request": "{id}", "fields": {"title": "h1"}},
                 "chapters": {"request": "{id}/c", "items": "li", "fields": {"id": "a@href"}},
                 "pages": {"request": "{chapterId}", "items": "img", "fields": {"url": "@src"}}}
                """.trimIndent()
            val engine =
                assertIs<Outcome.Success<SourceEngine>>(
                    DeclarativeEngineLoader(services).load(SourceEngineSpec("decl", "Decl", spec, emptyMap())),
                ).value

            val result = engine.call("getSearchResults", listOf<JsonElement?>(buildJsonObject { put("title", "x") }, null))

            assertIs<AppError.Network>(assertIs<Outcome.Failure>(result).error)
            assertEquals(SourceLimits.engineCall.inWholeMilliseconds, testScheduler.currentTime)
        }
}
