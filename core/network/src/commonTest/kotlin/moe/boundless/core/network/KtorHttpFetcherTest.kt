package moe.boundless.core.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class KtorHttpFetcherTest {
    private fun fetcher(engine: MockEngine) = KtorHttpFetcher(createHttpClient(userAgent = "test", engine = engine))

    @Test
    fun `a 200 response hands back its body`() =
        runTest {
            val result = fetcher(MockEngine { respond("hello") }).getText("https://example.com/a")

            assertEquals(Outcome.Success(HttpTextResponse(200, "hello")), result)
        }

    @Test
    fun `an error status is still a response`() =
        runTest {
            val engine = MockEngine { respond("nope", HttpStatusCode.NotFound) }

            val result = fetcher(engine).getText("https://example.com/missing")

            assertEquals(Outcome.Success(HttpTextResponse(404, "nope")), result)
        }

    @Test
    fun `a transport failure becomes a network error`() =
        runTest {
            val engine = MockEngine { error("connection reset") }

            val result = fetcher(engine).getText("https://example.com/a")

            assertIs<AppError.Network>(assertIs<Outcome.Failure>(result).error)
        }

    @Test
    fun `a body within the cap is read`() =
        runTest {
            val result = fetcher(MockEngine { respond("hello") }).getText("https://example.com/a", 5)

            assertEquals(Outcome.Success(HttpTextResponse(200, "hello")), result)
        }

    @Test
    fun `a body past the cap is a network error`() =
        runTest {
            val result = fetcher(MockEngine { respond("hello!") }).getText("https://example.com/a", 5)

            assertEquals("The response is too large.", assertIs<AppError.Network>(assertIs<Outcome.Failure>(result).error).message)
        }

    @Test
    fun `a length the server declares past the cap is refused before the body is read`() =
        runTest {
            val engine =
                MockEngine {
                    respond("x", headers = io.ktor.http.headersOf("Content-Length", "9999999"))
                }

            val result = fetcher(engine).getText("https://example.com/a", 100)

            assertIs<Outcome.Failure>(result)
        }
}
